package org.telegram.fork.close;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.SystemClock;

import org.telegram.fork.ForkAccounts;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;

/**
 * The look at the close people while the app is not open: Android runs it every few hours, when there is a network,
 * and may delay it to save the battery.
 */
public class CloseJobService extends JobService {

    private static final int JOB_ID = 730201;
    private static final long PERIOD_MS = 3 * 60 * 60 * 1000L;
    private static final long TICK_MS = 4000L;
    private static final long LIMIT_MS = 5 * 60 * 1000L;

    private Runnable tick;

    /** Plans the periodic look while some listed account wants notifications about someone, else drops the plan. */
    public static void schedule() {
        try {
            Context context = ApplicationLoader.applicationContext;
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (!wanted()) {
                scheduler.cancel(JOB_ID);
                return;
            }
            for (JobInfo job : scheduler.getAllPendingJobs()) {
                if (job.getId() == JOB_ID) {
                    // planning it again would start its period anew
                    return;
                }
            }
            scheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, CloseJobService.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(PERIOD_MS)
                    .setPersisted(true)
                    .build());
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static boolean wants(int account) {
        return ForkAccounts.isListed(account) && CloseWatch.hasPeople(account) && CloseWatch.book(account).notifies();
    }

    private static boolean wanted() {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (wants(a)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        ApplicationLoader.postInitApplication();
        boolean any = false;
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (wants(a)) {
                any = true;
                ConnectionsManager.getInstance(a).resumeNetworkMaybe();
                CloseWatch.refresh(a, false);
            }
        }
        if (!any) {
            schedule();
            return false;
        }
        long until = SystemClock.elapsedRealtime() + LIMIT_MS;
        tick = new Runnable() {
            @Override
            public void run() {
                if (!CloseWatch.busy() && !CloseNotifier.busy() || SystemClock.elapsedRealtime() > until) {
                    tick = null;
                    jobFinished(params, false);
                    return;
                }
                // in the background the connection falls asleep again after a while
                for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                    if (wants(a)) {
                        ConnectionsManager.getInstance(a).resumeNetworkMaybe();
                    }
                }
                AndroidUtilities.runOnUIThread(this, TICK_MS);
            }
        };
        AndroidUtilities.runOnUIThread(tick, TICK_MS);
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        if (tick != null) {
            AndroidUtilities.cancelRunOnUIThread(tick);
            tick = null;
        }
        return false;
    }
}
