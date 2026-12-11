package org.aevora.pocket;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.aevora.pocket.guardian.ActionGrantKeys;
import org.aevora.pocket.guardian.GuardianSettings;
import org.aevora.pocket.guardian.MemoryGateway;
import org.aevora.pocket.guardian.StopEpoch;
import org.aevora.pocket.memory.NoteReview;

/** The Android-scheduled, read-only part of Night Shift. */
public final class NightMemoryJob extends JobService {
    static final int JOB_ID = 0x4543484E;
    static final String MEMORY_ENABLED = "memoryEnabled";
    private static final String OPT_IN = "enabled";
    private static final String CHECKED_AT = "checkedAt";
    private static final String DUPLICATES = "duplicates";
    private static final AtomicReference<Run> ACTIVE = new AtomicReference<>();
    private Run running;

    private static final class Run {
        final JobParameters parameters;
        final long deadline = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(15);
        volatile boolean cancelled;
        Run(JobParameters parameters) { this.parameters = parameters; }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("echo-night-memory", MODE_PRIVATE);
    }

    static boolean optedIn(Context context) { return preferences(context).getBoolean(OPT_IN, false); }
    static long checkedAt(Context context) { return preferences(context).getLong(CHECKED_AT, 0); }
    static int duplicateCount(Context context) { return preferences(context).getInt(DUPLICATES, 0); }

    private static boolean enabled(Context context) {
        return optedIn(context) && context.getSharedPreferences(Chat.class.getSimpleName(), MODE_PRIVATE)
            .getBoolean(MEMORY_ENABLED, false);
    }

    static synchronized boolean setOptIn(Context context, boolean value) {
        preferences(context).edit().putBoolean(OPT_IN, value).apply();
        if (reconcile(context)) return true;
        preferences(context).edit().putBoolean(OPT_IN, false).apply();
        reconcile(context);
        return false;
    }

    static synchronized boolean reconcile(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (!enabled(context)) {
            stopActive();
            if (scheduler != null) scheduler.cancel(JOB_ID);
            return true;
        }
        if (scheduler == null) return false;
        if (scheduler.getPendingJob(JOB_ID) != null) return true;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, NightMemoryJob.class))
            .setPeriodic(TimeUnit.HOURS.toMillis(24), TimeUnit.HOURS.toMillis(6))
            .setPersisted(true)
            .setRequiresCharging(true)
            .setRequiresDeviceIdle(true)
            .setRequiresBatteryNotLow(true)
            .build();
        return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS;
    }

    static void stopActive() {
        Run run = ACTIVE.get();
        if (run != null) run.cancelled = true;
    }

    @Override public boolean onStartJob(JobParameters parameters) {
        Run run = new Run(parameters);
        if (!canRead(run) || !ACTIVE.compareAndSet(null, run)) return false;
        running = run;
        new Thread(() -> review(run), "echo-night-memory").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters parameters) {
        Run run = running;
        if (run != null) {
            run.cancelled = true;
            running = null;
        }
        return false;
    }

    private boolean canRead(Run run) {
        if (run.cancelled || SystemClock.elapsedRealtime() >= run.deadline || !enabled(this)) return false;
        BatteryManager battery = getSystemService(BatteryManager.class);
        PowerManager power = getSystemService(PowerManager.class);
        return battery != null && battery.isCharging() && power != null && !power.isInteractive()
            && power.getCurrentThermalStatus() < PowerManager.THERMAL_STATUS_MODERATE;
    }

    private void review(Run run) {
        int count = -1;
        try {
            StopEpoch stop = new StopEpoch();
            MemoryGateway memory = new MemoryGateway(this, ActionGrantKeys.localTools(stop, null, GuardianSettings.get(this)));
            if (canRead(run)) {
                NoteReview report = memory.reviewDuplicates(stop.current(), true, () -> canRead(run));
                count = report.duplicates.size();
            }
        } catch (Exception unavailable) {
            // A stopped, blocked or unavailable store produces no result.
        } finally {
            int completed = count;
            getMainExecutor().execute(() -> {
                ACTIVE.compareAndSet(run, null);
                if (running != run) return;
                running = null;
                if (completed >= 0 && canRead(run)) {
                    preferences(this).edit().putLong(CHECKED_AT, System.currentTimeMillis())
                        .putInt(DUPLICATES, completed).apply();
                }
                jobFinished(run.parameters, false);
            });
        }
    }
}
