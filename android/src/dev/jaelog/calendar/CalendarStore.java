package dev.jaelog.calendar;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

public final class CalendarStore {

  public static final String PREFS_NAME = "muse_calendar_prefs";
  private static final String KEY_THEME_MODE = "theme_mode"; // system | light | dark
  private static final String KEY_START_MONDAY = "start_monday";
  private static final String KEY_SHOW_EVENT_DOTS = "show_event_dots";
  private static final String KEY_SELECTED_CAL_IDS = "selected_calendar_ids";
  private static final String KEY_DEVICE_ENABLED = "device_calendar_enabled";
  private static final String KEY_TAP_TARGET = "tap_target";
  private static final String KEY_CALENDARS_JSON = "calendars_json";
  private static final String KEY_LAST_SYNC_MS = "last_sync_ms";
  private static final String KEY_LAST_SYNC_STATUS = "last_sync_status";
  private static final String CACHE_FILE_NAME = "events_cache.json";

  public static final class CalendarMeta {
    public final String id;
    public final String name;
    public final String colorHex;

    public CalendarMeta(String id, String name, String colorHex) {
      this.id = id == null ? "" : id;
      this.colorHex = colorHex == null ? "" : colorHex;
      this.name = (name == null || name.isEmpty()) ? this.id : name;
    }
  }

  private CalendarStore() {}

  private static SharedPreferences prefs(Context ctx) {
    return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
  }

  /** Device and Naver ids carry a prefix; bare ids are TimeTree's (from versions before 1.0). */
  public static String sourceOf(String calendarId) {
    if (calendarId.startsWith(DeviceCalendarSource.KEY + ":")) return DeviceCalendarSource.KEY;
    if (calendarId.startsWith(NaverCalendarSource.KEY + ":")) return NaverCalendarSource.KEY;
    return TimeTreeClient.KEY;
  }

  public static boolean isDeviceEnabled(Context ctx) {
    return prefs(ctx).getBoolean(KEY_DEVICE_ENABLED, false);
  }

  public static void setDeviceEnabled(Context ctx, boolean enabled) {
    prefs(ctx).edit().putBoolean(KEY_DEVICE_ENABLED, enabled).apply();
  }

  public static String getTapTarget(Context ctx) {
    return prefs(ctx).getString(KEY_TAP_TARGET, CalendarLauncher.AUTO);
  }

  public static void setTapTarget(Context ctx, String target) {
    prefs(ctx).edit().putString(KEY_TAP_TARGET, target).apply();
  }

  public static String getThemeMode(Context ctx) {
    return prefs(ctx).getString(KEY_THEME_MODE, "system");
  }

  public static void setThemeMode(Context ctx, String mode) {
    if (!"light".equals(mode) && !"dark".equals(mode)) {
      mode = "system";
    }
    prefs(ctx).edit().putString(KEY_THEME_MODE, mode).apply();
  }

  public static boolean isMondayStart(Context ctx) {
    return prefs(ctx).getBoolean(KEY_START_MONDAY, false);
  }

  public static void setMondayStart(Context ctx, boolean mondayStart) {
    prefs(ctx).edit().putBoolean(KEY_START_MONDAY, mondayStart).apply();
  }

  public static boolean isShowEventDots(Context ctx) {
    return prefs(ctx).getBoolean(KEY_SHOW_EVENT_DOTS, true);
  }

  public static void setShowEventDots(Context ctx, boolean show) {
    prefs(ctx).edit().putBoolean(KEY_SHOW_EVENT_DOTS, show).apply();
  }

  public static long getLastSyncMs(Context ctx) {
    return prefs(ctx).getLong(KEY_LAST_SYNC_MS, 0L);
  }

  public static String getLastSyncStatus(Context ctx) {
    return prefs(ctx).getString(KEY_LAST_SYNC_STATUS, "미연동");
  }

  public static void setSyncMeta(Context ctx, long ms, String status) {
    prefs(ctx).edit()
        .putLong(KEY_LAST_SYNC_MS, ms)
        .putString(KEY_LAST_SYNC_STATUS, status == null ? "" : status)
        .apply();
  }

  public static void saveCalendars(Context ctx, List<CalendarMeta> list) {
    JSONArray arr = new JSONArray();
    for (CalendarMeta m : list) {
      JSONObject o = new JSONObject();
      try {
        o.put("id", m.id);
        o.put("name", m.name);
        o.put("color", m.colorHex);
        arr.put(o);
      } catch (Exception ignored) {}
    }
    prefs(ctx).edit().putString(KEY_CALENDARS_JSON, arr.toString()).apply();
  }

  public static List<CalendarMeta> loadCalendars(Context ctx) {
    List<CalendarMeta> out = new ArrayList<>();
    String raw = prefs(ctx).getString(KEY_CALENDARS_JSON, "[]");
    try {
      JSONArray arr = new JSONArray(raw);
      for (int i = 0; i < arr.length(); i++) {
        JSONObject o = arr.optJSONObject(i);
        if (o == null) continue;
        String id = o.optString("id", "");
        String name = o.optString("name", id);
        if (!id.isEmpty()) {
          out.add(new CalendarMeta(id, name, o.optString("color", "")));
        }
      }
    } catch (Exception ignored) {}
    return out;
  }

  public static Set<String> getSelectedCalendarIds(Context ctx) {
    Set<String> set = new HashSet<>();
    String raw = prefs(ctx).getString(KEY_SELECTED_CAL_IDS, "[]");
    try {
      JSONArray arr = new JSONArray(raw);
      for (int i = 0; i < arr.length(); i++) {
        String id = arr.optString(i, "");
        if (!id.isEmpty()) set.add(id);
      }
    } catch (Exception ignored) {}
    return set;
  }

