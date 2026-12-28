package dev.jaelog.calendar;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import java.time.LocalDate;
import java.util.List;

public final class WidgetRenderer {

  private static final int MAX_PIXELS = 420_000;
  private static final int DEFAULT_WIDTH = 620;
  private static final int DEFAULT_HEIGHT = 640;

  private static final class Palette {
    final int cardTop;
    final int cardBottom;
    final int cardBorder;
    final int wellTop;
    final int wellBottom;
    final int wellInnerShadow;
    final int wellInnerHighlight;
    final int wellBorder;
    final int pillTop;
    final int pillBottom;
    final int pillShadow;
    final int pillHighlight;
    final int pillBorder;
    final int primaryText;
    final int secondaryText;
    final int eventPrefixText;
    final int outMonthText;
    final int coralAccent;
    final int saturdayAccent;
    final int topDots;
    final int emptyText;

    Palette(boolean dark) {
      if (dark) {
        cardTop = Color.parseColor("#2A303C");
        cardBottom = Color.parseColor("#212631");
        cardBorder = Color.argb(38, 255, 255, 255);
        wellTop = Color.parseColor("#181C24");
        wellBottom = Color.parseColor("#1F242F");
        wellInnerShadow = Color.argb(150, 0, 0, 0);
        wellInnerHighlight = Color.argb(26, 255, 255, 255);
        wellBorder = Color.argb(18, 255, 255, 255);
        pillTop = Color.parseColor("#343C4C");
        pillBottom = Color.parseColor("#2B3240");
        pillShadow = Color.argb(145, 0, 0, 0);
        pillHighlight = Color.argb(36, 255, 255, 255);
        pillBorder = Color.argb(32, 255, 255, 255);
        primaryText = Color.parseColor("#F3F5F8");
        secondaryText = Color.parseColor("#8C95A6");
        eventPrefixText = Color.parseColor("#9AA4B5");
        outMonthText = Color.parseColor("#5C6575");
        coralAccent = Color.parseColor("#EA6A47");
        saturdayAccent = Color.parseColor("#60A5FA");
        topDots = Color.parseColor("#6B7485");
        emptyText = Color.parseColor("#7D8798");
      } else {
        cardTop = Color.parseColor("#F6F7FA");
        cardBottom = Color.parseColor("#EEF1F5");
        cardBorder = Color.argb(190, 255, 255, 255);
        wellTop = Color.parseColor("#E6EBF1");
        wellBottom = Color.parseColor("#F1F4F8");
        wellInnerShadow = Color.argb(46, 118, 134, 160);
        wellInnerHighlight = Color.argb(220, 255, 255, 255);
        wellBorder = Color.argb(90, 210, 218, 230);
        pillTop = Color.parseColor("#FFFFFF");
        pillBottom = Color.parseColor("#F4F6FA");
        pillShadow = Color.argb(56, 116, 132, 158);
        pillHighlight = Color.argb(245, 255, 255, 255);
        pillBorder = Color.argb(180, 255, 255, 255);
        primaryText = Color.parseColor("#1E232B");
        secondaryText = Color.parseColor("#6E7787");
        eventPrefixText = Color.parseColor("#5A6475");
        outMonthText = Color.parseColor("#A3ACB9");
        coralAccent = Color.parseColor("#E05A3A");
        saturdayAccent = Color.parseColor("#3B82F6");
        topDots = Color.parseColor("#A6AFBC");
        emptyText = Color.parseColor("#8A93A2");
      }
    }
  }

  private WidgetRenderer() {}

  public static int[] computeSafeDimensions(int widthDp, int heightDp) {
    float aspect = 1.0f;
    if (widthDp > 0 && heightDp > 0) {
      aspect = (float) widthDp / (float) heightDp;
      if (aspect < 0.72f) aspect = 0.72f;
      if (aspect > 1.45f) aspect = 1.45f;
    } else {
      return new int[] { DEFAULT_WIDTH, DEFAULT_HEIGHT };
    }
    int w = (int) Math.round(Math.sqrt(MAX_PIXELS * aspect));
    int h = (int) Math.round(w / aspect);
    while (w * h > MAX_PIXELS) {
      w -= 4;
      h = (int) Math.round(w / aspect);
    }
    w = Math.max(320, w);
    h = Math.max(320, h);
    return new int[] { w, h };
  }

