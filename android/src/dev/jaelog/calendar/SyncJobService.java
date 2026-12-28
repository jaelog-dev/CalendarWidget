package dev.jaelog.calendar;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SyncJobService extends JobService {

  private static final int JOB_ID = 4201;
  private static final long PERIOD_MS = 30L * 60L * 1000L; // 30 minutes
  private final ExecutorService executor = Executors.newSingleThreadExecutor();

  public static void schedule(Context ctx) {
    try {
      JobScheduler scheduler = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
      if (scheduler == null) return;
      ComponentName serviceName = new ComponentName(ctx, SyncJobService.class);
      JobInfo info = new JobInfo.Builder(JOB_ID, serviceName)
          .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
          .setPeriodic(PERIOD_MS)
          .setPersisted(true)
          .build();
      scheduler.schedule(info);
    } catch (Exception ignored) {}
  }

  @Override
  public boolean onStartJob(final JobParameters params) {
    final Context appCtx = getApplicationContext();
    executor.execute(new Runnable() {
      @Override
      public void run() {
        try {
          MidnightAlarmScheduler.scheduleNextMidnight(appCtx);
          SyncManager.syncAll(appCtx, false);
          MuseCalendarWidgetProvider.updateAllWidgets(appCtx);
          MuseMiniCalendarWidgetProvider.updateAllWidgets(appCtx);
        } finally {
          jobFinished(params, false);
        }
      }
    });
    return true;
  }

  @Override
  public boolean onStopJob(JobParameters params) {
    return false;
  }
}
