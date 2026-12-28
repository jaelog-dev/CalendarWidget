package dev.jaelog.calendar;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

/** iCalendar expansion and the CalDAV flow against an in-process server. */
public class CalDavTest {

  private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
  private static int passed = 0;

  private static void eq(Object expected, Object actual, String name) {
    if (!expected.equals(actual)) {
      throw new AssertionError("FAIL [" + name + "]\n expected: " + expected + "\n actual:   " + actual);
    }
    passed++;
  }

  private static List<EventItem> parse(String body, String from, String to) {
    return IcsParser.parse(("BEGIN:VCALENDAR\n" + body + "\nEND:VCALENDAR\n").replace("\n", "\r\n"),
        "naver:/c/", "#03C75A", LocalDate.parse(from), LocalDate.parse(to), SEOUL);
  }

  private static String event(String... lines) {
    return "BEGIN:VEVENT\nUID:u1\nSUMMARY:T\n" + String.join("\n", lines) + "\nEND:VEVENT";
  }

  private static String starts(List<EventItem> items) {
    List<String> out = new ArrayList<>();
    for (EventItem e : items) out.add(e.startDate + (e.allDay ? "" : "T" + e.startTime));
    Collections.sort(out);
    return String.join(" ", out);
  }

  private static String rule(String start, String rrule, String from, String to) {
    return starts(parse(event("DTSTART;TZID=Asia/Seoul:" + start, "RRULE:" + rrule), from, to));
  }

  private static void ics() {
    List<EventItem> r = parse(event("DTSTART:20261228T233000Z", "DTEND:20261229T003000Z"), "2026-12-01", "2027-01-31");
    eq("2026-12-29T08:30", starts(r), "utc to local");
    eq("09:30", r.get(0).endTime, "utc end");

    r = parse("BEGIN:VEVENT\nUID:a\nSUMMARY:회의\\, 준비\\n2부 아주 긴\n  제목\nDTSTART;VALUE=DATE:20261230\nDTEND;VALUE=DATE:20270102\n"
        + "BEGIN:VALARM\nSUMMARY:알람\nDTSTART:20200101T000000Z\nEND:VALARM\nEND:VEVENT", "2026-12-01", "2027-01-31");
    eq("회의, 준비 2부 아주 긴 제목", r.get(0).title, "unescape + unfold + nested alarm");
    eq("2026-12-30..2027-01-01", r.get(0).startDate + ".." + r.get(0).endDate, "all-day exclusive end");

    r = parse(event("DTSTART;TZID=Asia/Seoul:20261229T220000", "DTEND;TZID=Asia/Seoul:20261230T000000"), "2026-12-01", "2027-01-31");
    eq("2026-12-29", r.get(0).endDate, "midnight end stays on the first day");
    r = parse(event("DTSTART;TZID=\"Asia/Tokyo\":20261229T100000", "DURATION:PT90M"), "2026-12-01", "2027-01-31");
    eq("11:30", r.get(0).endTime, "duration + quoted tzid");
    r = parse(event("DTSTART;TZID=Korea Standard Time:20261229T100000"), "2026-12-01", "2027-01-31");
    eq("2026-12-29T10:00", starts(r), "unknown tzid falls back");

    eq("2027-01-04T09:00 2027-01-06T09:00 2027-01-11T09:00",
        rule("20270104T090000", "FREQ=WEEKLY;BYDAY=MO,WE;COUNT=3", "2027-01-01", "2027-02-28"), "weekly count");
    eq("2027-01-05T09:00 2027-01-19T09:00",
        rule("20270105T090000", "FREQ=WEEKLY;INTERVAL=2;UNTIL=20270119T000000Z", "2027-01-01", "2027-02-28"), "biweekly until utc");
    eq("2027-01-12T09:00 2027-02-09T09:00",
        rule("20270112T090000", "FREQ=MONTHLY;BYDAY=2TU", "2027-01-01", "2027-02-28"), "second tuesday");
    eq("2027-01-29T09:00 2027-02-26T09:00",
        rule("20270129T090000", "FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-1", "2027-01-01", "2027-02-28"), "last weekday");
    eq("2027-01-31T09:00 2027-03-31T09:00",
        rule("20270131T090000", "FREQ=MONTHLY", "2027-01-01", "2027-04-15"), "31st skips short months");
    eq("2027-01-31T09:00 2027-02-28T09:00",
        rule("20270131T090000", "FREQ=MONTHLY;BYMONTHDAY=-1", "2027-01-01", "2027-03-15"), "last day of month");
    eq("2027-05-08T09:00",
        rule("19900508T090000", "FREQ=YEARLY", "2027-01-01", "2027-12-31"), "old yearly birthday");
    eq("2027-01-30T09:00 2027-01-31T09:00",
        rule("20100101T090000", "FREQ=DAILY", "2027-01-30", "2027-01-31"), "old daily");
    eq("2027-01-04T09:00",
        rule("20270104T090000", "FREQ=HOURLY", "2027-01-01", "2027-02-28"), "unsupported rule keeps the first");

    String master = event("DTSTART;TZID=Asia/Seoul:20270104T090000", "DTEND;TZID=Asia/Seoul:20270104T100000",
        "RRULE:FREQ=WEEKLY;COUNT=5", "EXDATE;TZID=Asia/Seoul:20270111T090000");
    String moved = event("RECURRENCE-ID;TZID=Asia/Seoul:20270118T090000", "DTSTART;TZID=Asia/Seoul:20270119T150000");
    String cancelled = event("RECURRENCE-ID:20270125T000000Z", "DTSTART;TZID=Asia/Seoul:20270125T090000", "STATUS:CANCELLED");
    eq("2027-01-04T09:00 2027-01-19T15:00 2027-02-01T09:00",
        starts(parse(master + "\n" + moved + "\n" + cancelled, "2027-01-01", "2027-02-28")), "exdate, moved, cancelled");
    eq("2027-01-04 2027-01-18",
        starts(parse(event("DTSTART;VALUE=DATE:20270104", "RRULE:FREQ=WEEKLY;UNTIL=20270118",
            "EXDATE;VALUE=DATE:20270111"), "2027-01-01", "2027-02-28")), "all-day exdate");
    eq("", starts(parse(event("DTSTART:garbage"), "2027-01-01", "2027-02-28")), "malformed start is dropped");
  }

