package dev.jaelog.calendar;

import android.content.Context;
import android.content.Intent;
import java.util.LinkedHashMap;
import java.util.Map;

/** Decides which calendar app a widget tap opens. */
final class CalendarLauncher {

  static final String AUTO = "auto";
  private static final String TIMETREE = "works.jubilee.timetree";
  private static final String NAVER = "com.nhn.android.calendar";
  private static final String GOOGLE = "com.google.android.calendar";
  private static final String SAMSUNG = "com.samsung.android.calendar";

  private CalendarLauncher() {}

  /** Installed calendar apps, package name to label. */
  static Map<String, String> installed(Context ctx) {
    Map<String, String> all = new LinkedHashMap<>();
    all.put(GOOGLE, "Google 캘린더");
    all.put(SAMSUNG, "삼성 캘린더");
    all.put(NAVER, "네이버 캘린더");
    all.put(TIMETREE, "TimeTree");
    Map<String, String> out = new LinkedHashMap<>();
    for (Map.Entry<String, String> e : all.entrySet()) {
      if (launchIntent(ctx, e.getKey()) != null) out.put(e.getKey(), e.getValue());
    }
    return out;
  }

  /** The chosen app, else the app of a connected source, else any installed one, else our settings. */
  static Intent intent(Context ctx) {
    String chosen = CalendarStore.getTapTarget(ctx);
    Intent i = AUTO.equals(chosen) ? null : launchIntent(ctx, chosen);
    if (i == null && SyncManager.source(TimeTreeClient.KEY).isConnected(ctx)) i = launchIntent(ctx, TIMETREE);
    if (i == null && !SyncManager.source(DeviceCalendarSource.KEY).isConnected(ctx)
        && SyncManager.source(NaverCalendarSource.KEY).isConnected(ctx)) {
      i = launchIntent(ctx, NAVER);
    }
    if (i == null && SyncManager.anyConnected(ctx)) {
      for (String pkg : installed(ctx).keySet()) {
        i = launchIntent(ctx, pkg);
        break;
      }
    }
    if (i == null) {
      i = new Intent(ctx, MainActivity.class);
      i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    return i;
  }

  private static Intent launchIntent(Context ctx, String pkg) {
    try {
      return ctx.getPackageManager().getLaunchIntentForPackage(pkg);
    } catch (RuntimeException e) {
      return null;
    }
  }
}
