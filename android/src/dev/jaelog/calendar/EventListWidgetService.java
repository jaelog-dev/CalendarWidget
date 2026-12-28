package dev.jaelog.calendar;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class EventListWidgetService extends RemoteViewsService {

  @Override
  public RemoteViewsFactory onGetViewFactory(Intent intent) {
    return new EventListFactory(getApplicationContext(), intent);
  }

  private static final class RowData {
    final String prefix;
    final String title;
    final String counter;
    final boolean isEmpty;

    RowData(String prefix, String title, String counter, boolean isEmpty) {
      this.prefix = prefix;
      this.title = title;
      this.counter = counter;
      this.isEmpty = isEmpty;
    }
  }

  private static final class EventListFactory implements RemoteViewsFactory {
    private final Context ctx;
    private final int appWidgetId;
    private final List<RowData> rows = new ArrayList<RowData>();

    EventListFactory(Context ctx, Intent intent) {
      this.ctx = ctx;
      this.appWidgetId = intent.getIntExtra(
          AppWidgetManager.EXTRA_APPWIDGET_ID,
          AppWidgetManager.INVALID_APPWIDGET_ID);
    }

    @Override
    public void onCreate() {}

    @Override
    public void onDataSetChanged() {
      rows.clear();
      LocalDate selDate = CalendarStore.getWidgetSelectedDate(ctx, appWidgetId);
      String selDateStr = CalendarMath.formatDate(selDate);
      List<EventItem> allEvents = CalendarStore.loadEvents(ctx);
      List<EventItem> dayEvents = CalendarMath.getEventsForDate(allEvents, selDateStr);

      if (!dayEvents.isEmpty()) {
        int total = dayEvents.size();
        for (int i = 0; i < total; i++) {
          EventItem ev = dayEvents.get(i);
          String prefix = CalendarMath.formatBottomBarDatePrefix(ev, selDateStr, false);
          String counter = total > 1 ? ((i + 1) + "/" + total + " ▾") : "";
          rows.add(new RowData(prefix, ev.title, counter, false));
        }
      } else {
        EventItem upcoming = CalendarMath.findNextUpcomingEvent(allEvents, selDateStr);
        if (upcoming != null) {
          String prefix = CalendarMath.formatBottomBarDatePrefix(upcoming, selDateStr, true);
          rows.add(new RowData(prefix, upcoming.title, "", false));
        } else {
          rows.add(new RowData("", "예정된 일정 없음", "", true));
        }
      }
    }

    @Override
    public void onDestroy() {
      rows.clear();
    }

    @Override
    public int getCount() {
      return rows.size();
    }

    @Override
    public RemoteViews getViewAt(int position) {
      if (position < 0 || position >= rows.size()) {
        return null;
      }
      RowData row = rows.get(position);
      boolean dark = MuseCalendarWidgetProvider.isDarkTheme(ctx);
      int coral = Color.parseColor(dark ? "#EA6A47" : "#E05A3A");
      int primary = Color.parseColor(dark ? "#F3F5F8" : "#1E232B");
      int secondary = Color.parseColor(dark ? "#8C95A6" : "#6E7787");
      int empty = Color.parseColor(dark ? "#7D8798" : "#8A93A2");

      RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.item_widget_event);
      if (row.isEmpty) {
        rv.setViewVisibility(R.id.event_prefix, View.GONE);
        rv.setViewVisibility(R.id.event_counter, View.GONE);
        rv.setTextViewText(R.id.event_title, row.title);
        rv.setTextColor(R.id.event_title, empty);
      } else {
        rv.setViewVisibility(R.id.event_prefix, View.VISIBLE);
        rv.setTextViewText(R.id.event_prefix, row.prefix);
        rv.setTextColor(R.id.event_prefix, coral);
        rv.setTextViewText(R.id.event_title, row.title);
        rv.setTextColor(R.id.event_title, primary);
        if (row.counter.isEmpty()) {
          rv.setViewVisibility(R.id.event_counter, View.GONE);
        } else {
          rv.setViewVisibility(R.id.event_counter, View.VISIBLE);
          rv.setTextViewText(R.id.event_counter, row.counter);
          rv.setTextColor(R.id.event_counter, secondary);
        }
      }

      return rv;
    }

    @Override
    public RemoteViews getLoadingView() {
      return null;
    }

    @Override
    public int getViewTypeCount() {
      return 1;
    }

    @Override
    public long getItemId(int position) {
      return position;
    }

    @Override
    public boolean hasStableIds() {
      return false;
    }
  }
}
