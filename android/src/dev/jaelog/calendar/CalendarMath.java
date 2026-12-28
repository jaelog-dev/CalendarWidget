package dev.jaelog.calendar;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class CalendarMath {

  private CalendarMath() {}

  public static final class DayCell {
    public final int year;
    public final int month; // 1..12
    public final int day;
    public final String dateStr; // YYYY-MM-DD
    public final boolean inCurrentMonth;
    public final boolean isWeekend;
    public final boolean isSunday;
    public final boolean isSaturday;

    public DayCell(int year, int month, int day, String dateStr, boolean inCurrentMonth, boolean isWeekend, boolean isSunday, boolean isSaturday) {
      this.year = year;
      this.month = month;
      this.day = day;
      this.dateStr = dateStr;
      this.inCurrentMonth = inCurrentMonth;
      this.isWeekend = isWeekend;
      this.isSunday = isSunday;
      this.isSaturday = isSaturday;
    }
  }

  public static final class MonthGrid {
    public final int year;
    public final int month;
    public final int rows; // 5 or 6
    public final List<DayCell> cells;

    public MonthGrid(int year, int month, int rows, List<DayCell> cells) {
      this.year = year;
      this.month = month;
      this.rows = rows;
      this.cells = cells;
    }
  }

  public static String formatDate(LocalDate d) {
    return String.format(Locale.US, "%04d-%02d-%02d", d.getYear(), d.getMonthValue(), d.getDayOfMonth());
  }

  public static LocalDate parseDateOrNull(String dateStr) {
    if (dateStr == null || dateStr.length() != 10) return null;
    try {
      return LocalDate.parse(dateStr);
    } catch (Exception e) {
      return null;
    }
  }

  public static MonthGrid buildMonthGrid(int year, int month1Based, boolean mondayStart) {
    LocalDate firstOfMonth = LocalDate.of(year, month1Based, 1);
    int dowValue = firstOfMonth.getDayOfWeek().getValue(); // Mon=1 .. Sun=7
    int leadingDays = mondayStart ? (dowValue - 1) : (dowValue % 7);
    int daysInMonth = firstOfMonth.lengthOfMonth();
    int totalUsed = leadingDays + daysInMonth;
    int rows = (totalUsed > 35) ? 6 : 5;
    int cellCount = rows * 7;

    LocalDate start = firstOfMonth.minusDays(leadingDays);
    List<DayCell> cells = new ArrayList<>(cellCount);
    for (int i = 0; i < cellCount; i++) {
      LocalDate cur = start.plusDays(i);
      DayOfWeek dw = cur.getDayOfWeek();
      boolean isSun = (dw == DayOfWeek.SUNDAY);
      boolean isSat = (dw == DayOfWeek.SATURDAY);
      boolean weekend = (isSun || isSat);
      boolean inMonth = (cur.getYear() == year && cur.getMonthValue() == month1Based);
      cells.add(new DayCell(
          cur.getYear(),
          cur.getMonthValue(),
          cur.getDayOfMonth(),
          formatDate(cur),
          inMonth,
          weekend,
          isSun,
          isSat));
    }
    return new MonthGrid(year, month1Based, rows, cells);
  }

  public static String[] getWeekdayHeaders(boolean mondayStart) {
    if (mondayStart) {
      return new String[] { "M", "T", "W", "T", "F", "S", "S" };
    }
    return new String[] { "S", "M", "T", "W", "T", "F", "S" };
  }

  public static boolean isWeekendColumn(int colIndex, boolean mondayStart) {
    return isSundayColumn(colIndex, mondayStart) || isSaturdayColumn(colIndex, mondayStart);
  }

  public static boolean isSundayColumn(int colIndex, boolean mondayStart) {
    return mondayStart ? (colIndex == 6) : (colIndex == 0);
  }

  public static boolean isSaturdayColumn(int colIndex, boolean mondayStart) {
    return mondayStart ? (colIndex == 5) : (colIndex == 6);
  }

  private static final Comparator<EventItem> EVENT_COMPARATOR = new Comparator<EventItem>() {
    @Override
    public int compare(EventItem a, EventItem b) {
      int cmpDate = a.startDate.compareTo(b.startDate);
      if (cmpDate != 0) return cmpDate;
      if (a.allDay != b.allDay) return a.allDay ? -1 : 1;
      int cmpTime = a.startTime.compareTo(b.startTime);
      if (cmpTime != 0) return cmpTime;
      return a.title.compareTo(b.title);
    }
  };

  public static List<EventItem> getEventsForDate(List<EventItem> all, String dateStr) {
    if (all == null || dateStr == null || dateStr.isEmpty()) {
      return Collections.emptyList();
    }
    List<EventItem> out = new ArrayList<>();
    for (EventItem ev : all) {
      if (ev == null) continue;
      if (dateStr.compareTo(ev.startDate) >= 0 && dateStr.compareTo(ev.endDate) <= 0) {
        out.add(ev);
      }
    }
    out.sort(EVENT_COMPARATOR);
    return out;
  }

  public static EventItem findNextUpcomingEvent(List<EventItem> all, String fromDateStr) {
    if (all == null || fromDateStr == null || fromDateStr.isEmpty()) {
      return null;
    }
    List<EventItem> upcoming = new ArrayList<>();
    for (EventItem ev : all) {
      if (ev == null) continue;
      if (ev.startDate.compareTo(fromDateStr) > 0) {
        upcoming.add(ev);
      }
    }
    if (upcoming.isEmpty()) return null;
    upcoming.sort(EVENT_COMPARATOR);
    return upcoming.get(0);
  }

  public static String formatBottomBarDatePrefix(EventItem ev, String selectedDateStr, boolean isUpcomingFallback) {
    if (ev == null) return "";
    if (!isUpcomingFallback) {
      return ev.allDay ? "종일" : (ev.startTime.isEmpty() ? "종일" : ev.startTime);
    }
    LocalDate start = parseDateOrNull(ev.startDate);
    String datePart = "";
    if (start != null) {
      datePart = start.getMonthValue() + "월 " + start.getDayOfMonth() + "일";
    } else {
      datePart = ev.startDate;
    }
    if (ev.allDay || ev.startTime.isEmpty()) {
      return datePart + " 종일";
    }
    return datePart + " " + ev.startTime;
  }

  public static List<String> getUniqueDotColors(List<EventItem> dayEvents, boolean dark, int maxDots) {
    if (dayEvents == null || dayEvents.isEmpty() || maxDots <= 0) {
      return Collections.emptyList();
    }
    Set<String> unique = new LinkedHashSet<>();
    for (EventItem ev : dayEvents) {
      if (ev == null) continue;
      unique.add(ev.getDisplayColorHex(dark).toUpperCase(Locale.US));
      if (unique.size() >= maxDots) break;
    }
    return new ArrayList<>(unique);
  }

  public static String formatHeaderWeekday(int year, int month1Based, int day) {
    LocalDate d = LocalDate.of(year, month1Based, day);
    return d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
  }

  public static String formatHeaderMonthYear(int year, int month1Based) {
    LocalDate d = LocalDate.of(year, month1Based, 1);
    String monthName = d.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    return monthName + " " + year;
  }

  public static String resolveAllDayEndDate(long startMs, long endMs, ZoneId zone) {
    long safeEnd = endMs >= startMs ? endMs : startMs;
    if (safeEnd > startMs) {
      ZonedDateTime zdtEnd = Instant.ofEpochMilli(safeEnd).atZone(zone);
      if (zdtEnd.toLocalTime().equals(LocalTime.MIDNIGHT)) {
        safeEnd -= 1000L;
      }
    }
    return formatDate(Instant.ofEpochMilli(safeEnd).atZone(zone).toLocalDate());
  }

  /** Last calendar day an event touches; an end at exactly 00:00 belongs to the day before. */
  public static String resolveTimedEndDate(ZonedDateTime start, ZonedDateTime end) {
    LocalDate last = end.toLocalDate();
    if (end.isAfter(start) && end.toLocalTime().equals(LocalTime.MIDNIGHT) && last.isAfter(start.toLocalDate())) {
      last = last.minusDays(1);
    }
    return formatDate(last);
  }

  public static boolean shouldAutoRolloverToToday(String savedOnDayStr, String selectedDateStr, LocalDate today) {
    if (today == null) return false;
    String todayStr = formatDate(today);
    if (savedOnDayStr == null || savedOnDayStr.isEmpty()) {
      return true;
    }
    return !savedOnDayStr.equals(todayStr);
  }

  public static long computeNextMidnightMillis(ZonedDateTime now) {
    ZonedDateTime next = now.toLocalDate().plusDays(1).atStartOfDay(now.getZone()).plusSeconds(5);
    return next.toInstant().toEpochMilli();
  }
}