  public static Bitmap render(
      int widthPx,
      int heightPx,
      int year,
      int month1Based,
      String selectedDateStr,
      List<EventItem> allEvents,
      int selectedEventIndex,
      boolean mondayStart,
      boolean dark,
      boolean showEventDots,
      boolean drawEventBarText) {

    int w = Math.max(320, widthPx);
    int h = Math.max(320, heightPx);
    Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(bmp);
    Palette p = new Palette(dark);
    float u = Math.min(w, h) / 620f; // normalized scale factor

    // Resolve selected date fallback
    LocalDate selDate = CalendarMath.parseDateOrNull(selectedDateStr);
    if (selDate == null) {
      selDate = LocalDate.of(year, month1Based, 1);
      selectedDateStr = CalendarMath.formatDate(selDate);
    }

    // 1. Outer rounded card background
    RectF cardRect = new RectF(0, 0, w, h);
    float cardRadius = 50f * u;
    Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    cardPaint.setShader(new LinearGradient(0, 0, 0, h, p.cardTop, p.cardBottom, Shader.TileMode.CLAMP));
    canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardPaint);

    // Subtle outer rim
    Paint cardBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    cardBorder.setStyle(Paint.Style.STROKE);
    cardBorder.setStrokeWidth(Math.max(1.2f, 2.0f * u));
    cardBorder.setColor(p.cardBorder);
    float inset = cardBorder.getStrokeWidth() / 2f;
    canvas.drawRoundRect(new RectF(inset, inset, w - inset, h - inset), cardRadius - inset, cardRadius - inset, cardBorder);

    // Ratios matching widget_calendar.xml exactly:
    // Horizontal: padL=5%, content=90%, padR=5%
    float padL = w * 0.05f;
    float contentW = w * 0.90f;
    float contentR = padL + contentW;

    // Vertical: topPad=2.5%, header=18.5%, well=60%, gap=3.5%, bar=11.5%, bottomPad=4%
    float headerTop = h * 0.025f;
    float headerH = h * 0.185f;
    float wellTop = h * 0.210f;
    float wellH = h * 0.600f;
    float barTop = h * 0.845f;
    float barH = h * 0.115f;

    // 2. Top center subtle menu indicator (• • •)
    Paint dotMenuPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    dotMenuPaint.setColor(p.topDots);
    float dotMenuY = headerTop + 6f * u;
    float dotMenuR = 2.6f * u;
    float dotMenuGap = 8.5f * u;
    float cx = w * 0.5f;
    canvas.drawCircle(cx - dotMenuGap, dotMenuY, dotMenuR, dotMenuPaint);
    canvas.drawCircle(cx, dotMenuY, dotMenuR, dotMenuPaint);
    canvas.drawCircle(cx + dotMenuGap, dotMenuY, dotMenuR, dotMenuPaint);

    // 3. Header: Large day numeral (left) & Weekday + Month Year (right)
    float headerCenterY = headerTop + headerH * 0.54f;

    Paint bigNumPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    bigNumPaint.setColor(p.primaryText);
    bigNumPaint.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
    bigNumPaint.setTextSize(84f * u);
    bigNumPaint.setLetterSpacing(-0.03f);
    String dayText = String.valueOf(selDate.getDayOfMonth());
    Paint.FontMetrics bfm = bigNumPaint.getFontMetrics();
    float bigNumY = headerCenterY - (bfm.ascent + bfm.descent) * 0.5f + 2f * u;
    canvas.drawText(dayText, padL + 2f * u, bigNumY, bigNumPaint);

    Paint weekdayPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    weekdayPaint.setColor(p.primaryText);
    weekdayPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    weekdayPaint.setTextSize(28f * u);
    weekdayPaint.setTextAlign(Paint.Align.RIGHT);
    String weekdayStr = CalendarMath.formatHeaderWeekday(selDate.getYear(), selDate.getMonthValue(), selDate.getDayOfMonth());
    canvas.drawText(weekdayStr, contentR - 2f * u, headerCenterY - 4f * u, weekdayPaint);

