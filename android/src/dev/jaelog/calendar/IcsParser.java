package dev.jaelog.calendar;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Turns iCalendar (RFC 5545) text into widget events, expanding recurrences within a date window. */
public final class IcsParser {

  private static final int MAX_PERIODS = 40000; // ~110 years of a daily rule
  private static final List<String> WEEKDAYS = Arrays.asList("MO", "TU", "WE", "TH", "FR", "SA", "SU");
  private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.US);

  private IcsParser() {}

  private static final class Prop {
    final Map<String, String> params = new HashMap<>();
    String value = "";
  }

  private static final class Moment {
    final LocalDateTime local;
    final ZoneId zone;
    final boolean dateOnly;

    Moment(LocalDateTime local, ZoneId zone, boolean dateOnly) {
      this.local = local;
      this.zone = zone;
      this.dateOnly = dateOnly;
    }

    long epoch() {
      return epochOf(local, dateOnly ? ZoneOffset.UTC : zone);
    }
  }

  private static final class VEvent {
    String uid = "";
    String title = "";
    boolean cancelled;
    Moment start;
    Moment end;
    Duration duration;
    Moment recurrenceId;
    String rrule = "";
    final List<Moment> exdates = new ArrayList<>();
    final List<Moment> rdates = new ArrayList<>();
  }

  public static List<EventItem> parse(
      String ics, String calendarId, String colorHex, LocalDate from, LocalDate to, ZoneId zone) {
    List<VEvent> events = readEvents(ics, zone);
    Map<String, Set<Long>> overridden = new HashMap<>();
    for (VEvent ev : events) {
      if (ev.recurrenceId == null) continue;
      Set<Long> set = overridden.get(ev.uid);
      if (set == null) overridden.put(ev.uid, set = new HashSet<>());
      set.add(ev.recurrenceId.epoch());
    }

    List<EventItem> out = new ArrayList<>();
    for (VEvent ev : events) {
      if (ev.cancelled) continue;
      ZoneId z = ev.start.dateOnly ? ZoneOffset.UTC : ev.start.zone;
      Set<LocalDateTime> starts = new TreeSet<>();
      if (ev.recurrenceId != null || ev.rrule.isEmpty()) {
        starts.add(ev.start.local);
      } else {
        // The window is in the device zone; two days of slack cover any zone difference.
        starts.addAll(expand(ev.start, ev.rrule, to.plusDays(2)));
      }
      Set<Long> skip = new HashSet<>();
      if (ev.recurrenceId == null) {
        for (Moment m : ev.rdates) {
          starts.add(m.dateOnly || ev.start.dateOnly
              ? m.local
              : ZonedDateTime.of(m.local, m.zone).withZoneSameInstant(z).toLocalDateTime());
        }
        for (Moment m : ev.exdates) skip.add(m.epoch());
        if (overridden.containsKey(ev.uid)) skip.addAll(overridden.get(ev.uid));
      }
      for (LocalDateTime s : starts) {
        if (skip.contains(epochOf(s, z))) continue;
        EventItem item = toItem(ev, s, calendarId, colorHex, zone);
        if (item.endDate.compareTo(CalendarMath.formatDate(from)) >= 0
            && item.startDate.compareTo(CalendarMath.formatDate(to)) <= 0) {
          out.add(item);
        }
      }
    }
    return out;
  }

  private static EventItem toItem(VEvent ev, LocalDateTime s, String calendarId, String colorHex, ZoneId zone) {
    String id = ev.uid + "@" + s;
    if (ev.start.dateOnly) {
      long days = 1;
      if (ev.end != null) days = ChronoUnit.DAYS.between(ev.start.local.toLocalDate(), ev.end.local.toLocalDate());
      else if (ev.duration != null) days = ev.duration.toDays();
      LocalDate first = s.toLocalDate();
      LocalDate last = first.plusDays(Math.max(1, days) - 1); // DTEND is exclusive
      return new EventItem(id, calendarId, ev.title, true,
          CalendarMath.formatDate(first), CalendarMath.formatDate(last), "", "", 3, colorHex);
    }
    Duration length = Duration.ZERO;
    if (ev.end != null) length = Duration.ofSeconds(ev.end.epoch() - ev.start.epoch());
    else if (ev.duration != null) length = ev.duration;
    if (length.isNegative()) length = Duration.ZERO;
    ZonedDateTime start = ZonedDateTime.of(s, ev.start.zone);
    ZonedDateTime end = start.plus(length).withZoneSameInstant(zone);
    start = start.withZoneSameInstant(zone);
    return new EventItem(id, calendarId, ev.title, false,
        CalendarMath.formatDate(start.toLocalDate()), CalendarMath.resolveTimedEndDate(start, end),
        start.format(TIME_FMT), end.format(TIME_FMT), 3, colorHex);
  }

  private static long epochOf(LocalDateTime local, ZoneId zone) {
    return ZonedDateTime.of(local, zone).toEpochSecond();
  }

  // ---- iCalendar text ----

  private static List<VEvent> readEvents(String ics, ZoneId fallbackZone) {
    List<VEvent> out = new ArrayList<>();
    String[] lines = ics.replace("\r\n", "\n").replace("\n ", "").replace("\n\t", "").split("\n");
    VEvent cur = null;
    int nested = 0; // VALARM etc. inside a VEVENT
    for (String line : lines) {
      int nameEnd = 0;
      while (nameEnd < line.length() && line.charAt(nameEnd) != ':' && line.charAt(nameEnd) != ';') nameEnd++;
      if (nameEnd == line.length()) continue;
      String name = line.substring(0, nameEnd).toUpperCase(Locale.US);
      Prop p = readProp(line, nameEnd);
      if ("BEGIN".equals(name)) {
        if (cur != null) nested++;
        else if ("VEVENT".equalsIgnoreCase(p.value.trim())) cur = new VEvent();
      } else if ("END".equals(name)) {
        if (nested > 0) nested--;
        else if (cur != null) {
          if (cur.start != null) out.add(cur);
          cur = null;
        }
      } else if (cur != null && nested == 0) {
        try {
          apply(cur, name, p, fallbackZone);
        } catch (RuntimeException ignored) {
          // One malformed property must not hide the rest of the calendar.
        }
      }
    }
    return out;
  }

  private static Prop readProp(String line, int pos) {
    Prop p = new Prop();
    int i = pos;
    while (i < line.length() && line.charAt(i) == ';') {
      int start = ++i;
      boolean quoted = false;
      while (i < line.length() && (quoted || (line.charAt(i) != ';' && line.charAt(i) != ':'))) {
        if (line.charAt(i) == '"') quoted = !quoted;
        i++;
      }
      String[] kv = line.substring(start, i).split("=", 2);
      if (kv.length == 2) p.params.put(kv[0].toUpperCase(Locale.US), kv[1].replace("\"", ""));
    }
    p.value = i < line.length() ? line.substring(i + 1) : "";
    return p;
  }

  private static void apply(VEvent ev, String name, Prop p, ZoneId fallback) {
    switch (name) {
      case "UID": ev.uid = p.value.trim(); break;
      case "SUMMARY": ev.title = unescape(p.value); break;
      case "STATUS": ev.cancelled = "CANCELLED".equalsIgnoreCase(p.value.trim()); break;
      case "DTSTART": ev.start = moment(p.value, p, fallback); break;
      case "DTEND": ev.end = moment(p.value, p, fallback); break;
      case "DURATION": ev.duration = duration(p.value.trim()); break;
      case "RRULE": ev.rrule = p.value.trim().toUpperCase(Locale.US); break;
      case "RECURRENCE-ID": ev.recurrenceId = moment(p.value, p, fallback); break;
      case "EXDATE": for (String v : p.value.split(",")) ev.exdates.add(moment(v, p, fallback)); break;
      case "RDATE": for (String v : p.value.split(",")) ev.rdates.add(moment(v.split("/")[0], p, fallback)); break;
      default: break;
    }
  }

  private static Moment moment(String raw, Prop p, ZoneId fallback) {
    String v = raw.trim();
    LocalDate date = LocalDate.parse(v.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE);
    if (v.length() == 8) return new Moment(date.atStartOfDay(), fallback, true);
    int sec = v.length() >= 15 ? Integer.parseInt(v.substring(13, 15)) : 0;
    LocalTime time = LocalTime.of(
        Integer.parseInt(v.substring(9, 11)), Integer.parseInt(v.substring(11, 13)), Math.min(59, sec));
    ZoneId zone = fallback;
    String tzid = p.params.get("TZID");
    if (v.endsWith("Z")) {
      zone = ZoneOffset.UTC;
    } else if (tzid != null) {
      try {
        zone = ZoneId.of(tzid.trim());
      } catch (RuntimeException ignored) {
        // Non-IANA name: assume the device zone.
      }
    }
    return new Moment(date.atTime(time), zone, false);
  }

  private static Duration duration(String v) {
    if (v.endsWith("W")) return Duration.ofDays(7L * Long.parseLong(v.replaceAll("[^0-9]", "")));
    return Duration.parse(v);
  }

  private static String unescape(String s) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '\\' && i + 1 < s.length()) {
        char n = s.charAt(++i);
        sb.append(n == 'n' || n == 'N' ? ' ' : n);
      } else {
        sb.append(c);
      }
    }
    return sb.toString().trim();
  }

  // ---- Recurrence ----

  static List<LocalDateTime> expand(Moment dtstart, String rrule, LocalDate until) {
    LocalDateTime first = dtstart.local;
    List<LocalDateTime> out = new ArrayList<>();
    out.add(first);
    try {
      Map<String, String> r = new HashMap<>();
      for (String part : rrule.split(";")) {
        String[] kv = part.split("=", 2);
        if (kv.length == 2) r.put(kv[0].trim(), kv[1].trim());
      }
      String freq = r.get("FREQ");
      boolean supported = Arrays.asList("DAILY", "WEEKLY", "MONTHLY", "YEARLY").contains(freq)
          && !r.containsKey("BYWEEKNO") && !r.containsKey("BYYEARDAY") && !r.containsKey("BYHOUR")
          && !r.containsKey("BYMINUTE") && !r.containsKey("BYSECOND")
          && !("YEARLY".equals(freq) && r.containsKey("BYDAY") && !r.containsKey("BYMONTH"));
      if (!supported) return out; // show at least the first occurrence

      int interval = r.containsKey("INTERVAL") ? Math.max(1, Integer.parseInt(r.get("INTERVAL"))) : 1;
      int count = r.containsKey("COUNT") ? Integer.parseInt(r.get("COUNT")) : Integer.MAX_VALUE;
      LocalDateTime last = until.atTime(LocalTime.MAX);
      if (r.containsKey("UNTIL")) {
        Moment u = moment(r.get("UNTIL"), new Prop(), dtstart.zone);
        LocalDateTime limit = u.dateOnly
            ? u.local.toLocalDate().atTime(LocalTime.MAX)
            : dtstart.dateOnly
                ? u.local
                : ZonedDateTime.of(u.local, u.zone).withZoneSameInstant(dtstart.zone).toLocalDateTime();
        if (limit.isBefore(last)) last = limit;
      }
      List<Integer> months = ints(r.get("BYMONTH"));
      List<Integer> monthDays = ints(r.get("BYMONTHDAY"));
      List<Integer> setPos = ints(r.get("BYSETPOS"));
      List<String> byDay = r.containsKey("BYDAY") ? Arrays.asList(r.get("BYDAY").split(",")) : new ArrayList<String>();
      int wkst = r.containsKey("WKST") ? Math.max(0, WEEKDAYS.indexOf(r.get("WKST"))) : 0;

      int seen = 1;
      LocalDate base = first.toLocalDate();
      for (int k = 0; k < MAX_PERIODS && seen < count; k++) {
        long step = (long) k * interval;
        TreeSet<LocalDate> set = new TreeSet<>();
        LocalDate periodStart;
        if ("DAILY".equals(freq)) {
          periodStart = base.plusDays(step);
          if (matches(periodStart, months, monthDays, byDay)) set.add(periodStart);
        } else if ("WEEKLY".equals(freq)) {
          int back = Math.floorMod(base.getDayOfWeek().getValue() - 1 - wkst, 7);
          periodStart = base.minusDays(back).plusWeeks(step);
          for (int d = 0; d < 7; d++) {
            LocalDate day = periodStart.plusDays(d);
            boolean hit = byDay.isEmpty()
                ? day.getDayOfWeek() == base.getDayOfWeek()
                : byDay.contains(WEEKDAYS.get(day.getDayOfWeek().getValue() - 1));
            if (hit && (months.isEmpty() || months.contains(day.getMonthValue()))) set.add(day);
          }
        } else if ("MONTHLY".equals(freq)) {
          YearMonth ym = YearMonth.from(base).plusMonths(step);
          periodStart = ym.atDay(1);
          if (months.isEmpty() || months.contains(ym.getMonthValue())) addMonth(set, ym, monthDays, byDay, base);
        } else {
          int year = (int) (base.getYear() + step);
          periodStart = LocalDate.of(year, 1, 1);
          List<Integer> ms = months.isEmpty() ? Arrays.asList(base.getMonthValue()) : months;
          for (int m : ms) addMonth(set, YearMonth.of(year, m), monthDays, byDay, base);
        }
        if (periodStart.atStartOfDay().isAfter(last)) break;

        List<LocalDate> days = new ArrayList<>(set);
        if (!setPos.isEmpty()) {
          TreeSet<LocalDate> picked = new TreeSet<>();
          for (int pos : setPos) {
            int idx = pos > 0 ? pos - 1 : days.size() + pos;
            if (pos != 0 && idx >= 0 && idx < days.size()) picked.add(days.get(idx));
          }
          days = new ArrayList<>(picked);
        }
        for (LocalDate day : days) {
          LocalDateTime occ = day.atTime(first.toLocalTime());
          if (!occ.isAfter(first)) continue; // DTSTART itself is already counted
          if (occ.isAfter(last) || seen >= count) return out;
          out.add(occ);
          seen++;
        }
      }
    } catch (RuntimeException ignored) {
      // Malformed rule: keep whatever was expanded so far.
    }
    return out;
  }

  private static boolean matches(LocalDate d, List<Integer> months, List<Integer> monthDays, List<String> byDay) {
    return (months.isEmpty() || months.contains(d.getMonthValue()))
        && (monthDays.isEmpty() || monthDays.contains(d.getDayOfMonth())
            || monthDays.contains(d.getDayOfMonth() - d.lengthOfMonth() - 1))
        && (byDay.isEmpty() || byDay.contains(WEEKDAYS.get(d.getDayOfWeek().getValue() - 1)));
  }

  private static void addMonth(
      Set<LocalDate> set, YearMonth ym, List<Integer> monthDays, List<String> byDay, LocalDate base) {
    int len = ym.lengthOfMonth();
    if (monthDays.isEmpty() && byDay.isEmpty()) {
      if (base.getDayOfMonth() <= len) set.add(ym.atDay(base.getDayOfMonth())); // no 31st: skipped, per RFC
      return;
    }
    for (int d = 1; d <= len; d++) {
      LocalDate day = ym.atDay(d);
      boolean dayOk = monthDays.isEmpty() || monthDays.contains(d) || monthDays.contains(d - len - 1);
      if (dayOk && (byDay.isEmpty() || matchesOrdinal(day, len, byDay))) set.add(day);
    }
  }

  private static boolean matchesOrdinal(LocalDate day, int len, List<String> byDay) {
    DayOfWeek dow = day.getDayOfWeek();
    int fromStart = (day.getDayOfMonth() - 1) / 7 + 1;
    int fromEnd = -((len - day.getDayOfMonth()) / 7 + 1);
    for (String raw : byDay) {
      String token = raw.trim();
      if (!token.endsWith(WEEKDAYS.get(dow.getValue() - 1))) continue;
      String ord = token.substring(0, token.length() - 2).replace("+", "");
      if (ord.isEmpty()) return true;
      int n = Integer.parseInt(ord);
      if (n == fromStart || n == fromEnd) return true;
    }
    return false;
  }

  private static List<Integer> ints(String csv) {
    List<Integer> out = new ArrayList<>();
    if (csv != null) for (String s : csv.split(",")) out.add(Integer.parseInt(s.trim().replace("+", "")));
    return out;
  }
}
