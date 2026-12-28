package dev.jaelog.calendar;

public class EventItem {
  public final String id;
  public final String calendarId;
  public final String title;
  public final boolean allDay;
  public final String startDate; // YYYY-MM-DD
  public final String endDate;   // YYYY-MM-DD
  public final String startTime; // HH:mm or ""
  public final String endTime;   // HH:mm or ""
  public final int labelId;
  public final String colorHex;

  public EventItem(
      String id,
      String calendarId,
      String title,
      boolean allDay,
      String startDate,
      String endDate,
      String startTime,
      String endTime,
      int labelId,
      String colorHex) {
    this.id = id == null ? "" : id;
    this.calendarId = calendarId == null ? "" : calendarId;
    this.title = title == null ? "" : title.trim();
    this.allDay = allDay;
    this.startDate = startDate == null ? "" : startDate;
    this.endDate = (endDate == null || endDate.isEmpty()) ? this.startDate : endDate;
    this.startTime = allDay || startTime == null ? "" : startTime;
    this.endTime = allDay || endTime == null ? "" : endTime;
    this.labelId = labelId;
    this.colorHex = (colorHex == null || colorHex.isEmpty()) ? labelColorHex(labelId) : colorHex;
  }

  public static String labelColorHex(int labelId) {
    switch (labelId) {
      case 1: return "#2ECC87"; // Emerald green
      case 2: return "#3DC2C8"; // Modern cyan
      case 3: return "#47B2F7"; // Deep sky blue
      case 4: return "#948078"; // Warm grey
      case 5: return "#212121"; // Charcoal
      case 6: return "#E73B3B"; // Crimson
      case 7: return "#F35F8C"; // French rose
      case 8: return "#FB7F77"; // Soft coral
      case 9: return "#FDC02D"; // Bright orange
      case 10: return "#B38BDC"; // Grape purple
      default: return "#47B2F7";
    }
  }

  public String getDisplayColorHex(boolean dark) {
    if (dark && "#212121".equalsIgnoreCase(colorHex)) {
      return "#94A3B8";
    }
    return colorHex;
  }
}
