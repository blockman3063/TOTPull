package io.blockman.totpull.backup;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * Periodic local SAF backup worker. Declared in the manifest by the Settings integration track.
 */
public class AutoBackupJobService extends JobService {

    @Override
    public boolean onStartJob(JobParameters params) {
        AutoBackupManager.runBackupIfDue(getApplicationContext());
        jobFinished(params, false);
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}