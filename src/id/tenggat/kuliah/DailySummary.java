package id.tenggat.kuliah;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;

final class DailySummary {
    static final String ENABLED = "dailySummaryEnabled";
    static final String MINUTES = "dailySummaryMinutes";
    static final int DEFAULT_MINUTES = 7 * 60;
    static final String ACTION = "id.tenggat.kuliah.DAILY_SUMMARY";
    private static final String CHANNEL = "dueku-daily-summary";
    private static final String LAST_DELIVERY = "dailySummaryLastDelivery";

    private DailySummary() {}

    static boolean enabled(Context context) {
        return UiTheme.preferences(context).getBoolean(ENABLED, false);
    }

    static int minutes(Context context) {
        return UiTheme.preferences(context).getInt(MINUTES, DEFAULT_MINUTES);
    }

    static void ensure(Context context) {
        if (enabled(context) && alarm(context, PendingIntent.FLAG_NO_CREATE) == null) schedule(context);
    }

    static void schedule(Context context) {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        PendingIntent previous = alarm(context, PendingIntent.FLAG_NO_CREATE);
        if (previous != null) {
            manager.cancel(previous);
            previous.cancel();
        }
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        if (!enabled(context)) {
            notifications.cancel("daily-summary", 1);
            return;
        }
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "Ringkasan Harian DueKu",
                NotificationManager.IMPORTANCE_DEFAULT));

        ZonedDateTime now = ZonedDateTime.now();
        LocalTime time = LocalTime.ofSecondOfDay(minutes(context) * 60L);
        ZonedDateTime next = now.toLocalDate().atTime(time).atZone(now.getZone());
        if (!next.isAfter(now)) next = now.toLocalDate().plusDays(1).atTime(time).atZone(now.getZone());
        long trigger = next.toInstant().toEpochMilli();
        PendingIntent pending = alarm(context, 0);
        if (Reminders.exactAlarmsAllowed(context)) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending);
                return;
            } catch (SecurityException ignored) {
                // Permission may change while Android registers the alarm.
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending);
    }

    static void deliver(Context context) {
        try {
            if (!enabled(context)) return;
            ZonedDateTime now = ZonedDateTime.now();
            LocalDate today = now.toLocalDate();
            SharedPreferences prefs = UiTheme.preferences(context);
            if (today.toString().equals(prefs.getString(LAST_DELIVERY, ""))) return;

            String content = summarize(new TaskStore(context).read(), now);
            NotificationManager notifications = context.getSystemService(NotificationManager.class);
            if (content == null) {
                notifications.cancel("daily-summary", 1);
                return;
            }
            if (!notifications.areNotificationsEnabled()) return;
            NotificationChannel channel = notifications.getNotificationChannel(CHANNEL);
            if (channel == null || channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return;
            Intent open = new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            Notification notification = new Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_reminder)
                    .setContentTitle("Ringkasan Harian DueKu")
                    .setContentText(content)
                    .setStyle(new Notification.BigTextStyle().bigText(content))
                    .setVisibility(Notification.VISIBILITY_PRIVATE)
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(context, 44, open, PendingIntent.FLAG_IMMUTABLE))
                    .build();
            notifications.notify("daily-summary", 1, notification);
            prefs.edit().putString(LAST_DELIVERY, today.toString()).apply();
        } catch (IllegalStateException | SecurityException ignored) {
            // The next day remains scheduled when data or permission is unavailable.
        } finally {
            schedule(context);
        }
    }

    static String summarize(List<Task> tasks, ZonedDateTime now) {
        int dueToday = 0;
        int sevenDays = 0;
        Task nearest = null;
        long start = now.toInstant().toEpochMilli();
        long tomorrow = now.toLocalDate().plusDays(1).atStartOfDay(now.getZone()).toInstant().toEpochMilli();
        long end = now.plusDays(7).toInstant().toEpochMilli();
        for (Task task : tasks) {
            if (task.done || task.deadline <= start || task.deadline >= end) continue;
            if (task.deadline < tomorrow) dueToday++;
            sevenDays++;
            if (nearest == null || task.deadline < nearest.deadline) nearest = task;
        }
        return nearest == null ? null : dueToday + " tugas hari ini · " + sevenDays
                + " tugas dalam 7 hari\nTenggat terdekat: " + nearest.title;
    }

    private static PendingIntent alarm(Context context, int flags) {
        Intent intent = new Intent(context, ReminderReceiver.class).setAction(ACTION);
        return PendingIntent.getBroadcast(context, 44, intent, flags | PendingIntent.FLAG_IMMUTABLE);
    }
}
