package dev.jaelog.calendar;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Calendars already synced to the phone (Google, Samsung, Outlook, ...), read through Android's
 * calendar provider. No Google API key, OAuth or network access is involved.
 */
public final class DeviceCalendarSource implements CalendarSource {

  public static final String KEY = "device";
  private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.US);

  @Override
  public String key() {
    return KEY;
  }

  @Override
  public String label() {
    return "구글·기기 캘린더";
  }

  public static boolean hasPermission(Context ctx) {
    return ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
  }

  @Override
  public boolean isConnected(Context ctx) {
    return CalendarStore.isDeviceEnabled(ctx) && hasPermission(ctx);
  }

  @Override
  public void disconnect(Context ctx) {
    CalendarStore.setDeviceEnabled(ctx, false);
  }

  @Override
  public List<CalendarStore.CalendarMeta> fetchCalendars(Context ctx) {
    List<CalendarStore.CalendarMeta> out = new ArrayList<>();
    String[] cols = {
        CalendarContract.Calendars._ID,
        CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
        CalendarContract.Calendars.ACCOUNT_NAME,
        CalendarContract.Calendars.ACCOUNT_TYPE,
        CalendarContract.Calendars.CALENDAR_COLOR
    };
    try (Cursor c = ctx.getContentResolver().query(
        CalendarContract.Calendars.CONTENT_URI, cols, CalendarContract.Calendars.VISIBLE + "=1", null, null)) {
      if (c == null) throw new IllegalStateException("기기 캘린더를 읽지 못했습니다");
      while (c.moveToNext()) {
        String name = c.getString(1);
        String account = c.getString(2);
        boolean google = "com.google".equals(c.getString(3));
        String shown = name == null || name.isEmpty() ? "캘린더" : name;
        if (google) shown = shown.equals(account) ? "Google · " + account : "Google · " + shown;
        out.add(new CalendarStore.CalendarMeta(KEY + ":" + c.getLong(0), shown, hex(c.getInt(4))));
      }
    }
    return out;
  }

  @Override
  public List<EventItem> fetchEvents(Context ctx, CalendarStore.CalendarMeta calendar) {
    ZoneId zone = ZoneId.systemDefault();
    LocalDate from = SyncManager.windowStart();
    LocalDate to = SyncManager.windowEnd();
    Uri.Builder uri = CalendarContract.Instances.CONTENT_URI.buildUpon();
    ContentUris.appendId(uri, from.atStartOfDay(zone).toInstant().toEpochMilli());
    ContentUris.appendId(uri, to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli());
    String[] cols = {
        CalendarContract.Instances.EVENT_ID,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.DISPLAY_COLOR,
        CalendarContract.Instances.STATUS,
        CalendarContract.Instances.SELF_ATTENDEE_STATUS
    };
    String localId = calendar.id.substring(KEY.length() + 1);
    List<EventItem> out = new ArrayList<>();
    try (Cursor c = ctx.getContentResolver().query(
        uri.build(), cols, CalendarContract.Instances.CALENDAR_ID + "=?", new String[] {localId}, null)) {
      if (c == null) throw new IllegalStateException("기기 일정을 읽지 못했습니다");
      while (c.moveToNext()) {
        if (!c.isNull(6) && c.getInt(6) == CalendarContract.Events.STATUS_CANCELED) continue;
        if (c.getInt(7) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue;
        boolean allDay = c.getInt(3) == 1;
        long begin = c.getLong(1);
        long end = Math.max(begin, c.getLong(2));
        // The provider stores all-day events as UTC midnights, whatever the device zone is.
        ZoneId z = allDay ? ZoneOffset.UTC : zone;
        ZonedDateTime s = Instant.ofEpochMilli(begin).atZone(z);
        ZonedDateTime e = Instant.ofEpochMilli(end).atZone(z);
        out.add(new EventItem(
            c.getLong(0) + "@" + begin,
            calendar.id,
            c.getString(4),
            allDay,
            CalendarMath.formatDate(s.toLocalDate()),
            CalendarMath.resolveTimedEndDate(s, e),
            s.format(TIME_FMT),
            e.format(TIME_FMT),
            3,
            c.isNull(5) ? calendar.colorHex : hex(c.getInt(5))));
      }
    }
    return out;
  }

  private static String hex(int color) {
    return String.format(Locale.US, "#%06X", color & 0xFFFFFF);
  }
}