    Paint monthYearPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    monthYearPaint.setColor(p.secondaryText);
    monthYearPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
    monthYearPaint.setTextSize(20.5f * u);
    monthYearPaint.setTextAlign(Paint.Align.RIGHT);
    String monthYearStr = CalendarMath.formatHeaderMonthYear(year, month1Based);
    canvas.drawText(monthYearStr, contentR - 2f * u, headerCenterY + 25f * u, monthYearPaint);

    // 3b. Small '오늘' pill button at header center-bottom
    boolean isTodaySelected = selDate.equals(LocalDate.now());
    float todayW = 76f * u;
    float todayH = 34f * u;
    float todayCY = headerTop + headerH * 0.62f;
    RectF todayRect = new RectF(cx - todayW * 0.5f, todayCY - todayH * 0.5f, cx + todayW * 0.5f, todayCY + todayH * 0.5f);
    drawRaisedNeumorphicPill(canvas, todayRect, todayH * 0.5f, p.pillTop, p.pillBottom, p.pillShadow, p.pillHighlight, p.pillBorder, u * 0.7f);
    Paint todayTxtPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    todayTxtPaint.setColor(isTodaySelected ? p.secondaryText : p.coralAccent);
    todayTxtPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    todayTxtPaint.setTextSize(15.5f * u);
    todayTxtPaint.setTextAlign(Paint.Align.CENTER);
    Paint.FontMetrics tfm = todayTxtPaint.getFontMetrics();
    float todayBase = todayRect.centerY() - (tfm.ascent + tfm.descent) * 0.5f;
    canvas.drawText("오늘", cx, todayBase, todayTxtPaint);

    // 4. Recessed neumorphic calendar well
    RectF wellRect = new RectF(padL, wellTop, contentR, wellTop + wellH);
    float wellRadius = 22f * u;
    drawInsetNeumorphicRect(canvas, wellRect, wellRadius, p.wellTop, p.wellBottom, p.wellInnerShadow, p.wellInnerHighlight, p.wellBorder, u, 1.0f);

    // Grid coordinates matching widget_calendar.xml exactly:
    // wellPadH = 2.5% of contentW, gridW = 95% of contentW
    float gridL = padL + contentW * 0.025f;
    float gridW = contentW * 0.950f;
    float dowTop = wellTop + wellH * 0.02f;
    float dowH = wellH * 0.11f;
    float rowsTop = wellTop + wellH * 0.13f;
    float rowsH = wellH * 0.83f;

    CalendarMath.MonthGrid grid = CalendarMath.buildMonthGrid(year, month1Based, mondayStart);
    float cellW = gridW / 7f;
    float cellH = rowsH / grid.rows;

    // 4a. Day-of-week labels
    String[] headers = CalendarMath.getWeekdayHeaders(mondayStart);
    Paint dowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    dowPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    dowPaint.setTextSize(17.5f * u);
    dowPaint.setTextAlign(Paint.Align.CENTER);
    Paint.FontMetrics dfm = dowPaint.getFontMetrics();
    float dowBaseline = dowTop + dowH * 0.56f - (dfm.ascent + dfm.descent) * 0.5f;

    for (int col = 0; col < 7; col++) {
      if (CalendarMath.isSundayColumn(col, mondayStart)) {
        dowPaint.setColor(p.coralAccent);
      } else if (CalendarMath.isSaturdayColumn(col, mondayStart)) {
        dowPaint.setColor(p.saturdayAccent);
      } else {
        dowPaint.setColor(p.primaryText);
      }
      float x = gridL + (col + 0.5f) * cellW;
      canvas.drawText(headers[col], x, dowBaseline, dowPaint);
    }

