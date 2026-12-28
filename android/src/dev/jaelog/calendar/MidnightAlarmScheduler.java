package dev.jaelog.calendar;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import java.time.ZonedDateTime;

public final class MidnightAlarmScheduler {

  private static final int REQUEST_CODE = 4209;

  private MidnightAlarmScheduler() {}

  public static void scheduleNextMidnight(Context ctx) {
    if (ctx == null) return;
    try {
      Context appCtx = ctx.getApplicationContext();
      AlarmManager am = (AlarmManager) appCtx.getSystemService(Context.ALARM_SERVICE);
      if (am == null) return;

      Intent intent = new Intent(appCtx, MuseCalendarWidgetProvider.class);
      intent.setAction(MuseCalendarWidgetProvider.ACTION_MIDNIGHT_ROLLOVER);

      PendingIntent pi = PendingIntent.getBroadcast(
          appCtx,
          REQUEST_CODE,
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

      long triggerAtMs = CalendarMath.computeNextMidnightMillis(ZonedDateTime.now());
      am.setAndAllowWhileIdle(AlarmManager.RTC, triggerAtMs, pi);
    } catch (Exception ignored) {}
  }
}
