package dev.jaelog.calendar;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MuseCalendarWidgetProvider extends AppWidgetProvider {

  public static final String ACTION_SELECT_DAY = "dev.jaelog.calendar.ACTION_SELECT_DAY";
  public static final String ACTION_TODAY = "dev.jaelog.calendar.ACTION_TODAY";
  public static final String ACTION_SYNC = "dev.jaelog.calendar.ACTION_SYNC";
  public static final String ACTION_CYCLE_EVENT = "dev.jaelog.calendar.ACTION_CYCLE_EVENT";
  public static final String ACTION_NEXT_EVENT = "dev.jaelog.calendar.ACTION_NEXT_EVENT";
  public static final String ACTION_MIDNIGHT_ROLLOVER = "dev.jaelog.calendar.ACTION_MIDNIGHT_ROLLOVER";

  public static final String EXTRA_DATE = "extra_date";
  public static final String EXTRA_YEAR = "extra_year";
  public static final String EXTRA_MONTH = "extra_month";

  private static final ExecutorService SYNC_EXECUTOR = Executors.newSingleThreadExecutor();

  private static final int[] CELL_IDS = new int[] {
      R.id.cell_0, R.id.cell_1, R.id.cell_2, R.id.cell_3, R.id.cell_4, R.id.cell_5, R.id.cell_6,
      R.id.cell_7, R.id.cell_8, R.id.cell_9, R.id.cell_10, R.id.cell_11, R.id.cell_12, R.id.cell_13,
      R.id.cell_14, R.id.cell_15, R.id.cell_16, R.id.cell_17, R.id.cell_18, R.id.cell_19, R.id.cell_20,
      R.id.cell_21, R.id.cell_22, R.id.cell_23, R.id.cell_24, R.id.cell_25, R.id.cell_26, R.id.cell_27,
      R.id.cell_28, R.id.cell_29, R.id.cell_30, R.id.cell_31, R.id.cell_32, R.id.cell_33, R.id.cell_34,
      R.id.cell_35, R.id.cell_36, R.id.cell_37, R.id.cell_38, R.id.cell_39, R.id.cell_40, R.id.cell_41
  };

  public static boolean isDarkTheme(Context ctx) {
    String mode = CalendarStore.getThemeMode(ctx);
    if ("dark".equals(mode)) return true;
    if ("light".equals(mode)) return false;
    int nightMask = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
    return nightMask == Configuration.UI_MODE_NIGHT_YES;
  }

  public static void updateAllWidgets(Context ctx) {
    AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
    ComponentName cn = new ComponentName(ctx, MuseCalendarWidgetProvider.class);
    int[] ids = mgr.getAppWidgetIds(cn);
    if (ids == null || ids.length == 0) return;
    for (int id : ids) {
      updateSingleWidget(ctx, mgr, id);
    }
  }

  public static void updateSingleWidget(Context ctx, AppWidgetManager mgr, int appWidgetId) {
    CalendarStore.syncWidgetDateIfDayChanged(ctx, appWidgetId);
    int[] ym = CalendarStore.getWidgetYearMonth(ctx, appWidgetId);
    int year = ym[0];
    int month = ym[1];
    LocalDate selDate = CalendarStore.getWidgetSelectedDate(ctx, appWidgetId);
    String selDateStr = CalendarMath.formatDate(selDate);
    int eventIndex = CalendarStore.getWidgetEventIndex(ctx, appWidgetId);
    boolean mondayStart = CalendarStore.isMondayStart(ctx);
    boolean dark = isDarkTheme(ctx);
    boolean showEventDots = CalendarStore.isShowEventDots(ctx);
    List<EventItem> allEvents = CalendarStore.loadEvents(ctx);

    Bundle opts = mgr.getAppWidgetOptions(appWidgetId);
    int minW = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280) : 280;
    int portH = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) : 0;
    if (portH <= 0) {
      portH = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 290) : 290;
    }
    int[] dims = WidgetRenderer.computeSafeDimensions(minW, portH);

    Bitmap bmp = WidgetRenderer.render(
        dims[0],
        dims[1],
        year,
        month,
        selDateStr,
        allEvents,
        eventIndex,
        mondayStart,
        dark,
        showEventDots,
        true);

    RemoteViews views = new RemoteViews(ctx.getPackageName(), R.layout.widget_calendar);
    views.setImageViewBitmap(R.id.widget_canvas, bmp);

    CalendarMath.MonthGrid grid = CalendarMath.buildMonthGrid(year, month, mondayStart);
    views.setViewVisibility(R.id.row_5, grid.rows == 6 ? View.VISIBLE : View.GONE);

    // Header buttons
    PendingIntent openCalendarHeaderPi = buildOpenCalendarPendingIntent(ctx, appWidgetId * 1000 + 901);
    views.setOnClickPendingIntent(R.id.btn_open_tt_header, openCalendarHeaderPi);

    Intent openApp = new Intent(ctx, MainActivity.class);
    openApp.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    PendingIntent appPi = PendingIntent.getActivity(
        ctx,
        appWidgetId * 1000 + 902,
        openApp,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    views.setOnClickPendingIntent(R.id.btn_menu, appPi);

    views.setOnClickPendingIntent(
        R.id.btn_today_pill,
        buildBroadcastPi(ctx, appWidgetId * 1000 + 905, ACTION_TODAY, appWidgetId, null, 0, 0));

    views.setOnClickPendingIntent(
        R.id.btn_sync,
        buildBroadcastPi(ctx, appWidgetId * 1000 + 903, ACTION_SYNC, appWidgetId, null, 0, 0));

    // Bottom event bar (single centered item drawn by WidgetRenderer):
    // Left/center 78% opens the calendar app; right 22% cycles to next event when multiple exist
    PendingIntent openCalendarBarPi = buildOpenCalendarPendingIntent(ctx, appWidgetId * 1000 + 904);
    views.setOnClickPendingIntent(R.id.btn_event_open_tt, openCalendarBarPi);

    List<EventItem> dayEvents = CalendarMath.getEventsForDate(allEvents, selDateStr);
    if (dayEvents.size() > 1) {
      views.setOnClickPendingIntent(
          R.id.btn_event_next,
          buildBroadcastPi(ctx, appWidgetId * 1000 + 906, ACTION_CYCLE_EVENT, appWidgetId, selDateStr, year, month));
    } else {
      views.setOnClickPendingIntent(R.id.btn_event_next, openCalendarBarPi);
    }

    // Calendar cell click listeners
    for (int i = 0; i < grid.cells.size() && i < CELL_IDS.length; i++) {
      CalendarMath.DayCell cell = grid.cells.get(i);
      views.setOnClickPendingIntent(
          CELL_IDS[i],
          buildBroadcastPi(
              ctx,
              appWidgetId * 1000 + i,
              ACTION_SELECT_DAY,
              appWidgetId,
              cell.dateStr,
              cell.year,
              cell.month));
    }

    mgr.updateAppWidget(appWidgetId, views);
  }

  public static PendingIntent buildOpenCalendarPendingIntent(Context ctx, int requestCode) {
    return PendingIntent.getActivity(
        ctx,
        requestCode,
        CalendarLauncher.intent(ctx),
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  private static PendingIntent buildBroadcastPi(
      Context ctx,
      int requestCode,
      String action,
      int appWidgetId,
      String dateStr,
      int year,
      int month) {
    Intent intent = new Intent(ctx, MuseCalendarWidgetProvider.class);
    intent.setAction(action);
    intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
    if (dateStr != null) intent.putExtra(EXTRA_DATE, dateStr);
    if (year > 0) intent.putExtra(EXTRA_YEAR, year);
    if (month > 0) intent.putExtra(EXTRA_MONTH, month);
    return PendingIntent.getBroadcast(
        ctx,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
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

    if (ACTION_SELECT_DAY.equals(action) && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
      String dateStr = intent.getStringExtra(EXTRA_DATE);
      LocalDate parsed = CalendarMath.parseDateOrNull(dateStr);
      if (parsed != null) {
        int targetYear = intent.getIntExtra(EXTRA_YEAR, parsed.getYear());
        int targetMonth = intent.getIntExtra(EXTRA_MONTH, parsed.getMonthValue());
        CalendarStore.setWidgetState(ctx, appWidgetId, targetYear, targetMonth, CalendarMath.formatDate(parsed), 0);
        updateSingleWidget(ctx, AppWidgetManager.getInstance(ctx), appWidgetId);
      }
      return;
    }

    if (ACTION_TODAY.equals(action) && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
      LocalDate today = LocalDate.now();
      CalendarStore.setWidgetState(ctx, appWidgetId, today.getYear(), today.getMonthValue(), CalendarMath.formatDate(today), 0);
      updateSingleWidget(ctx, AppWidgetManager.getInstance(ctx), appWidgetId);
      return;
    }

    if (ACTION_CYCLE_EVENT.equals(action) && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
      int[] ym = CalendarStore.getWidgetYearMonth(ctx, appWidgetId);
      LocalDate sel = CalendarStore.getWidgetSelectedDate(ctx, appWidgetId);
      String selStr = CalendarMath.formatDate(sel);
      List<EventItem> dayEvents = CalendarMath.getEventsForDate(CalendarStore.loadEvents(ctx), selStr);
      int nextIdx = dayEvents.isEmpty() ? 0 : (CalendarStore.getWidgetEventIndex(ctx, appWidgetId) + 1) % dayEvents.size();
      CalendarStore.setWidgetState(ctx, appWidgetId, ym[0], ym[1], selStr, nextIdx);
      updateSingleWidget(ctx, AppWidgetManager.getInstance(ctx), appWidgetId);
      return;
    }

    if (ACTION_SYNC.equals(action)) {
      final PendingResult pr = goAsync();
      final Context appCtx = ctx.getApplicationContext();
      SYNC_EXECUTOR.execute(new Runnable() {
        @Override
        public void run() {
          final SyncManager.Result res = SyncManager.syncAll(appCtx, false);
          updateAllWidgets(appCtx);
          MuseMiniCalendarWidgetProvider.updateAllWidgets(appCtx);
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

    if (ACTION_MIDNIGHT_ROLLOVER.equals(action)
        || Intent.ACTION_DATE_CHANGED.equals(action)
        || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
        || Intent.ACTION_TIME_CHANGED.equals(action)) {
      MidnightAlarmScheduler.scheduleNextMidnight(ctx);
      updateAllWidgets(ctx);
      MuseMiniCalendarWidgetProvider.updateAllWidgets(ctx);
    }
  }
}