    // 4b. Day cells (raised pill for selected date + colored dots)
    Paint dayPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    dayPaint.setTextSize(22f * u);
    dayPaint.setTextAlign(Paint.Align.CENTER);
    Typeface tfNormal = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    Typeface tfBold = Typeface.create("sans-serif", Typeface.BOLD);
    Paint eventDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    for (int idx = 0; idx < grid.cells.size(); idx++) {
      CalendarMath.DayCell cell = grid.cells.get(idx);
      int row = idx / 7;
      int col = idx % 7;
      float left = gridL + col * cellW;
      float top = rowsTop + row * cellH;
      float centerX = left + cellW * 0.5f;
      boolean isSelected = cell.dateStr.equals(selectedDateStr);

      if (isSelected) {
        float pillInsetX = cellW * 0.08f;
        float pillInsetY = cellH * 0.08f;
        RectF pillRect = new RectF(left + pillInsetX, top + pillInsetY, left + cellW - pillInsetX, top + cellH - pillInsetY);
        float pillRadius = Math.min(pillRect.width(), pillRect.height()) * 0.34f;
        drawRaisedNeumorphicPill(canvas, pillRect, pillRadius, p.pillTop, p.pillBottom, p.pillShadow, p.pillHighlight, p.pillBorder, u);
      }

      dayPaint.setTypeface(isSelected ? tfBold : tfNormal);
      if (isSelected || cell.inCurrentMonth) {
        if (cell.isSunday) {
          dayPaint.setColor(p.coralAccent);
        } else if (cell.isSaturday) {
          dayPaint.setColor(p.saturdayAccent);
        } else {
          dayPaint.setColor(p.primaryText);
        }
      } else {
        if (cell.isSunday) {
          dayPaint.setColor(Color.argb(115, Color.red(p.coralAccent), Color.green(p.coralAccent), Color.blue(p.coralAccent)));
        } else if (cell.isSaturday) {
          dayPaint.setColor(Color.argb(115, Color.red(p.saturdayAccent), Color.green(p.saturdayAccent), Color.blue(p.saturdayAccent)));
        } else {
          dayPaint.setColor(p.outMonthText);
        }
      }

      Paint.FontMetrics cfm = dayPaint.getFontMetrics();
      float numYRatio = showEventDots ? 0.44f : 0.50f;
      float numBaseline = top + cellH * numYRatio - (cfm.ascent + cfm.descent) * 0.5f;
      canvas.drawText(String.valueOf(cell.day), centerX, numBaseline, dayPaint);

      // Event indicator dots
      if (showEventDots) {
        List<EventItem> dayEvents = CalendarMath.getEventsForDate(allEvents, cell.dateStr);
        List<String> dotColors = CalendarMath.getUniqueDotColors(dayEvents, dark, 3);
        if (!dotColors.isEmpty()) {
          float dotR = Math.max(2.6f, 4.3f * u);
          float dotStep = dotR * 2.7f;
          float startDotX = centerX - (dotColors.size() - 1) * dotStep * 0.5f;
          float dotY = top + cellH * 0.77f;
          for (int d = 0; d < dotColors.size(); d++) {
            int colInt;
            try {
              colInt = Color.parseColor(dotColors.get(d));
            } catch (Exception e) {
              colInt = p.coralAccent;
            }
            if (!cell.inCurrentMonth && !isSelected) {
              colInt = Color.argb(120, Color.red(colInt), Color.green(colInt), Color.blue(colInt));
            }
            eventDotPaint.setColor(colInt);
            canvas.drawCircle(startDotX + d * dotStep, dotY, dotR, eventDotPaint);
          }
        }
      }
    }

    // 5. Bottom recessed event bar
    RectF barRect = new RectF(padL, barTop, contentR, barTop + barH);
    float barRadius = barH * 0.46f;
    drawInsetNeumorphicRect(canvas, barRect, barRadius, p.wellTop, p.wellBottom, p.wellInnerShadow, p.wellInnerHighlight, p.wellBorder, u, 1.0f);

    if (!drawEventBarText) {
      return bmp;
    }

    List<EventItem> selEvents = CalendarMath.getEventsForDate(allEvents, selectedDateStr);
    EventItem displayEvent = null;
    boolean isUpcomingFallback = false;
    String counterText = "";

    if (!selEvents.isEmpty()) {
      int safeIdx = Math.floorMod(selectedEventIndex, selEvents.size());
      displayEvent = selEvents.get(safeIdx);
      if (selEvents.size() > 1) {
        counterText = (safeIdx + 1) + "/" + selEvents.size() + " ▾";
      }
    } else {
      displayEvent = CalendarMath.findNextUpcomingEvent(allEvents, selectedDateStr);
      isUpcomingFallback = (displayEvent != null);
    }

