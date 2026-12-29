package id.tenggat.kuliah;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        try {
            Reminders.refresh(context);
        } catch (IllegalStateException error) {
            Log.e("Tenggat", "Gagal memulihkan pengingat", error);
        }
    }
}
