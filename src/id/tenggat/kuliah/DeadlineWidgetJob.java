package id.tenggat.kuliah;

import android.app.job.JobParameters;
import android.app.job.JobService;

public final class DeadlineWidgetJob extends JobService {
    @Override public boolean onStartJob(JobParameters parameters) {
        DeadlineWidget.refresh(this);
        return false;
    }

    @Override public boolean onStopJob(JobParameters parameters) {
        return false;
    }
}
