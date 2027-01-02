package id.tenggat.kuliah;

import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class DeadlineWidget extends AppWidgetProvider {
    static final String ADD_TASK = "id.tenggat.kuliah.WIDGET_ADD_TASK";
    private static final int JOB_ID = 43;
    private static final int[] ROWS = {R.id.widget_row1, R.id.widget_row2, R.id.widget_row3};
    private static final int[] STRIPES = {R.id.widget_stripe1, R.id.widget_stripe2, R.id.widget_stripe3};
    private static final int[] TITLES = {R.id.widget_title1, R.id.widget_title2, R.id.widget_title3};
    private static final int[] META = {R.id.widget_meta1, R.id.widget_meta2, R.id.widget_meta3};
    private static final int[] PILLS = {R.id.widget_pill1, R.id.widget_pill2, R.id.widget_pill3};

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        refresh(context);
        schedule(context);
    }

    @Override public void onDisabled(Context context) {
        context.getSystemService(JobScheduler.class).cancel(JOB_ID);
    }

    static void schedule(Context context) {
        AppWidgetManager manager = manager(context);
        if (manager == null || manager.getAppWidgetIds(provider(context)).length == 0) return;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(JOB_ID) == null) {
            scheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, DeadlineWidgetJob.class))
                    .setPeriodic(30 * 60_000L).setPersisted(true).build());
        }
    }

    static void refresh(Context context) {
        AppWidgetManager manager = manager(context);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(provider(context));
        if (ids.length == 0) return;
        List<Task> upcoming = new ArrayList<>();
        try {
            for (Task task : new TaskStore(context).read()) if (!task.done) upcoming.add(task);
        } catch (IllegalStateException ignored) {
            // Show the empty state while local data is unavailable.
        }
        long now = System.currentTimeMillis();
        upcoming.sort(deadlineOrder(now));
        CourseNames.resolve(context, upcoming.subList(0, Math.min(ROWS.length, upcoming.size())));
        UiTheme theme = UiTheme.resolve(context);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.deadline_widget);
        boolean dark = theme.isDark;
        views.setInt(R.id.widget_root, "setBackgroundResource",
                dark ? R.drawable.widget_bg_dark : R.drawable.widget_bg_light);
        views.setInt(R.id.widget_header_band, "setBackgroundResource",
                dark ? R.drawable.widget_header_dark : R.drawable.widget_header_light);
        views.setInt(R.id.widget_header_divider, "setBackgroundColor", theme.heroBorder);
        views.setTextColor(R.id.widget_header, theme.heroText);
        views.setTextViewText(R.id.widget_count_badge, upcoming.size() + " aktif");
        views.setInt(R.id.widget_count_badge, "setBackgroundResource",
                upcoming.isEmpty()
                        ? (dark ? R.drawable.widget_pill_safe_dark : R.drawable.widget_pill_safe_light)
                        : (dark ? R.drawable.widget_pill_urgent_dark : R.drawable.widget_pill_urgent_light));
        views.setTextColor(R.id.widget_count_badge, upcoming.isEmpty() ? theme.safe : theme.heroBadgeText);
        views.setInt(R.id.widget_add, "setBackgroundResource",
                dark ? R.drawable.widget_add_dark : R.drawable.widget_add_light);
        views.setTextColor(R.id.widget_add, theme.onPrimary);
        views.setInt(R.id.widget_empty_box, "setBackgroundResource",
                dark ? R.drawable.widget_row_dark : R.drawable.widget_row_light);
        views.setInt(R.id.widget_empty_icon, "setColorFilter", theme.safe);
        views.setTextColor(R.id.widget_empty, theme.text);
        views.setTextColor(R.id.widget_empty_sub, theme.muted);
        views.setViewVisibility(R.id.widget_empty_box, upcoming.isEmpty() ? View.VISIBLE : View.GONE);
        views.setOnClickPendingIntent(R.id.widget_add, open(context, null));
        for (int i = 0; i < ROWS.length; i++) {
            views.setViewVisibility(ROWS[i], i < upcoming.size() ? View.VISIBLE : View.GONE);
            if (i >= upcoming.size()) continue;
            Task task = upcoming.get(i);
            String course = CourseNames.get(context, task);
            if (course.isEmpty()) course = "Mata kuliah belum tersedia";
            long remaining = task.deadline - now;
            boolean overdue = remaining <= 0;
            boolean urgent = !overdue && remaining < Task.URGENT_WINDOW;
            int stripeColor = overdue ? theme.overdue : urgent ? theme.urgent : theme.safe;
            int pillBg = overdue
                    ? (dark ? R.drawable.widget_pill_overdue_dark : R.drawable.widget_pill_overdue_light)
                    : urgent
                    ? (dark ? R.drawable.widget_pill_urgent_dark : R.drawable.widget_pill_urgent_light)
                    : (dark ? R.drawable.widget_pill_safe_dark : R.drawable.widget_pill_safe_light);
            views.setInt(ROWS[i], "setBackgroundResource",
                    dark ? R.drawable.widget_row_dark : R.drawable.widget_row_light);
            views.setInt(STRIPES[i], "setBackgroundColor", stripeColor);
            views.setTextViewText(TITLES[i], clamp(task.title, 200));
            views.setTextColor(TITLES[i], theme.text);
            views.setTextViewText(META[i], clamp(course, 200));
            views.setTextColor(META[i], theme.muted);
            views.setTextViewText(PILLS[i], shortRemainingText(remaining));
            views.setTextColor(PILLS[i], stripeColor);
            views.setInt(PILLS[i], "setBackgroundResource", pillBg);
            views.setOnClickPendingIntent(ROWS[i], open(context, task));
        }
        try {
            manager.updateAppWidget(ids, views);
        } catch (RuntimeException error) {
            Log.w("DueKu", "Widget belum dapat diperbarui.", error);
        }
    }

    static Comparator<Task> deadlineOrder(long now) {
        // Fill unused slots with the most recently missed deadlines.
        return (a, b) -> {
            boolean past = a.deadline <= now;
            if (past != (b.deadline <= now)) return past ? 1 : -1;
            return past ? Long.compare(b.deadline, a.deadline) : Long.compare(a.deadline, b.deadline);
        };
    }

    private static String clamp(String text, int maxLength) {
        if (text.codePointCount(0, text.length()) <= maxLength) return text;
        return text.substring(0, text.offsetByCodePoints(0, maxLength)) + "…";
    }

    static String remainingText(long remaining) {
        if (remaining <= 0) return "Terlambat";
        long minutes = 1 + (remaining - 1) / 60_000;
        if (remaining >= Task.URGENT_WINDOW) return (remaining / Task.URGENT_WINDOW) + " hari lagi";
        if (remaining >= 3_600_000L) return (remaining / 3_600_000L) + " jam lagi";
        return minutes + " menit lagi";
    }

    static String shortRemainingText(long remaining) {
        if (remaining <= 0) return "Lewat";
        long minutes = 1 + (remaining - 1) / 60_000;
        if (remaining >= Task.URGENT_WINDOW) return (remaining / Task.URGENT_WINDOW) + " hari";
        if (remaining >= 3_600_000L) return (remaining / 3_600_000L) + " jam";
        return minutes + " mnt";
    }

    private static PendingIntent open(Context context, Task task) {
        Intent intent = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (task == null) {
            intent.setAction(ADD_TASK);
        } else {
            intent.setData(new Uri.Builder().scheme("dueku").authority("task").appendPath(task.id).build())
                    .putExtra(Reminders.EXTRA_TASK_ID, task.id);
        }
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static ComponentName provider(Context context) {
        return new ComponentName(context, DeadlineWidget.class);
    }

    private static AppWidgetManager manager(Context context) {
        return AppWidgetManager.getInstance(context);
    }
}
