package id.tenggat.kuliah;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

final class Reminders {
    static final String CHANNEL_ID = "tenggat-tugas";
    static final String EXTRA_TASK_ID = "taskId";
    static final String EXTRA_TASK_GROUP = "taskGroup";
    static final String ACTION_REMIND = "id.tenggat.kuliah.REMIND";
    static final String EXTRA_ALARM_TIME = "alarmTime";
    static final String PREF_SCHEDULE = "reminderSchedule";
    static final String SCHEDULE_30M = "30m";
    static final String SCHEDULE_1H = "1h";
    static final String SCHEDULE_3H_30M = "3h_30m";
    static final String SCHEDULE_24H_30M = "24h_30m";
    static final Locale INDONESIAN = Locale.forLanguageTag("id-ID");

    private static final int NOTIFICATION_ID = 1;
    private static final long MINUTE = 60 * 1000L;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;
    private static final DateTimeFormatter DEADLINE_FORMAT =
            DateTimeFormatter.ofPattern("EEE, d MMM yyyy · HH.mm", INDONESIAN);

    private Reminders() {}

    static String formatDeadline(long deadline) {
        return DEADLINE_FORMAT.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(deadline));
    }

    static String getSchedule(Context context) {
        String saved = context.getSharedPreferences("tenggat", Context.MODE_PRIVATE)
                .getString(PREF_SCHEDULE, SCHEDULE_30M);
        if (SCHEDULE_1H.equals(saved) || SCHEDULE_3H_30M.equals(saved)
                || SCHEDULE_24H_30M.equals(saved) || SCHEDULE_30M.equals(saved)) {
            return saved;
        }
        return SCHEDULE_30M;
    }

    static void setSchedule(Context context, String schedule) {
        String safe = SCHEDULE_1H.equals(schedule) || SCHEDULE_3H_30M.equals(schedule)
                || SCHEDULE_24H_30M.equals(schedule) ? schedule : SCHEDULE_30M;
        context.getSharedPreferences("tenggat", Context.MODE_PRIVATE).edit()
                .putString(PREF_SCHEDULE, safe).apply();
    }

    static long[] leadsFor(String schedule) {
        if (SCHEDULE_1H.equals(schedule)) return new long[]{HOUR};
        if (SCHEDULE_3H_30M.equals(schedule)) return new long[]{3 * HOUR, 30 * MINUTE};
        if (SCHEDULE_24H_30M.equals(schedule)) return new long[]{DAY, 30 * MINUTE};
        return new long[]{30 * MINUTE};
    }

    static String scheduleLabel(String schedule) {
        if (SCHEDULE_1H.equals(schedule)) return "1j";
        if (SCHEDULE_3H_30M.equals(schedule)) return "30m + 3j";
        if (SCHEDULE_24H_30M.equals(schedule)) return "H-1 + 30m";
        return "30m";
    }

    static String scheduleDescription(String schedule) {
        if (SCHEDULE_1H.equals(schedule)) return "1 jam sebelum tenggat";
        if (SCHEDULE_3H_30M.equals(schedule)) return "3 jam & 30 menit sebelum tenggat";
        if (SCHEDULE_24H_30M.equals(schedule)) return "1 hari & 30 menit sebelum tenggat";
        return "30 menit sebelum tenggat";
    }

    static void createChannel(Context context) {
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Pengingat tugas DueKu",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Pengingat sebelum tenggat tugas kuliah");
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    static boolean notificationsAllowed(Context context) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL_ID);
        return manager.areNotificationsEnabled()
                && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    static Intent soundSettings(Context context) {
        createChannel(context);
        return new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName())
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID);
    }

    static String soundName(Context context) {
        NotificationChannel channel = context.getSystemService(NotificationManager.class)
                .getNotificationChannel(CHANNEL_ID);
        if (channel == null) return "Bawaan perangkat";
        Uri sound = channel.getSound();
        if (sound == null || channel.getImportance() <= NotificationManager.IMPORTANCE_LOW) return "Senyap";
        if (RingtoneManager.isDefault(sound)) return "Bawaan perangkat";
        try {
            Ringtone ringtone = RingtoneManager.getRingtone(context, sound);
            if (ringtone != null) {
                String title = ringtone.getTitle(context);
                if (title != null && !title.isEmpty()) return title;
            }
        } catch (SecurityException ignored) {
            // Android manages access to the sound chosen for this notification channel.
        }
        return "Nada pilihan";
    }

    static boolean exactAlarmsAllowed(Context context) {
        return Build.VERSION.SDK_INT < 31
                || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    static boolean ignoringBatteryOptimizations(Context context) {
        PowerManager power = context.getSystemService(PowerManager.class);
        return power != null && power.isIgnoringBatteryOptimizations(context.getPackageName());
    }

    static Intent batteryOptimizationSettings(Context context) {
        return new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
    }

    static void refresh(Context context) {
        refresh(context, -1L);
    }

    static void refresh(Context context, long alarmTime) {
        createChannel(context);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        Intent intent = new Intent(context, ReminderReceiver.class).setAction(ACTION_REMIND);
        PendingIntent previous = PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (previous != null) {
            alarms.cancel(previous);
            previous.cancel();
        }
        if (!notificationsAllowed(context)) return;

        long[] leads = leadsFor(getSchedule(context));
        TaskStore store = new TaskStore(context);
        List<Task> tasks = store.read();
        long now = System.currentTimeMillis();
        long next = Long.MAX_VALUE;
        boolean changed = false;
        for (int index = 0; index < tasks.size(); index++) {
            Task task = tasks.get(index);
            long dueLead = dueLead(task, now, alarmTime, leads);
            if (dueLead > 0) {
                String detail = formatDeadline(task.deadline);
                String course = CourseNames.get(context, task);
                if (!course.isEmpty()) detail = course + " · " + detail;
                if (task.group) detail = "Tugas kelompok · " + detail;
                String label = now >= task.deadline ? "Tenggat terlewat · " : "Tenggat segera · ";
                if (notify(context, task.id, task.group, label + task.title, detail)) {
                    task = task.withReminderSent(dueLead);
                    tasks.set(index, task);
                    changed = true;
                }
            }
            long scheduled = task.nextScheduledTime(now, leads);
            if (scheduled < next) next = scheduled;
        }
        if (changed && !store.save(tasks)) {
            Log.w("Tenggat", "Status pengiriman pengingat tidak tersimpan");
        }
        if (next == Long.MAX_VALUE) return;
        intent.putExtra(EXTRA_ALARM_TIME, next);
        PendingIntent alarm = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
        if (exactAlarmsAllowed(context)) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm);
                return;
            } catch (SecurityException error) {
                Log.i("Tenggat", "Izin alarm tepat waktu berubah", error);
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm);
    }

    static long dueLead(Task task, long now, long alarmTime, long[] leads) {
        if (alarmTime > 0 && alarmTime < task.deadline && now >= task.deadline && now - task.deadline <= HOUR) {
            return task.nextDueLead(task.deadline - 1, leads);
        }
        return task.nextDueLead(now, leads);
    }

    static boolean sendTest(Context context) {
        clearTaskNotification(context, "test");
        return notify(context, "test", false, "Tes pengingat DueKu",
                "Notifikasi di perangkat ini sudah aktif.");
    }

    static void clearTaskNotification(Context context, String taskId) {
        context.getSystemService(NotificationManager.class).cancel(taskId, NOTIFICATION_ID);
    }

    private static boolean notify(Context context, String tag, boolean isGroup, String title, String detail) {
        if (!notificationsAllowed(context)) return false;
        Intent openApp = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (!"test".equals(tag)) {
            openApp.putExtra(EXTRA_TASK_ID, tag).putExtra(EXTRA_TASK_GROUP, isGroup);
        }
        PendingIntent open = PendingIntent.getActivity(context, tag.hashCode(), openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_reminder)
                .setContentTitle(title)
                .setContentText(detail)
                .setStyle(new Notification.BigTextStyle().bigText(detail))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build();
        try {
            context.getSystemService(NotificationManager.class).notify(tag, NOTIFICATION_ID, notification);
            return true;
        } catch (SecurityException error) {
            Log.i("Tenggat", "Izin notifikasi berubah", error);
            return false;
        }
    }
}