  public static void setSelectedCalendarIds(Context ctx, Set<String> ids) {
    JSONArray arr = new JSONArray();
    if (ids != null) {
      for (String id : ids) {
        if (id != null && !id.isEmpty()) arr.put(id);
      }
    }
    prefs(ctx).edit().putString(KEY_SELECTED_CAL_IDS, arr.toString()).apply();
  }

  public static LocalDate getWidgetSelectedDate(Context ctx, int appWidgetId) {
    String raw = prefs(ctx).getString("widget_" + appWidgetId + "_selected_date", null);
    LocalDate parsed = CalendarMath.parseDateOrNull(raw);
    return parsed != null ? parsed : LocalDate.now();
  }

  public static int[] getWidgetYearMonth(Context ctx, int appWidgetId) {
    LocalDate today = LocalDate.now();
    SharedPreferences sp = prefs(ctx);
    int y = sp.getInt("widget_" + appWidgetId + "_year", today.getYear());
    int m = sp.getInt("widget_" + appWidgetId + "_month", today.getMonthValue());
    if (m < 1 || m > 12) {
      y = today.getYear();
      m = today.getMonthValue();
    }
    return new int[] { y, m };
  }

  public static int getWidgetEventIndex(Context ctx, int appWidgetId) {
    return prefs(ctx).getInt("widget_" + appWidgetId + "_event_index", 0);
  }

  public static void setWidgetState(Context ctx, int appWidgetId, int year, int month, String selectedDateStr, int eventIndex) {
    String todayStr = CalendarMath.formatDate(LocalDate.now());
    prefs(ctx).edit()
        .putInt("widget_" + appWidgetId + "_year", year)
        .putInt("widget_" + appWidgetId + "_month", month)
        .putString("widget_" + appWidgetId + "_selected_date", selectedDateStr)
        .putInt("widget_" + appWidgetId + "_event_index", Math.max(0, eventIndex))
        .putString("widget_" + appWidgetId + "_saved_on_day", todayStr)
        .apply();
  }

  public static void syncWidgetDateIfDayChanged(Context ctx, int appWidgetId) {
    SharedPreferences sp = prefs(ctx);
    String savedOnDay = sp.getString("widget_" + appWidgetId + "_saved_on_day", null);
    String selectedDate = sp.getString("widget_" + appWidgetId + "_selected_date", null);
    LocalDate today = LocalDate.now();
    if (CalendarMath.shouldAutoRolloverToToday(savedOnDay, selectedDate, today)) {
      setWidgetState(ctx, appWidgetId, today.getYear(), today.getMonthValue(), CalendarMath.formatDate(today), 0);
    }
  }

  public static void clearWidgetState(Context ctx, int appWidgetId) {
    prefs(ctx).edit()
        .remove("widget_" + appWidgetId + "_year")
        .remove("widget_" + appWidgetId + "_month")
        .remove("widget_" + appWidgetId + "_selected_date")
        .remove("widget_" + appWidgetId + "_event_index")
        .remove("widget_" + appWidgetId + "_saved_on_day")
        .apply();
  }

  public static synchronized void saveEvents(Context ctx, List<EventItem> events) {
    JSONArray arr = new JSONArray();
    if (events != null) {
      for (EventItem ev : events) {
        if (ev == null) continue;
        try {
          JSONObject o = new JSONObject();
          o.put("id", ev.id);
          o.put("calendarId", ev.calendarId);
          o.put("title", ev.title);
          o.put("allDay", ev.allDay);
          o.put("startDate", ev.startDate);
          o.put("endDate", ev.endDate);
          o.put("startTime", ev.startTime);
          o.put("endTime", ev.endTime);
          o.put("labelId", ev.labelId);
          o.put("colorHex", ev.colorHex);
          arr.put(o);
        } catch (Exception ignored) {}
      }
    }
    File file = new File(ctx.getApplicationContext().getFilesDir(), CACHE_FILE_NAME);
    File tmp = new File(ctx.getApplicationContext().getFilesDir(), CACHE_FILE_NAME + ".tmp");
    try (FileOutputStream fos = new FileOutputStream(tmp)) {
      fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
      fos.flush();
    } catch (Exception e) {
      return;
    }
    if (!tmp.renameTo(file)) {
      try (FileOutputStream fos = new FileOutputStream(file)) {
        fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
        fos.flush();
      } catch (Exception ignored) {}
      tmp.delete();
    }
  }

  public static synchronized List<EventItem> loadEvents(Context ctx) {
    List<EventItem> out = new ArrayList<>();
    File file = new File(ctx.getApplicationContext().getFilesDir(), CACHE_FILE_NAME);
    if (!file.exists()) return out;
    StringBuilder sb = new StringBuilder();
    try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
      String line;
      while ((line = br.readLine()) != null) {
        sb.append(line);
      }
      JSONArray arr = new JSONArray(sb.toString());
      for (int i = 0; i < arr.length(); i++) {
        JSONObject o = arr.optJSONObject(i);
        if (o == null) continue;
        out.add(new EventItem(
            o.optString("id", ""),
            o.optString("calendarId", ""),
            o.optString("title", ""),
            o.optBoolean("allDay", false),
            o.optString("startDate", ""),
            o.optString("endDate", ""),
            o.optString("startTime", ""),
            o.optString("endTime", ""),
            o.optInt("labelId", 3),
            o.optString("colorHex", "")));
      }
    } catch (Exception ignored) {}
    return out;
  }
}
