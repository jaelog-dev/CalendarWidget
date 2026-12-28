package dev.jaelog.calendar;

import android.content.Context;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pulls every connected source into one event cache. A failing source keeps its last good data. */
public final class SyncManager {

  public static final class Result {
    public final boolean ok;
    public final int eventCount;
    public final String message;

    Result(boolean ok, int eventCount, String message) {
      this.ok = ok;
      this.eventCount = eventCount;
      this.message = message;
    }
  }

  private static final List<CalendarSource> SOURCES = Collections.unmodifiableList(Arrays.<CalendarSource>asList(
      new DeviceCalendarSource(), new NaverCalendarSource(), new TimeTreeClient()));

  private SyncManager() {}

  static LocalDate windowStart() {
    return LocalDate.now().minusMonths(6);
  }

  static LocalDate windowEnd() {
    return LocalDate.now().plusMonths(12);
  }

  public static CalendarSource source(String key) {
    for (CalendarSource s : SOURCES) {
      if (s.key().equals(key)) return s;
    }
    throw new IllegalArgumentException(key);
  }

  public static boolean anyConnected(Context ctx) {
    for (CalendarSource s : SOURCES) {
      if (s.isConnected(ctx)) return true;
    }
    return false;
  }

  public static synchronized void disconnect(Context ctx, String key) {
    source(key).disconnect(ctx);
    List<CalendarStore.CalendarMeta> calendars = new ArrayList<>();
    Set<String> selected = CalendarStore.getSelectedCalendarIds(ctx);
    for (CalendarStore.CalendarMeta m : CalendarStore.loadCalendars(ctx)) {
      if (CalendarStore.sourceOf(m.id).equals(key)) selected.remove(m.id);
      else calendars.add(m);
    }
    CalendarStore.saveCalendars(ctx, calendars);
    CalendarStore.setSelectedCalendarIds(ctx, selected);
    List<EventItem> events = new ArrayList<>();
    for (EventItem ev : CalendarStore.loadEvents(ctx)) {
      if (!CalendarStore.sourceOf(ev.calendarId).equals(key)) events.add(ev);
    }
    CalendarStore.saveEvents(ctx, events);
  }

  public static synchronized Result syncAll(Context ctx, boolean refreshCalendarList) {
    List<CalendarStore.CalendarMeta> known = CalendarStore.loadCalendars(ctx);
    List<EventItem> cached = CalendarStore.loadEvents(ctx);
    List<CalendarStore.CalendarMeta> calendars = new ArrayList<>();
    Map<String, EventItem> merged = new LinkedHashMap<>();
    List<String> errors = new ArrayList<>();
    boolean any = false;

    for (CalendarSource src : SOURCES) {
      if (!src.isConnected(ctx)) continue;
      any = true;
      List<CalendarStore.CalendarMeta> mine = new ArrayList<>();
      for (CalendarStore.CalendarMeta m : known) {
        if (CalendarStore.sourceOf(m.id).equals(src.key())) mine.add(m);
      }
      try {
        if (refreshCalendarList || mine.isEmpty()) {
          List<CalendarStore.CalendarMeta> fresh = src.fetchCalendars(ctx);
          selectNew(ctx, mine, fresh);
          mine = fresh;
        }
        Set<String> selected = CalendarStore.getSelectedCalendarIds(ctx);
        List<EventItem> events = new ArrayList<>();
        for (CalendarStore.CalendarMeta m : mine) {
          if (selected.contains(m.id)) events.addAll(src.fetchEvents(ctx, m));
        }
        putAll(merged, events);
      } catch (Exception e) {
        String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        errors.add(src.label() + ": " + msg);
        for (EventItem ev : cached) {
          if (CalendarStore.sourceOf(ev.calendarId).equals(src.key())) merged.put(keyOf(ev), ev);
        }
      }
      calendars.addAll(mine);
    }

    // The user may have unticked a calendar while we were downloading.
    Set<String> selectedNow = CalendarStore.getSelectedCalendarIds(ctx);
    List<EventItem> result = new ArrayList<>();
    for (EventItem ev : merged.values()) {
      if (selectedNow.contains(ev.calendarId)) result.add(ev);
    }
    CalendarStore.saveCalendars(ctx, calendars);
    CalendarStore.saveEvents(ctx, result);

    String message = !any ? "연결된 캘린더가 없습니다"
        : errors.isEmpty() ? "일정 " + result.size() + "건 동기화 완료"
        : String.join("\n", errors);
    boolean ok = any && errors.isEmpty();
    CalendarStore.setSyncMeta(ctx, System.currentTimeMillis(), ok ? "OK" : message);
    return new Result(ok, result.size(), message);
  }

  /** Calendars seen for the first time start out visible; earlier choices are left alone. */
  private static void selectNew(
      Context ctx, List<CalendarStore.CalendarMeta> before, List<CalendarStore.CalendarMeta> fresh) {
    Set<String> old = new HashSet<>();
    for (CalendarStore.CalendarMeta m : before) old.add(m.id);
    Set<String> selected = CalendarStore.getSelectedCalendarIds(ctx);
    for (CalendarStore.CalendarMeta m : fresh) {
      if (!old.contains(m.id)) selected.add(m.id);
    }
    CalendarStore.setSelectedCalendarIds(ctx, selected);
  }

  private static void putAll(Map<String, EventItem> merged, List<EventItem> events) {
    for (EventItem ev : events) merged.put(keyOf(ev), ev);
  }

  private static String keyOf(EventItem ev) {
    return ev.calendarId + ":" + ev.id;
  }
}
