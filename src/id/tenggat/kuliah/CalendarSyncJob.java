package id.tenggat.kuliah;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.net.Network;
import android.os.Build;

public final class CalendarSyncJob extends JobService {
    private JobParameters running;
    private Runnable cancel;

    @Override public boolean onStartJob(JobParameters parameters) {
        if (!CalendarSync.connected(this)) return false;
        running = parameters;
        Network network = Build.VERSION.SDK_INT >= 28 ? parameters.getNetwork() : null;
        cancel = CalendarSync.sync(this, network, () -> {
            if (running != parameters) return;
            running = null;
            cancel = null;
            jobFinished(parameters, false);
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters parameters) {
        if (running == parameters) {
            running = null;
            Runnable stop = cancel;
            cancel = null;
            if (stop != null) stop.run();
        }
        return false;
    }
}
