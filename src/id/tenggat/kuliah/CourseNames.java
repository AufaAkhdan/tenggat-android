package id.tenggat.kuliah;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Html;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class CourseNames {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_NAME_LENGTH = 180;
    private static final long RETRY_DELAY = 10 * 60_000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService LOOKUPS = Executors.newFixedThreadPool(2);

    // Main thread only. A pending lookup is eligible again once its retry time passes.
    private static final Map<String, Long> RETRY_AFTER = new HashMap<>();

    private CourseNames() {}

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("tenggat-course-names", Context.MODE_PRIVATE);
    }

    static String get(Context context, Task task) {
        if (!task.fromUmbyCalendar()) return task.course;
        SharedPreferences names = preferences(context);
        String code = task.course.trim();
        return UmbyCourseCatalog.displayName(code, names.getString(manualKey(task), ""),
                names.getString(catalogKey(code), ""));
    }

    static boolean hasOverride(Context context, Task task) {
        return preferences(context).contains(manualKey(task));
    }

    static boolean setOverride(Context context, Task task, String name) {
        SharedPreferences.Editor edit = preferences(context).edit();
        if (name.isEmpty()) edit.remove(manualKey(task));
        else edit.putString(manualKey(task), name);
        boolean saved = edit.commit();
        if (saved) DeadlineWidget.refresh(context);
        return saved;
    }

    // Only imported numeric codes are sent to UMBY's public course search.
    static void resolve(Context context, List<Task> tasks) {
        Context app = context.getApplicationContext();
        SharedPreferences names = preferences(app);
        long now = SystemClock.elapsedRealtime();
        for (Task task : tasks) {
            String code = task.course.trim();
            if (!task.fromUmbyCalendar() || !UmbyCourseCatalog.isCode(code)
                    || names.contains(manualKey(task)) || names.contains(catalogKey(code))
                    || RETRY_AFTER.getOrDefault(code, 0L) > now) continue;
            RETRY_AFTER.put(code, Long.MAX_VALUE);
            LOOKUPS.execute(() -> {
                String name = lookup(code);
                MAIN.post(() -> {
                    if (name.isEmpty()) {
                        RETRY_AFTER.put(code, SystemClock.elapsedRealtime() + RETRY_DELAY);
                    } else {
                        names.edit().putString(catalogKey(code), name).apply();
                        DeadlineWidget.refresh(app);
                        RETRY_AFTER.remove(code);
                    }
                });
            });
        }
    }

    private static String lookup(String code) {
        try {
            String html = UmbyHttp.getText(UmbyCourseCatalog.searchUri(code), null, "text/html", MAX_BYTES);
            String title = UmbyCourseCatalog.singleTitleMarkup(html);
            String name = Html.fromHtml(title, Html.FROM_HTML_MODE_COMPACT)
                    .toString().replaceAll("[\\s\\u00a0]+", " ").trim();
            return name.length() <= MAX_NAME_LENGTH && !UmbyCourseCatalog.isCode(name) ? name : "";
        } catch (IOException error) {
            return "";
        }
    }

    private static String manualKey(Task task) {
        String course = task.course.trim();
        return course.isEmpty() ? "event:" + task.id : "course:" + course;
    }

    private static String catalogKey(String code) {
        return "catalog:" + code;
    }
}
