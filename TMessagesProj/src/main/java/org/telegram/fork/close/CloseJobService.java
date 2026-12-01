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
 * The look at the close people while the app is not open: Android runs it after the chosen time, when there is a
 * network, and delays it to save the battery, the longer the telephone sleeps.
 */
public class CloseJobService extends JobService {

    /**
     * Android repeats a job no oftener than every quarter of an hour, so each run plans the next one itself. The two
     * ids take turns: planning the id that is running would stop it.
     */
    private static final int FIRST_ID = 730201;
    private static final int SECOND_ID = 730202;
    private static final long TICK_MS = 4000L;
    private static final long LIMIT_MS = 5 * 60 * 1000L;

    private Runnable tick;

    /** Plans the next look while some listed account wants notifications about someone, else drops the plan. */
    public static void schedule() {
        try {
            JobScheduler scheduler = scheduler();
            if (!wanted()) {
                scheduler.cancel(FIRST_ID);
                scheduler.cancel(SECOND_ID);
                return;
            }
            long wait = CloseWatch.wake();
            for (JobInfo job : scheduler.getAllPendingJobs()) {
                if ((job.getId() == FIRST_ID || job.getId() == SECOND_ID) && job.getMinLatencyMillis() == wait) {
                    // planning it again would start its wait anew
                    return;
                }
            }
            scheduler.cancel(FIRST_ID);
            scheduler.cancel(SECOND_ID);
            plan(scheduler, FIRST_ID, wait);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static JobScheduler scheduler() {
        return (JobScheduler) ApplicationLoader.applicationContext.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    }

    private static void plan(JobScheduler scheduler, int id, long wait) {
        scheduler.schedule(new JobInfo.Builder(id,
                new ComponentName(ApplicationLoader.applicationContext, CloseJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(wait)
                .setPersisted(true)
                .build());
    }

    static boolean wants(int account) {
        if (!ForkAccounts.isListed(account) || !CloseWatch.hasPeople(account)) {
            return false;
        }
        CloseBook book = CloseWatch.book(account);
        return book.notifies() || book.remindsDates() || book.digests();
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
        if (!wanted()) {
            schedule();
            return false;
        }
        try {
            // first of all, so that the chain goes on even if this run is cut short
            plan(scheduler(), params.getJobId() == FIRST_ID ? SECOND_ID : FIRST_ID, CloseWatch.wake());
        } catch (Exception e) {
            FileLog.e(e);
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (wants(a)) {
                ConnectionsManager.getInstance(a).resumeNetworkMaybe();
                CloseWatch.refresh(a, false);
            }
        }
        // the dates written down here need no answer from the server
        CloseReminders.checkAll();
        long until = SystemClock.elapsedRealtime() + LIMIT_MS;
        tick = new Runnable() {
            @Override
            public void run() {
                if (!CloseWatch.busy() && !CloseNotifier.busy() || SystemClock.elapsedRealtime() > until) {
                    tick = null;
                    CloseReminders.checkAll();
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
