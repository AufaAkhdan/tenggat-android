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
import android.provider.Settings;
import android.util.Log;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

final class Reminders {
    static final String CHANNEL_ID = "tenggat-tugas";
    static final Locale INDONESIAN = Locale.forLanguageTag("id-ID");
    private static final int NOTIFICATION_ID = 1;
    private static final DateTimeFormatter DEADLINE_FORMAT =
            DateTimeFormatter.ofPattern("EEE, d MMM yyyy · HH.mm", INDONESIAN);

    private Reminders() {}

    static String formatDeadline(long deadline) {
        return DEADLINE_FORMAT.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(deadline));
    }

    static void createChannel(Context context) {
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Pengingat tugas DueKu",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Pengingat 30 menit sebelum tenggat tugas kuliah");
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

    static void refresh(Context context) {
        createChannel(context);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        Intent intent = new Intent(context, ReminderReceiver.class).setAction("id.tenggat.kuliah.REMIND");
        PendingIntent alarm = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
        alarms.cancel(alarm);
        if (!notificationsAllowed(context)) return;

        TaskStore store = new TaskStore(context);
        List<Task> tasks = store.read();
        long now = System.currentTimeMillis();
        long next = Long.MAX_VALUE;
        boolean changed = false;
        for (int index = 0; index < tasks.size(); index++) {
            Task task = tasks.get(index);
            if (!task.hasPendingReminder(now)) continue;
            if (task.reminderTime() > now) {
                next = Math.min(next, task.reminderTime());
                continue;
            }
            String detail = formatDeadline(task.deadline);
            String course = CourseNames.get(context, task);
            if (!course.isEmpty()) detail = course + " · " + detail;
            if (task.group) detail = "Tugas kelompok · " + detail;
            if (notify(context, task.id, "Tenggat segera · " + task.title, detail)) {
                tasks.set(index, task.withReminderSent());
                changed = true;
            }
        }
        if (changed && !store.save(tasks)) {
            Log.w("Tenggat", "Status pengiriman pengingat tidak tersimpan");
        }
        if (next == Long.MAX_VALUE) return;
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

    static boolean sendTest(Context context) {
        clearTaskNotification(context, "test");
        return notify(context, "test", "Tes pengingat DueKu", "Notifikasi di perangkat ini sudah aktif.");
    }

    static void clearTaskNotification(Context context, String taskId) {
        context.getSystemService(NotificationManager.class).cancel(taskId, NOTIFICATION_ID);
    }

    private static boolean notify(Context context, String tag, String title, String detail) {
        if (!notificationsAllowed(context)) return false;
        Intent openApp = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(context, 0, openApp, PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_reminder)
                .setContentTitle(title)
                .setContentText(detail)
                .setStyle(new Notification.BigTextStyle().bigText(detail))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setOnlyAlertOnce(true)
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