    float textPadX = 24f * u;
    float barCenterY = barRect.centerY();

    if (displayEvent != null) {
      String prefix = CalendarMath.formatBottomBarDatePrefix(displayEvent, selectedDateStr, isUpcomingFallback);
      Paint prefixPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
      prefixPaint.setColor(p.eventPrefixText);
      prefixPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
      prefixPaint.setTextSize(19.5f * u);
      Paint.FontMetrics pfm = prefixPaint.getFontMetrics();
      float baseline = barCenterY - (pfm.ascent + pfm.descent) * 0.5f;

      float curX = barRect.left + textPadX;
      canvas.drawText(prefix, curX, baseline, prefixPaint);
      curX += prefixPaint.measureText(prefix) + 12f * u;

      float rightLimit = barRect.right - textPadX;
      if (!counterText.isEmpty()) {
        Paint cntPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        cntPaint.setColor(p.secondaryText);
        cntPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        cntPaint.setTextSize(16f * u);
        cntPaint.setTextAlign(Paint.Align.RIGHT);
        Paint.FontMetrics cntFm = cntPaint.getFontMetrics();
        float cntBase = barCenterY - (cntFm.ascent + cntFm.descent) * 0.5f;
        canvas.drawText(counterText, rightLimit, cntBase, cntPaint);
        rightLimit -= cntPaint.measureText(counterText) + 10f * u;
      }

      TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
      titlePaint.setColor(p.primaryText);
      titlePaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
      titlePaint.setTextSize(19.5f * u);
      float availW = Math.max(20f, rightLimit - curX);
      CharSequence ellipsized = TextUtils.ellipsize(displayEvent.title, titlePaint, availW, TextUtils.TruncateAt.END);
      canvas.drawText(ellipsized, 0, ellipsized.length(), curX, baseline, titlePaint);
    } else {
      Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
      emptyPaint.setColor(p.emptyText);
      emptyPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
      emptyPaint.setTextSize(19f * u);
      Paint.FontMetrics efm = emptyPaint.getFontMetrics();
      float baseline = barCenterY - (efm.ascent + efm.descent) * 0.5f;
      canvas.drawText("예정된 일정 없음", barRect.left + textPadX, baseline, emptyPaint);
    }

