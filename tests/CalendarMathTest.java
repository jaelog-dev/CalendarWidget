import dev.jaelog.calendar.CalendarMath;
import dev.jaelog.calendar.EventItem;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;

public class CalendarMathTest {

  private static int passed = 0;

  private static void assertEq(Object expected, Object actual, String name) {
    if (expected == null ? actual != null : !expected.equals(actual)) {
      throw new AssertionError("FAIL [" + name + "]: expected=<" + expected + "> actual=<" + actual + ">");
    }
    passed++;
  }

  private static void assertTrue(boolean cond, String name) {
    if (!cond) {
      throw new AssertionError("FAIL [" + name + "]");
    }
    passed++;
  }

  public static void main(String[] args) {
    // 1. 2026-12 Sunday start: 5 rows (35 cells), 2026-11-29 .. 2027-01-02
    CalendarMath.MonthGrid decSun = CalendarMath.buildMonthGrid(2026, 12, false);
    assertEq(5, decSun.rows, "dec2026 sun rows");
    assertEq(35, decSun.cells.size(), "dec2026 sun cells size");
    assertEq("2026-11-29", decSun.cells.get(0).dateStr, "dec2026 sun first cell");
    assertTrue(!decSun.cells.get(0).inCurrentMonth, "dec2026 sun first cell outMonth");
    assertEq("2027-01-02", decSun.cells.get(34).dateStr, "dec2026 sun last cell");
    assertTrue(!decSun.cells.get(34).inCurrentMonth, "dec2026 sun last cell outMonth");
    assertTrue(CalendarMath.isWeekendColumn(0, false), "sun col 0 weekend");
    assertTrue(CalendarMath.isSundayColumn(0, false), "sun col 0 sunday");
    assertTrue(!CalendarMath.isSaturdayColumn(0, false), "sun col 0 not saturday");
    assertTrue(CalendarMath.isWeekendColumn(6, false), "sun col 6 weekend");
    assertTrue(CalendarMath.isSaturdayColumn(6, false), "sun col 6 saturday");
    assertTrue(!CalendarMath.isSundayColumn(6, false), "sun col 6 not sunday");
    assertTrue(!CalendarMath.isWeekendColumn(1, false), "sun col 1 weekday");
    assertTrue(decSun.cells.get(0).isSunday, "2026-11-29 isSunday");
    assertTrue(!decSun.cells.get(0).isSaturday, "2026-11-29 not isSaturday");
    assertTrue(decSun.cells.get(34).isSaturday, "2027-01-02 isSaturday");
    assertTrue(!decSun.cells.get(34).isSunday, "2027-01-02 not isSunday");

    // 2. 2026-12 Monday start: 5 rows (35 cells), 2026-11-30 .. 2027-01-03
    CalendarMath.MonthGrid decMon = CalendarMath.buildMonthGrid(2026, 12, true);
    assertEq(5, decMon.rows, "dec2026 mon rows");
    assertEq(35, decMon.cells.size(), "dec2026 mon cells size");
    assertEq("2026-11-30", decMon.cells.get(0).dateStr, "dec2026 mon first cell");
    assertEq("2027-01-03", decMon.cells.get(34).dateStr, "dec2026 mon last cell");
    assertTrue(CalendarMath.isWeekendColumn(5, true), "mon col 5 weekend");
    assertTrue(CalendarMath.isSaturdayColumn(5, true), "mon col 5 saturday");
    assertTrue(CalendarMath.isWeekendColumn(6, true), "mon col 6 weekend");
    assertTrue(CalendarMath.isSundayColumn(6, true), "mon col 6 sunday");
    assertTrue(!CalendarMath.isWeekendColumn(0, true), "mon col 0 weekday");

    // 3. 6-row month: 2026-08 Sunday start (Aug 1 is Saturday -> leading 6 + 31 = 37 > 35 -> 6 rows)
    CalendarMath.MonthGrid augSun = CalendarMath.buildMonthGrid(2026, 8, false);
    assertEq(6, augSun.rows, "aug2026 sun rows");
    assertEq(42, augSun.cells.size(), "aug2026 sun cells size");
    assertEq("2026-07-26", augSun.cells.get(0).dateStr, "aug2026 sun first cell");
    assertEq("2026-09-05", augSun.cells.get(41).dateStr, "aug2026 sun last cell");

    // 4. All-day & multi-day filtering + sorting
    EventItem e1 = new EventItem("1", "c1", "저녁 식사", false, "2026-12-25", "2026-12-25", "18:00", "20:00", 6, "");
    EventItem e2 = new EventItem("2", "c1", "크리스마스", true, "2026-12-25", "2026-12-25", "", "", 6, "");
    EventItem e3 = new EventItem("3", "c1", "여행", true, "2026-12-24", "2026-12-26", "", "", 3, "");
    EventItem e4 = new EventItem("4", "c1", "섣달 그믐날", true, "2026-12-31", "2026-12-31", "", "", 6, "");
    EventItem e5 = new EventItem("5", "c1", "야간 점검", false, "2026-12-25", "2026-12-25", "22:00", "23:00", 5, "");
    List<EventItem> all = Arrays.asList(e1, e2, e3, e4, e5);

    List<EventItem> on25 = CalendarMath.getEventsForDate(all, "2026-12-25");
    assertEq(4, on25.size(), "dec25 count");
    assertEq("3", on25.get(0).id, "multi-day all-day first by startDate");
    assertEq("2", on25.get(1).id, "same-day all-day second");
    assertEq("1", on25.get(2).id, "18:00 event third");
    assertEq("5", on25.get(3).id, "22:00 event fourth");

    // 5. Upcoming fallback & bottom bar prefix formatting
    List<EventItem> on27 = CalendarMath.getEventsForDate(all, "2026-12-27");
    assertEq(0, on27.size(), "dec27 empty");
    EventItem next = CalendarMath.findNextUpcomingEvent(all, "2026-12-27");
    assertTrue(next != null, "next upcoming exists");
    assertEq("섣달 그믐날", next.title, "next upcoming title");
    assertEq("12월 31일 종일", CalendarMath.formatBottomBarDatePrefix(next, "2026-12-27", true), "upcoming fallback prefix");
    assertEq("종일", CalendarMath.formatBottomBarDatePrefix(e2, "2026-12-25", false), "same-day all-day prefix");
    assertEq("18:00", CalendarMath.formatBottomBarDatePrefix(e1, "2026-12-25", false), "same-day timed prefix");

    // 6. TimeTree label colors & dark mode Charcoal adjustment
    assertEq("#212121", e5.getDisplayColorHex(false), "charcoal light");
    assertEq("#94A3B8", e5.getDisplayColorHex(true), "charcoal dark adjusted");
    List<String> dotsDark = CalendarMath.getUniqueDotColors(on25, true, 3);
    assertEq(3, dotsDark.size(), "max 3 unique dots");
    assertEq("#47B2F7", dotsDark.get(0), "dot 0 blue");
    assertEq("#E73B3B", dotsDark.get(1), "dot 1 crimson deduped");
    assertEq("#94A3B8", dotsDark.get(2), "dot 2 charcoal adjusted");

    // 7. Header formatting
    assertEq("Sunday", CalendarMath.formatHeaderWeekday(2026, 12, 27), "weekday Sunday");
    assertEq("December 2026", CalendarMath.formatHeaderMonthYear(2026, 12), "monthYear December 2026");

    // 8. All-day end_at midnight exclusive correction
    ZoneId tokyo = ZoneId.of("Asia/Tokyo");
    long sMs = ZonedDateTime.of(2026, 12, 31, 0, 0, 0, 0, tokyo).toInstant().toEpochMilli();
    long eMsMidnightNext = ZonedDateTime.of(2027, 1, 1, 0, 0, 0, 0, tokyo).toInstant().toEpochMilli();
    assertEq("2026-12-31", CalendarMath.resolveAllDayEndDate(sMs, eMsMidnightNext, tokyo), "all-day midnight exclusive fixed");
    long eMsSameDayEnd = ZonedDateTime.of(2026, 12, 31, 23, 59, 59, 0, tokyo).toInstant().toEpochMilli();
    assertEq("2026-12-31", CalendarMath.resolveAllDayEndDate(sMs, eMsSameDayEnd, tokyo), "all-day same-day 23:59 preserved");

    // 9. Auto-rollover to today when day changes
    java.time.LocalDate today28 = java.time.LocalDate.of(2026, 12, 28);
    assertTrue(CalendarMath.shouldAutoRolloverToToday("2026-12-27", "2026-12-27", today28), "rollover yesterday today");
    assertTrue(CalendarMath.shouldAutoRolloverToToday("2026-12-27", "2026-12-30", today28), "rollover yesterday future");
    assertTrue(!CalendarMath.shouldAutoRolloverToToday("2026-12-28", "2026-12-30", today28), "keep selection made today");
    assertTrue(CalendarMath.shouldAutoRolloverToToday(null, "2026-12-27", today28), "rollover legacy missing savedOnDay");

    // 10. Next midnight alarm calculation (00:00:05 next day)
    ZonedDateTime morning = ZonedDateTime.of(2026, 12, 28, 6, 52, 0, 0, tokyo);
    long expectedMidnight = ZonedDateTime.of(2026, 12, 29, 0, 0, 5, 0, tokyo).toInstant().toEpochMilli();
    assertEq(expectedMidnight, CalendarMath.computeNextMidnightMillis(morning), "next midnight from morning");
    ZonedDateTime beforeMidnight = ZonedDateTime.of(2026, 12, 28, 23, 59, 58, 0, tokyo);
    assertEq(expectedMidnight, CalendarMath.computeNextMidnightMillis(beforeMidnight), "next midnight from 23:59:58");

    System.out.println("PASS: " + passed + " assertions succeeded");
  }
}
