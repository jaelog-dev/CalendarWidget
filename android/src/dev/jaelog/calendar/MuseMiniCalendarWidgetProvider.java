package dev.jaelog.calendar;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MuseMiniCalendarWidgetProvider extends AppWidgetProvider {

  public static final String ACTION_MINI_SELECT_DAY = "dev.jaelog.calendar.ACTION_MINI_SELECT_DAY";
  public static final String ACTION_MINI_TODAY = "dev.jaelog.calendar.ACTION_MINI_TODAY";
  public static final String ACTION_MINI_SYNC = "dev.jaelog.calendar.ACTION_MINI_SYNC";

  private static final ExecutorService SYNC_EXECUTOR = Executors.newSingleThreadExecutor();

  public static void updateAllWidgets(Context ctx) {
    AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
    ComponentName cn = new ComponentName(ctx, MuseMiniCalendarWidgetProvider.class);
    int[] ids = mgr.getAppWidgetIds(cn);
    if (ids == null || ids.length == 0) return;
    for (int id : ids) {
      updateSingleWidget(ctx, mgr, id);
    }
  }

  public static void updateSingleWidget(Context ctx, AppWidgetManager mgr, int appWidgetId) {
    LocalDate today = LocalDate.now();
    int year = today.getYear();
    int month = today.getMonthValue();
    String selDateStr = CalendarMath.formatDate(today);
    boolean mondayStart = CalendarStore.isMondayStart(ctx);
    boolean dark = MuseCalendarWidgetProvider.isDarkTheme(ctx);
    boolean showEventDots = CalendarStore.isShowEventDots(ctx);
    List<EventItem> allEvents = CalendarStore.loadEvents(ctx);

    Bundle opts = mgr.getAppWidgetOptions(appWidgetId);
    int minW = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 150) : 150;
    int portH = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) : 0;
    if (portH <= 0) {
      portH = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 150) : 150;
    }
    int[] dims = WidgetRenderer.computeSafeDimensions(minW, portH);

    Bitmap bmp = WidgetRenderer.renderMini(
        dims[0],
        dims[1],
        year,
        month,
        selDateStr,
        allEvents,
        mondayStart,
        dark,
        showEventDots);

    RemoteViews views = new RemoteViews(ctx.getPackageName(), R.layout.widget_mini_calendar);
    views.setImageViewBitmap(R.id.widget_canvas, bmp);

    // Tapping anywhere on the 2x2 calendar-only widget opens the calendar app
    PendingIntent openCalendarPi = MuseCalendarWidgetProvider.buildOpenCalendarPendingIntent(
        ctx, appWidgetId * 1000 + 960);
    views.setOnClickPendingIntent(R.id.widget_canvas, openCalendarPi);

    mgr.updateAppWidget(appWidgetId, views);
  }

  @Override
  public void onUpdate(Context ctx, AppWidgetManager mgr, int[] appWidgetIds) {
    SyncJobService.schedule(ctx);
    MidnightAlarmScheduler.scheduleNextMidnight(ctx);
    for (int id : appWidgetIds) {
      updateSingleWidget(ctx, mgr, id);
    }
  }

  @Override
  public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager mgr, int appWidgetId, Bundle newOptions) {
    updateSingleWidget(ctx, mgr, appWidgetId);
  }

  @Override
  public void onDeleted(Context ctx, int[] appWidgetIds) {
    for (int id : appWidgetIds) {
      CalendarStore.clearWidgetState(ctx, id);
    }
  }

  @Override
  public void onReceive(final Context ctx, Intent intent) {
    super.onReceive(ctx, intent);
    if (intent == null || intent.getAction() == null) return;
    String action = intent.getAction();
    int appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);

    if (ACTION_MINI_TODAY.equals(action) && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
      LocalDate today = LocalDate.now();
      CalendarStore.setWidgetState(ctx, appWidgetId, today.getYear(), today.getMonthValue(), CalendarMath.formatDate(today), 0);
      updateSingleWidget(ctx, AppWidgetManager.getInstance(ctx), appWidgetId);
      return;
    }

    if (ACTION_MINI_SYNC.equals(action)) {
      final PendingResult pr = goAsync();
      final Context appCtx = ctx.getApplicationContext();
      SYNC_EXECUTOR.execute(new Runnable() {
        @Override
        public void run() {
          final SyncManager.Result res = SyncManager.syncAll(appCtx, false);
          MuseCalendarWidgetProvider.updateAllWidgets(appCtx);
          updateAllWidgets(appCtx);
          new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
              Toast.makeText(appCtx, res.message, Toast.LENGTH_SHORT).show();
              pr.finish();
            }
          });
        }
      });
      return;
    }

    if (Intent.ACTION_DATE_CHANGED.equals(action)
        || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
        || Intent.ACTION_TIME_CHANGED.equals(action)) {
      updateAllWidgets(ctx);
    }
  }
}
