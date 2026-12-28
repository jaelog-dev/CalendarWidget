package dev.jaelog.calendar;

import android.content.Context;
import java.util.List;

/** One place events come from. Calendar ids are prefixed per source, see {@link CalendarStore#sourceOf}. */
public interface CalendarSource {
  String key();

  String label();

  boolean isConnected(Context ctx);

  List<CalendarStore.CalendarMeta> fetchCalendars(Context ctx) throws Exception;

  List<EventItem> fetchEvents(Context ctx, CalendarStore.CalendarMeta calendar) throws Exception;

  /** Forgets credentials / opt-in for this source. Cached data is removed by {@link SyncManager}. */
  void disconnect(Context ctx);
}
