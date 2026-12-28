package dev.jaelog.calendar;

import android.app.Activity;
import android.content.Context;
import java.util.Collections;
import java.util.List;

/** TimeTree has no public API, so this build has no TimeTree sync. The source is never connected. */
public final class TimeTreeClient implements CalendarSource {

  public static final String KEY = "timetree";
  public static final boolean AVAILABLE = false;

  @Override
  public String key() {
    return KEY;
  }

  @Override
  public String label() {
    return "TimeTree";
  }

  @Override
  public boolean isConnected(Context ctx) {
    return false;
  }

  @Override
  public List<CalendarStore.CalendarMeta> fetchCalendars(Context ctx) {
    return Collections.emptyList();
  }

  @Override
  public List<EventItem> fetchEvents(Context ctx, CalendarStore.CalendarMeta calendar) {
    return Collections.emptyList();
  }

  @Override
  public void disconnect(Context ctx) {}

  static void openLogin(Activity activity, Runnable onDone) {}
}
