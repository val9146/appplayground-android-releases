package space.appplayground.app;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * PB-279: periodic (15 min) background new-report check, scheduled by
 * ReportNotifier.schedule() with JobScheduler (persisted, any network).
 */
public final class ReportCheckJob extends JobService {
    private volatile Thread worker;

    @Override
    public boolean onStartJob(final JobParameters params) {
        worker = new Thread(() -> {
            try {
                ReportNotifier.check(getApplicationContext(), null);
            } catch (Throwable ignored) {
            } finally {
                jobFinished(params, false);
            }
        }, "apg-report-check");
        worker.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread t = worker;
        if (t != null) t.interrupt();
        return false; // periodic job runs again next period
    }
}
