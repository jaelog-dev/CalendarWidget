package dev.jaelog.calendar;

import android.content.Context;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Naver Calendar over its CalDAV endpoint, using an application password. Read-only. */
public final class NaverCalendarSource implements CalendarSource {

  public static final String KEY = "naver";
  private static final String ORIGIN = "https://caldav.calendar.naver.com";

  @Override
  public String key() {
    return KEY;
  }

  @Override
  public String label() {
    return "네이버 캘린더";
  }

  @Override
  public boolean isConnected(Context ctx) {
    return SecretStore.has(ctx, KEY);
  }

  @Override
  public void disconnect(Context ctx) {
    SecretStore.clear(ctx, KEY);
  }

  /** Checks the credentials against the server and stores them only when they work. */
  public static void connect(Context ctx, String user, String appPassword) throws Exception {
    new CalDavClient(new DavHttp(ORIGIN, user, appPassword)).listCalendars();
    SecretStore.save(ctx, KEY, user, appPassword);
  }

  private static CalDavClient client(Context ctx) throws Exception {
    String[] cred = SecretStore.load(ctx, KEY);
    if (cred == null) throw new AuthRequiredException("다시 연결해 주세요");
    return new CalDavClient(new DavHttp(ORIGIN, cred[0], cred[1]));
  }

  @Override
  public List<CalendarStore.CalendarMeta> fetchCalendars(Context ctx) throws Exception {
    List<CalendarStore.CalendarMeta> out = new ArrayList<>();
    for (CalDavClient.Collection c : client(ctx).listCalendars()) {
      out.add(new CalendarStore.CalendarMeta(KEY + ":" + c.path, "네이버 · " + c.name, c.colorHex));
    }
    return out;
  }

  @Override
  public List<EventItem> fetchEvents(Context ctx, CalendarStore.CalendarMeta calendar) throws Exception {
    return client(ctx).fetchEvents(
        calendar.id.substring(KEY.length() + 1),
        calendar.id,
        calendar.colorHex.isEmpty() ? "#03C75A" : calendar.colorHex,
        SyncManager.windowStart(),
        SyncManager.windowEnd(),
        ZoneId.systemDefault());
  }
}