    return bmp;
  }

  public static Bitmap renderMini(
      int widthPx,
      int heightPx,
      int year,
      int month1Based,
      String selectedDateStr,
      List<EventItem> allEvents,
      boolean mondayStart,
      boolean dark,
      boolean showEventDots) {

    int w = Math.max(320, widthPx);
    int h = Math.max(320, heightPx);
    Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(bmp);
    Palette p = new Palette(dark);
    float u = Math.min(w, h) / 620f;

    LocalDate selDate = CalendarMath.parseDateOrNull(selectedDateStr);
    if (selDate == null) {
      selDate = LocalDate.of(year, month1Based, 1);
      selectedDateStr = CalendarMath.formatDate(selDate);
    }

    // 1. Outer rounded card background
    RectF cardRect = new RectF(0, 0, w, h);
    float cardRadius = 64f * u;
    Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    cardPaint.setShader(new LinearGradient(0, 0, 0, h, p.cardTop, p.cardBottom, Shader.TileMode.CLAMP));
    canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardPaint);

    Paint cardBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    cardBorder.setStyle(Paint.Style.STROKE);
    cardBorder.setStrokeWidth(Math.max(1.2f, 2.0f * u));
    cardBorder.setColor(p.cardBorder);
    float inset = cardBorder.getStrokeWidth() / 2f;
    canvas.drawRoundRect(new RectF(inset, inset, w - inset, h - inset), cardRadius - inset, cardRadius - inset, cardBorder);

    // Generous outer padding matching bottom corner radius concentrically (inner = outer - pad)
    float padL = w * 0.068f;
    float contentW = w * 0.864f;
    float contentR = padL + contentW;

    // Vertical: topPad=4.5%, header=16.5%, well=71.7%, bottomPad=6.8%
    float headerTop = h * 0.045f;
    float headerH = h * 0.165f;
    float wellTop = h * 0.215f;
    float wellH = h * 0.717f;

    // 2. Top center subtle indicator (• • •)
    Paint dotMenuPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    dotMenuPaint.setColor(p.topDots);
    float dotMenuY = headerTop + 4f * u;
    float dotMenuR = 2.4f * u;
    float dotMenuGap = 8f * u;
    float cx = w * 0.5f;
    canvas.drawCircle(cx - dotMenuGap, dotMenuY, dotMenuR, dotMenuPaint);
    canvas.drawCircle(cx, dotMenuY, dotMenuR, dotMenuPaint);
    canvas.drawCircle(cx + dotMenuGap, dotMenuY, dotMenuR, dotMenuPaint);

    // 3. Compact header: Day numeral (left) & Weekday + Month Year (right)
    float headerCenterY = headerTop + headerH * 0.56f;

    Paint bigNumPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    bigNumPaint.setColor(p.primaryText);
    bigNumPaint.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
    bigNumPaint.setTextSize(56f * u);
    bigNumPaint.setLetterSpacing(-0.03f);
    String dayText = String.valueOf(selDate.getDayOfMonth());
    Paint.FontMetrics bfm = bigNumPaint.getFontMetrics();
    float bigNumY = headerCenterY - (bfm.ascent + bfm.descent) * 0.5f + 2f * u;
    canvas.drawText(dayText, padL + 4f * u, bigNumY, bigNumPaint);

    Paint weekdayPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    weekdayPaint.setColor(p.primaryText);
    weekdayPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    weekdayPaint.setTextSize(22f * u);
    weekdayPaint.setTextAlign(Paint.Align.RIGHT);
    String weekdayStr = CalendarMath.formatHeaderWeekday(selDate.getYear(), selDate.getMonthValue(), selDate.getDayOfMonth());
    canvas.drawText(weekdayStr, contentR - 4f * u, headerCenterY - 2f * u, weekdayPaint);

    Paint monthYearPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    monthYearPaint.setColor(p.secondaryText);
    monthYearPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
    monthYearPaint.setTextSize(18.5f * u);
    monthYearPaint.setTextAlign(Paint.Align.RIGHT);
    String monthYearStr = CalendarMath.formatHeaderMonthYear(year, month1Based);
    canvas.drawText(monthYearStr, contentR - 4f * u, headerCenterY + 21f * u, monthYearPaint);

    // 4. Recessed neumorphic calendar well with exact concentric border radius & softer depth
    RectF wellRect = new RectF(padL, wellTop, contentR, wellTop + wellH);
    float wellRadius = Math.max(16f * u, cardRadius - padL);
    drawInsetNeumorphicRect(canvas, wellRect, wellRadius, p.wellTop, p.wellBottom, p.wellInnerShadow, p.wellInnerHighlight, p.wellBorder, u, 0.58f);

    // Pull inner calendar grid slightly inward so bottom corners breathe cleanly
    float gridL = padL + contentW * 0.04f;
    float gridW = contentW * 0.92f;
    float dowTop = wellTop + wellH * 0.03f;
    float dowH = wellH * 0.12f;
    float rowsTop = wellTop + wellH * 0.15f;
    float rowsH = wellH * 0.79f;

    CalendarMath.MonthGrid grid = CalendarMath.buildMonthGrid(year, month1Based, mondayStart);
    float cellW = gridW / 7f;
    float cellH = rowsH / grid.rows;

    // 4a. Day-of-week labels
    String[] headers = CalendarMath.getWeekdayHeaders(mondayStart);
    Paint dowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    dowPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    dowPaint.setTextSize(17.5f * u);
    dowPaint.setTextAlign(Paint.Align.CENTER);
    Paint.FontMetrics dfm = dowPaint.getFontMetrics();
    float dowBaseline = dowTop + dowH * 0.56f - (dfm.ascent + dfm.descent) * 0.5f;

    for (int col = 0; col < 7; col++) {
      if (CalendarMath.isSundayColumn(col, mondayStart)) {
        dowPaint.setColor(p.coralAccent);
      } else if (CalendarMath.isSaturdayColumn(col, mondayStart)) {
        dowPaint.setColor(p.saturdayAccent);
      } else {
        dowPaint.setColor(p.primaryText);
      }
      float x = gridL + (col + 0.5f) * cellW;
      canvas.drawText(headers[col], x, dowBaseline, dowPaint);
    }

    // 4b. Day cells (compact & airy inside concentric well)
    Paint dayPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    dayPaint.setTextSize(23f * u);
    dayPaint.setTextAlign(Paint.Align.CENTER);
    Typeface tfNormal = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    Typeface tfBold = Typeface.create("sans-serif", Typeface.BOLD);
    Paint eventDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    for (int idx = 0; idx < grid.cells.size(); idx++) {
      CalendarMath.DayCell cell = grid.cells.get(idx);
      int row = idx / 7;
      int col = idx % 7;
      float left = gridL + col * cellW;
      float top = rowsTop + row * cellH;
      float centerX = left + cellW * 0.5f;
      boolean isSelected = cell.dateStr.equals(selectedDateStr);

      if (isSelected) {
        float pillInsetX = cellW * 0.09f;
        float pillInsetY = cellH * 0.09f;
        RectF pillRect = new RectF(left + pillInsetX, top + pillInsetY, left + cellW - pillInsetX, top + cellH - pillInsetY);
        float pillRadius = Math.min(pillRect.width(), pillRect.height()) * 0.34f;
        drawRaisedNeumorphicPill(canvas, pillRect, pillRadius, p.pillTop, p.pillBottom, p.pillShadow, p.pillHighlight, p.pillBorder, u);
      }

      dayPaint.setTypeface(isSelected ? tfBold : tfNormal);
      if (isSelected || cell.inCurrentMonth) {
        if (cell.isSunday) {
          dayPaint.setColor(p.coralAccent);
        } else if (cell.isSaturday) {
          dayPaint.setColor(p.saturdayAccent);
        } else {
          dayPaint.setColor(p.primaryText);
        }
      } else {
        if (cell.isSunday) {
          dayPaint.setColor(Color.argb(115, Color.red(p.coralAccent), Color.green(p.coralAccent), Color.blue(p.coralAccent)));
        } else if (cell.isSaturday) {
          dayPaint.setColor(Color.argb(115, Color.red(p.saturdayAccent), Color.green(p.saturdayAccent), Color.blue(p.saturdayAccent)));
        } else {
          dayPaint.setColor(p.outMonthText);
        }
      }

      Paint.FontMetrics cfm = dayPaint.getFontMetrics();
      float numYRatio = showEventDots ? 0.45f : 0.50f;
      float numBaseline = top + cellH * numYRatio - (cfm.ascent + cfm.descent) * 0.5f;
      canvas.drawText(String.valueOf(cell.day), centerX, numBaseline, dayPaint);

      if (showEventDots) {
        List<EventItem> dayEvents = CalendarMath.getEventsForDate(allEvents, cell.dateStr);
        List<String> dotColors = CalendarMath.getUniqueDotColors(dayEvents, dark, 3);
        if (!dotColors.isEmpty()) {
          float dotR = Math.max(2.6f, 4.2f * u);
          float dotStep = dotR * 2.75f;
          float startDotX = centerX - (dotColors.size() - 1) * dotStep * 0.5f;
          float dotY = top + cellH * 0.78f;
          for (int d = 0; d < dotColors.size(); d++) {
            int colInt;
            try {
              colInt = Color.parseColor(dotColors.get(d));
            } catch (Exception e) {
              colInt = p.coralAccent;
            }
            if (!cell.inCurrentMonth && !isSelected) {
              colInt = Color.argb(120, Color.red(colInt), Color.green(colInt), Color.blue(colInt));
            }
            eventDotPaint.setColor(colInt);
            canvas.drawCircle(startDotX + d * dotStep, dotY, dotR, eventDotPaint);
          }
        }
      }
    }

    return bmp;
  }

  private static void drawInsetNeumorphicRect(
      Canvas canvas,
      RectF rect,
      float radius,
      int topColor,
      int bottomColor,
      int shadowColor,
      int highlightColor,
      int borderColor,
      float u,
      float shadowScale) {

    Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    fillPaint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom, topColor, bottomColor, Shader.TileMode.CLAMP));
    canvas.drawRoundRect(rect, radius, radius, fillPaint);

    Path clip = new Path();
    clip.addRoundRect(rect, radius, radius, Path.Direction.CW);

    canvas.save();
    canvas.clipPath(clip);

    float strokeW = Math.max(4f, 14f * u * shadowScale);
    float blurR = Math.max(3f, 10f * u * shadowScale);
    float offset = Math.max(2f, 6f * u * shadowScale);
    int scaledShadow = Color.argb(
        Math.round(Color.alpha(shadowColor) * Math.min(1f, 0.45f + 0.55f * shadowScale)),
        Color.red(shadowColor),
        Color.green(shadowColor),
        Color.blue(shadowColor));

    // Top-left inner shadow
    Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    shadowPaint.setStyle(Paint.Style.STROKE);
    shadowPaint.setStrokeWidth(strokeW);
    shadowPaint.setColor(scaledShadow);
    shadowPaint.setMaskFilter(new BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL));
    RectF sRect = new RectF(
        rect.left - strokeW * 0.35f + offset,
        rect.top - strokeW * 0.35f + offset,
        rect.right + strokeW * 0.65f + offset,
        rect.bottom + strokeW * 0.65f + offset);
    canvas.drawRoundRect(sRect, radius + strokeW * 0.25f, radius + strokeW * 0.25f, shadowPaint);

    // Bottom-right inner highlight
    Paint hlPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    hlPaint.setStyle(Paint.Style.STROKE);
    hlPaint.setStrokeWidth(strokeW);
    hlPaint.setColor(highlightColor);
    hlPaint.setMaskFilter(new BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL));
    RectF hRect = new RectF(
        rect.left - strokeW * 0.65f - offset,
        rect.top - strokeW * 0.65f - offset,
        rect.right + strokeW * 0.35f - offset,
        rect.bottom + strokeW * 0.35f - offset);
    canvas.drawRoundRect(hRect, radius + strokeW * 0.25f, radius + strokeW * 0.25f, hlPaint);

    canvas.restore();

    Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    borderPaint.setStyle(Paint.Style.STROKE);
    borderPaint.setStrokeWidth(Math.max(1f, 1.3f * u));
    borderPaint.setColor(borderColor);
    canvas.drawRoundRect(rect, radius, radius, borderPaint);
  }

  private static void drawRaisedNeumorphicPill(
      Canvas canvas,
      RectF rect,
      float radius,
      int topColor,
      int bottomColor,
      int shadowColor,
      int highlightColor,
      int borderColor,
      float u) {

    float blurR = Math.max(4f, 8.5f * u);
    float off = Math.max(2f, 4.5f * u);

    // Lower-right drop shadow
    Paint shPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    shPaint.setColor(shadowColor);
    shPaint.setMaskFilter(new BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL));
    RectF shRect = new RectF(rect.left + off, rect.top + off * 1.15f, rect.right + off, rect.bottom + off * 1.15f);
    canvas.drawRoundRect(shRect, radius, radius, shPaint);

    // Upper-left light lift
    Paint hlPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    hlPaint.setColor(highlightColor);
    hlPaint.setMaskFilter(new BlurMaskFilter(blurR * 0.85f, BlurMaskFilter.Blur.NORMAL));
    RectF hlRect = new RectF(rect.left - off * 0.7f, rect.top - off * 0.7f, rect.right - off * 0.7f, rect.bottom - off * 0.7f);
    canvas.drawRoundRect(hlRect, radius, radius, hlPaint);

    // Surface fill
    Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    fillPaint.setShader(new LinearGradient(rect.left, rect.top, rect.left, rect.bottom, topColor, bottomColor, Shader.TileMode.CLAMP));
    canvas.drawRoundRect(rect, radius, radius, fillPaint);

    // Crisp rim
    Paint bPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    bPaint.setStyle(Paint.Style.STROKE);
    bPaint.setStrokeWidth(Math.max(1f, 1.3f * u));
    bPaint.setColor(borderColor);
    canvas.drawRoundRect(rect, radius, radius, bPaint);
  }
}
