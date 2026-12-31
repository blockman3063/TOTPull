package io.blockman.totpull.backup;

import android.app.job.JobParameters;
import android.app.job.JobService;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Periodic local auto-backup worker. Runs off the main thread on a dedicated daemon executor.
 */
public class AutoBackupJobService extends JobService {

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "totpull-auto-backup");
        thread.setDaemon(true);
        return thread;
    });

    private final Object lock = new Object();
    private Future<?> runningJob;

    @Override
    public boolean onStartJob(JobParameters params) {
        synchronized (lock) {
            if (runningJob != null) {
                runningJob.cancel(true);
                runningJob = null;
            }
            final Future<?>[] self = new Future<?>[1];
            self[0] = executor.submit(() -> {
                try {
                    AutoBackupManager.runBackupIfDue(getApplicationContext());
                } finally {
                    synchronized (lock) {
                        if (runningJob == self[0]) {
                            runningJob = null;
                        }
                    }
                    jobFinished(params, false);
                }
            });
            runningJob = self[0];
        }
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        synchronized (lock) {
            if (runningJob != null) {
                runningJob.cancel(true);
                runningJob = null;
            }
        }
        return false;
    }

    @Override
    public void onDestroy() {
        synchronized (lock) {
            if (runningJob != null) {
                runningJob.cancel(true);
                runningJob = null;
            }
        }
        executor.shutdownNow();
        super.onDestroy();
    }
}