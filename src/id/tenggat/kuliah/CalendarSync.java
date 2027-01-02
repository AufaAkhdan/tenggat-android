package id.tenggat.kuliah;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

final class CalendarSync {
    static final String PORTAL = "https://sso.mercubuana-yogya.ac.id/";
    static final String LINK = "calendarLink";
    static final String STATUS = "calendarStatus";
    static final String LAST_SYNC = "calendarLastSync";

    private static final int JOB_ID = 42;
    private static final long SYNC_INTERVAL = 30 * 60_000L;
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static Request active;

    private CalendarSync() {}

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("tenggat", Context.MODE_PRIVATE);
    }

    static boolean connected(Context context) {
        return preferences(context).contains(LINK);
    }

    static boolean syncing() {
        return active != null;
    }

    static boolean connect(Context context, URI uri) {
        SharedPreferences settings = preferences(context);
        if (!uri.toString().equals(settings.getString(LINK, ""))) {
            if (!settings.edit().putString(LINK, uri.toString()).remove(LAST_SYNC).remove(STATUS).commit()) {
                return false;
            }
            cancelActive();
        }
        ensureJob(context);
        sync(context, null, () -> {});
        return true;
    }

    static void ensureJob(Context context) {
        if (!connected(context)) return;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(JOB_ID) != null) return;
        ComponentName service = new ComponentName(context, CalendarSyncJob.class);
        JobInfo job = new JobInfo.Builder(JOB_ID, service)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(SYNC_INTERVAL)
                .setPersisted(true)
                .build();
        if (scheduler.schedule(job) == JobScheduler.RESULT_FAILURE) {
            preferences(context).edit().putString(STATUS, "Android belum menjadwalkan sinkronisasi otomatis.").apply();
        }
    }

    static boolean disconnect(Context context) {
        TaskStore store = new TaskStore(context);
        List<Task> previous = store.read();
        List<Task> remaining = new ArrayList<>(previous);
        remaining.removeIf(Task::fromUmbyCalendar);
        SharedPreferences.Editor settings = preferences(context).edit()
                .remove(LINK).remove(STATUS).remove(LAST_SYNC)
                .remove(TaskStore.DISMISSED_UMBY_KEY).remove(TaskStore.MISSING_UMBY_KEY);
        if (!store.save(remaining, settings)) return false;
        context.getSystemService(JobScheduler.class).cancel(JOB_ID);
        cancelActive();
        for (Task task : previous) {
            if (task.fromUmbyCalendar()) Reminders.clearTaskNotification(context, task.id);
        }
        Reminders.refresh(context);
        return true;
    }

    // This method and the returned cancellation callback run on the main thread.
    static Runnable sync(Context context, Network network, Runnable finished) {
        Context app = context.getApplicationContext();
        SharedPreferences settings = preferences(app);
        String link = settings.getString(LINK, "");
        if (link.isEmpty()) {
            MAIN.post(finished);
            return () -> MAIN.removeCallbacks(finished);
        }

        Request request;
        if (active != null && active.link.equals(link)) {
            request = active;
        } else {
            cancelActive();
            request = new Request(link);
            active = request;
            settings.edit().putString(STATUS, "").apply();
            request.future = EXECUTOR.submit(() -> run(app, request, network));
        }
        request.callbacks.add(finished);
        return () -> {
            request.callbacks.remove(finished);
            if (active == request && request.callbacks.isEmpty()) {
                cancelActive();
                settings.edit().remove(STATUS).apply();
            }
        };
    }

    private static void run(Context context, Request request, Network network) {
        Map<String, Task> tasks;
        try {
            URI uri = MoodleCalendar.validateLink(request.link);
            tasks = MoodleCalendar.parse(UmbyHttp.getText(uri, network, "text/calendar", MAX_BYTES));
        } catch (IOException | IllegalArgumentException error) {
            MAIN.post(() -> complete(context, request, null));
            return;
        }
        MAIN.post(() -> complete(context, request, tasks));
    }

    private static void complete(Context context, Request request, Map<String, Task> tasks) {
        if (active != request) return;
        active = null;
        SharedPreferences settings = preferences(context);
        try {
            if (request.link.equals(settings.getString(LINK, ""))) {
                if (tasks == null) {
                    settings.edit().putString(STATUS, "Gagal sinkron. Periksa internet atau ganti tautan kalender.").apply();
                } else {
                    saveSnapshot(context, tasks, settings);
                }
            }
        } catch (IllegalStateException error) {
            settings.edit().putString(STATUS, "Tugas hasil sinkronisasi belum bisa disimpan.").apply();
        } finally {
            for (Runnable callback : request.callbacks) callback.run();
        }
    }

    private static void saveSnapshot(Context context, Map<String, Task> incoming, SharedPreferences settings) {
        long now = System.currentTimeMillis();
        TaskStore store = new TaskStore(context);
        List<Task> previous = store.read();
        Set<String> dismissed = store.readDismissedUmbyIds();
        Map<String, Task> missing = new LinkedHashMap<>();
        for (Task task : store.readMissingUmbyTasks()) missing.put(task.id, task);
        List<Task> updated = MoodleCalendar.merge(previous, incoming, now, dismissed, missing);
        SharedPreferences.Editor changes = settings.edit()
                .putLong(LAST_SYNC, now).remove(STATUS);
        if (!store.saveWithMissingUmbyTasks(updated, missing.values(), changes)) {
            throw new IllegalStateException("Gagal menyimpan kalender.");
        }

        Map<String, Long> deadlines = new HashMap<>();
        for (Task task : updated) deadlines.put(task.id, task.deadline);
        for (Task task : previous) {
            if (task.fromUmbyCalendar() && deadlines.getOrDefault(task.id, -1L) != task.deadline) {
                Reminders.clearTaskNotification(context, task.id);
            }
        }
        Reminders.refresh(context);
    }

    private static void cancelActive() {
        Request previous = active;
        if (previous == null) return;
        active = null;
        previous.future.cancel(true);
        for (Runnable callback : previous.callbacks) callback.run();
    }

    private static final class Request {
        final String link;
        final List<Runnable> callbacks = new ArrayList<>();
        Future<?> future;

        Request(String link) {
            this.link = link;
        }
    }
}
