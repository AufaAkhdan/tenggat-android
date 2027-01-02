package id.tenggat.kuliah;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (DailySummary.ACTION.equals(intent.getAction())) {
            DailySummary.deliver(context);
            return;
        }
        boolean reminder = Reminders.ACTION_REMIND.equals(intent.getAction());
        if (!reminder) {
            DailySummary.schedule(context);
            DeadlineWidget.schedule(context);
            DeadlineWidget.refresh(context);
        }
        try {
            Reminders.refresh(context, reminder ? intent.getLongExtra(Reminders.EXTRA_ALARM_TIME, -1L) : -1L);
        } catch (IllegalStateException error) {
            Log.e("Tenggat", "Gagal memulihkan pengingat", error);
        }
        try {
            CalendarSync.ensureJob(context);
        } catch (RuntimeException error) {
            Log.e("Tenggat", "Gagal memulihkan jadwal kalender", error);
        }
    }
}