  private static final List<String> requests = new ArrayList<>();

  private static void reply(HttpExchange ex, int code, String body) throws java.io.IOException {
    byte[] b = body.getBytes(StandardCharsets.UTF_8);
    ex.sendResponseHeaders(code, b.length == 0 ? -1 : 0); // 0 = chunked
    if (b.length > 0) ex.getResponseBody().write(b);
    ex.close();
  }

  private static String multi(String inner) {
    return "<?xml version='1.0' encoding='UTF-8'?><D:multistatus xmlns:D='DAV:' xmlns:C='urn:ietf:params:xml:ns:caldav'"
        + " xmlns:A='http://apple.com/ns/ical/'>" + inner + "</D:multistatus>";
  }

  private static String prop(String href, String inner) {
    return "<D:response><D:href>" + href + "</D:href><D:propstat><D:prop>" + inner
        + "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>";
  }

  private static void server() throws Exception {
    HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
    String good = "Basic " + Base64.getEncoder().encodeToString("me:app-pw".getBytes(StandardCharsets.UTF_8));
    String ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:1\r\nSUMMARY:치과 &amp; 점심\r\nDTSTART:20270105T010000Z\r\nEND:VEVENT\r\nEND:VCALENDAR";
    s.createContext("/", ex -> {
      String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
      String path = ex.getRequestURI().getRawPath();
      requests.add(ex.getRequestMethod() + " " + path);
      if (!good.equals(ex.getRequestHeaders().getFirst("Authorization"))) {
        reply(ex, 401, "");
      } else if (path.equals("/.well-known/caldav")) {
        ex.getResponseHeaders().add("Location", "/dav/");
        reply(ex, 301, "");
      } else if (path.equals("/dav/")) {
        reply(ex, 207, multi(prop("/dav/", "<D:current-user-principal><D:href>/p/me/</D:href></D:current-user-principal>")));
      } else if (path.equals("/p/me/")) {
        reply(ex, 207, multi(prop("/p/me/", "<C:calendar-home-set><D:href>/c/me/</D:href></C:calendar-home-set>")));
      } else if (path.equals("/c/me/")) {
        String cal = "<D:resourcetype><D:collection/><C:calendar/></D:resourcetype>";
        reply(ex, 207, multi(prop("/c/me/", "<D:resourcetype><D:collection/></D:resourcetype>")
            + prop("/c/me/1/", cal + "<D:displayname>내 캘린더</D:displayname><A:calendar-color>#ff8800FF</A:calendar-color>")
            + prop("/c/me/todo/", cal + "<C:supported-calendar-component-set><C:comp name='VTODO'/></C:supported-calendar-component-set>")));
      } else if (body.contains("calendar-multiget")) {
        reply(ex, 207, multi(prop("/c/me/1/b.ics", "<C:calendar-data>" + ics.replace("UID:1", "UID:2") + "</C:calendar-data>")));
      } else if (path.equals("/c/me/1/")) {
        reply(ex, 207, multi(prop("/c/me/1/a.ics", "<C:calendar-data>" + ics + "</C:calendar-data>")
            + prop("/c/me/1/b.ics", "<D:getetag>1</D:getetag>")));
      } else {
        reply(ex, 404, "");
      }
    });
    s.start();
    try {
      String origin = "http://127.0.0.1:" + s.getAddress().getPort();
      CalDavClient client = new CalDavClient(new DavHttp(origin, "me", "app-pw"));
      List<CalDavClient.Collection> cals = client.listCalendars();
      eq(1, cals.size(), "only event calendars");
      eq("/c/me/1/ 내 캘린더 #FF8800", cals.get(0).path + " " + cals.get(0).name + " " + cals.get(0).colorHex, "calendar meta");
      List<EventItem> evs = client.fetchEvents("/c/me/1/", "naver:/c/me/1/", "#FF8800",
          LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), SEOUL);
      eq("2027-01-05T10:00 2027-01-05T10:00", starts(evs), "inline + multiget events");
      eq("치과 & 점심", evs.get(0).title, "xml entity in title");
      eq(true, requests.contains("REPORT /c/me/1/"), "uses REPORT");
      try {
        new CalDavClient(new DavHttp(origin, "me", "wrong")).listCalendars();
        throw new AssertionError("wrong password accepted");
      } catch (AuthRequiredException e) {
        passed++;
      }
    } finally {
      s.stop(0);
    }
    DavHttp https = new DavHttp("https://caldav.example.com", "me", "pw");
    eq("/x/", https.toPath("/", "http://caldav.example.com/x/"), "same host href");
    for (String evil : new String[] {"https://evil.example/x/", "//evil.example/x/", "https://caldav.example.com:8443/"}) {
      try {
        https.toPath("/", evil);
        throw new AssertionError("followed " + evil);
      } catch (java.io.IOException e) {
        passed++;
      }
    }
    try {
      new DavHttp("http://caldav.example.com", "me", "pw");
      throw new AssertionError("plain http accepted");
    } catch (IllegalArgumentException e) {
      passed++;
    }
  }

  public static void main(String[] args) throws Exception {
    ics();
    server();
    if (args.length > 0) { // optional: real TLS handshake + rejected login, needs network
      try {
        new CalDavClient(new DavHttp(args[0], "nobody", "invalid")).listCalendars();
        throw new AssertionError("login unexpectedly accepted");
      } catch (AuthRequiredException e) {
        passed++;
      }
    }
    System.out.println("PASS: " + passed + " assertions succeeded");
  }
}
