package dev.jaelog.calendar;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

  private static final int REQ_CALENDAR = 1;
  private static final String NAVER_APP_PASSWORD_HELP = "https://help.naver.com/service/5640/contents/8584";

  private final ExecutorService executor = Executors.newSingleThreadExecutor();
  private final Handler mainHandler = new Handler(Looper.getMainLooper());

  private ImageView previewImage;
  private TextView statusTitleView;
  private TextView statusDetailView;
  private LinearLayout calendarListContainer;
  private LinearLayout sourceList;
  private Button syncBtn;
  private boolean syncing = false;
  private boolean syncAgain = false;
  private boolean previewMini = false;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    SyncJobService.schedule(this);
    MidnightAlarmScheduler.scheduleNextMidnight(this);
    buildUi();
    refreshAllViews();
  }

  @Override
  public void onConfigurationChanged(Configuration newConfig) {
    super.onConfigurationChanged(newConfig);
    buildUi();
    refreshAllViews();
  }

  private boolean isUiDark() {
    int mask = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
    return mask == Configuration.UI_MODE_NIGHT_YES;
  }

  private int dp(float v) {
    return Math.round(v * getResources().getDisplayMetrics().density);
  }

  private GradientDrawable cardBg(int color, float radiusDp, int strokeColor) {
    GradientDrawable gd = new GradientDrawable();
    gd.setColor(color);
    gd.setCornerRadius(dp(radiusDp));
    gd.setStroke(dp(1), strokeColor);
    return gd;
  }

  private void buildUi() {
    final boolean dark = isUiDark();
    final int bg = Color.parseColor(dark ? "#181C24" : "#F2F4F7");
    final int card = Color.parseColor(dark ? "#232833" : "#FFFFFF");
    final int stroke = Color.parseColor(dark ? "#313847" : "#E4E8EE");
    final int textPrimary = Color.parseColor(dark ? "#F3F5F8" : "#1E232B");
    final int textSecondary = Color.parseColor(dark ? "#9AA3B2" : "#6B7280");
    final int coral = Color.parseColor(dark ? "#EA6A47" : "#E05A3A");
    final int subtleBtn = Color.parseColor(dark ? "#2F3645" : "#E8ECF2");

    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(bg);
    scroll.setFillViewport(true);
    scroll.setFitsSystemWindows(true);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(20), dp(22), dp(20), dp(36));
    scroll.addView(root);

    // Title
    TextView title = new TextView(this);
    title.setText("캘린더 위젯");
    title.setTextSize(26);
    title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    title.setTextColor(textPrimary);
    root.addView(title);

    TextView subtitle = new TextView(this);
    subtitle.setText("구글·네이버 일정을 한곳에 보는 월간 위젯");
    subtitle.setTextSize(13.5f);
    subtitle.setTextColor(textSecondary);
    subtitle.setPadding(0, dp(4), 0, dp(18));
    root.addView(subtitle);

    // Live widget preview card
    LinearLayout previewWrap = new LinearLayout(this);
    previewWrap.setOrientation(LinearLayout.VERTICAL);
    previewWrap.setGravity(Gravity.CENTER_HORIZONTAL);
    previewWrap.setPadding(dp(12), dp(12), dp(12), dp(12));
    previewWrap.setBackground(cardBg(Color.parseColor(dark ? "#1E232D" : "#E8ECF2"), 26, stroke));
    root.addView(previewWrap);

    previewImage = new ImageView(this);
    previewImage.setAdjustViewBounds(true);
    previewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
    LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(310));
    previewWrap.addView(previewImage, pvLp);

    // Preview mode toggle (4x4 full vs 2x2 mini)
    RadioGroup pvToggle = new RadioGroup(this);
    pvToggle.setOrientation(RadioGroup.HORIZONTAL);
    pvToggle.setGravity(Gravity.CENTER_HORIZONTAL);
    final RadioButton pvFull = makeRadio("4×4 전체", "full", previewMini ? "mini" : "full", textPrimary, coral);
    final RadioButton pvMini = makeRadio("2×2 미니", "mini", previewMini ? "mini" : "full", textPrimary, coral);
    pvFull.setPadding(dp(4), 0, dp(14), 0);
    pvToggle.addView(pvFull);
    pvToggle.addView(pvMini);
    pvToggle.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
      @Override
      public void onCheckedChanged(RadioGroup group, int checkedId) {
        previewMini = (checkedId == pvMini.getId());
        refreshPreview();
      }
    });
    LinearLayout.LayoutParams pvtLp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    pvtLp.topMargin = dp(8);
    previewWrap.addView(pvToggle, pvtLp);

    // Status card
    LinearLayout statusCard = new LinearLayout(this);
    statusCard.setOrientation(LinearLayout.VERTICAL);
    statusCard.setClipChildren(false); // keep button shadows whole
    statusCard.setClipToPadding(false);
    statusCard.setPadding(dp(18), dp(16), dp(18), dp(16));
    statusCard.setBackground(cardBg(card, 20, stroke));
    LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    scLp.topMargin = dp(16);
    root.addView(statusCard, scLp);

    statusTitleView = new TextView(this);
    statusTitleView.setTextSize(15);
    statusTitleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    statusTitleView.setTextColor(textPrimary);
    statusCard.addView(statusTitleView);

    statusDetailView = new TextView(this);
    statusDetailView.setTextSize(13);
    statusDetailView.setTextColor(textSecondary);
    statusDetailView.setPadding(0, dp(4), 0, dp(14));
    statusCard.addView(statusDetailView);

    // One button per calendar source
    sourceList = new LinearLayout(this);
    sourceList.setOrientation(LinearLayout.VERTICAL);
    sourceList.setClipChildren(false);
    statusCard.addView(sourceList);

    LinearLayout rowBtns = new LinearLayout(this);
    rowBtns.setOrientation(LinearLayout.HORIZONTAL);
    rowBtns.setClipChildren(false);
    LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    rbLp.topMargin = dp(10);
    statusCard.addView(rowBtns, rbLp);

    syncBtn = new Button(this);
    syncBtn.setText("지금 동기화");
    syncBtn.setAllCaps(false);
    syncBtn.setTextColor(textPrimary);
    syncBtn.setTextSize(13.5f);
    syncBtn.setBackground(cardBg(subtleBtn, 12, stroke));
    syncBtn.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        runSync(true);
      }
    });
    LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
    rowBtns.addView(syncBtn, sbLp);

    LinearLayout pinRow = new LinearLayout(this);
    pinRow.setOrientation(LinearLayout.HORIZONTAL);
    pinRow.setClipChildren(false);
    LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    prLp.topMargin = dp(10);
    statusCard.addView(pinRow, prLp);

    Button pinFullBtn = new Button(this);
    pinFullBtn.setText("4×4 위젯 추가");
    pinFullBtn.setAllCaps(false);
    pinFullBtn.setTextColor(textPrimary);
    pinFullBtn.setTextSize(13.5f);
    pinFullBtn.setBackground(cardBg(subtleBtn, 12, stroke));
    pinFullBtn.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        requestPinWidget(false);
      }
    });
    LinearLayout.LayoutParams pfLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
    pfLp.rightMargin = dp(6);
    pinRow.addView(pinFullBtn, pfLp);

    Button pinMiniBtn = new Button(this);
    pinMiniBtn.setText("2×2 미니 추가");
    pinMiniBtn.setAllCaps(false);
    pinMiniBtn.setTextColor(textPrimary);
    pinMiniBtn.setTextSize(13.5f);
    pinMiniBtn.setBackground(cardBg(subtleBtn, 12, stroke));
    pinMiniBtn.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        requestPinWidget(true);
      }
    });
    LinearLayout.LayoutParams pmLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
    pmLp.leftMargin = dp(6);
    pinRow.addView(pinMiniBtn, pmLp);

    // Calendar selection card
    LinearLayout calCard = new LinearLayout(this);
    calCard.setOrientation(LinearLayout.VERTICAL);
    calCard.setPadding(dp(18), dp(16), dp(18), dp(14));
    calCard.setBackground(cardBg(card, 20, stroke));
    LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    ccLp.topMargin = dp(14);
    root.addView(calCard, ccLp);

    TextView calHeading = new TextView(this);
    calHeading.setText("표시할 캘린더");
    calHeading.setTextSize(14.5f);
    calHeading.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    calHeading.setTextColor(textPrimary);
    calHeading.setPadding(0, 0, 0, dp(8));
    calCard.addView(calHeading);

    calendarListContainer = new LinearLayout(this);
    calendarListContainer.setOrientation(LinearLayout.VERTICAL);
    calCard.addView(calendarListContainer);

    // Display settings card
    LinearLayout setCard = new LinearLayout(this);
    setCard.setOrientation(LinearLayout.VERTICAL);
    setCard.setPadding(dp(18), dp(16), dp(18), dp(16));
    setCard.setBackground(cardBg(card, 20, stroke));
    LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    stLp.topMargin = dp(14);
    root.addView(setCard, stLp);

    TextView themeHeading = new TextView(this);
    themeHeading.setText("위젯 테마");
    themeHeading.setTextSize(14.5f);
    themeHeading.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    themeHeading.setTextColor(textPrimary);
    themeHeading.setPadding(0, 0, 0, dp(6));
    setCard.addView(themeHeading);

    RadioGroup rg = new RadioGroup(this);
    rg.setOrientation(RadioGroup.HORIZONTAL);
    String curTheme = CalendarStore.getThemeMode(this);
    RadioButton rbSys = makeRadio("시스템 자동", "system", curTheme, textPrimary, coral);
    RadioButton rbLight = makeRadio("라이트", "light", curTheme, textPrimary, coral);
    RadioButton rbDark = makeRadio("다크", "dark", curTheme, textPrimary, coral);
    rg.addView(rbSys, new RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    rg.addView(rbLight, new RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    rg.addView(rbDark, new RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    rg.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
      @Override
      public void onCheckedChanged(RadioGroup group, int checkedId) {
        if (checkedId == rbLight.getId()) CalendarStore.setThemeMode(MainActivity.this, "light");
        else if (checkedId == rbDark.getId()) CalendarStore.setThemeMode(MainActivity.this, "dark");
        else CalendarStore.setThemeMode(MainActivity.this, "system");
        refreshPreview();
        MuseCalendarWidgetProvider.updateAllWidgets(MainActivity.this);
        MuseMiniCalendarWidgetProvider.updateAllWidgets(MainActivity.this);
      }
    });
    setCard.addView(rg);

    View divider = new View(this);
    divider.setBackgroundColor(stroke);
    LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
    divLp.topMargin = dp(14);
    divLp.bottomMargin = dp(12);
    setCard.addView(divider, divLp);

    Switch mondaySwitch = new Switch(this);
    mondaySwitch.setText("월요일부터 시작 (해제 시 일요일 시작)");
    mondaySwitch.setTextSize(14);
    mondaySwitch.setTextColor(textPrimary);
    mondaySwitch.setChecked(CalendarStore.isMondayStart(this));
    mondaySwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
      @Override
      public void onCheckedChanged(android.widget.CompoundButton btn, boolean checked) {
        CalendarStore.setMondayStart(MainActivity.this, checked);
        refreshPreview();
        MuseCalendarWidgetProvider.updateAllWidgets(MainActivity.this);
        MuseMiniCalendarWidgetProvider.updateAllWidgets(MainActivity.this);
      }
    });
    setCard.addView(mondaySwitch);

    View divider2 = new View(this);
    divider2.setBackgroundColor(stroke);
    LinearLayout.LayoutParams div2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
    div2Lp.topMargin = dp(12);
    div2Lp.bottomMargin = dp(12);
    setCard.addView(divider2, div2Lp);

    Switch dotsSwitch = new Switch(this);
    dotsSwitch.setText("날짜 아래 일정 점 표시");
    dotsSwitch.setTextSize(14);
    dotsSwitch.setTextColor(textPrimary);
    dotsSwitch.setChecked(CalendarStore.isShowEventDots(this));
    dotsSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
      @Override
      public void onCheckedChanged(android.widget.CompoundButton btn, boolean checked) {
        CalendarStore.setShowEventDots(MainActivity.this, checked);
        refreshPreview();
        MuseCalendarWidgetProvider.updateAllWidgets(MainActivity.this);
        MuseMiniCalendarWidgetProvider.updateAllWidgets(MainActivity.this);
      }
    });
    setCard.addView(dotsSwitch);

    addTapTargetSetting(setCard, textPrimary, stroke, coral);

    setContentView(scroll);
  }

  private RadioButton makeRadio(String label, String value, String current, int textColor, int accentColor) {
    RadioButton rb = new RadioButton(this);
    rb.setId(View.generateViewId());
    rb.setText(label);
    rb.setTextColor(textColor);
    rb.setTextSize(13.5f);
    rb.setButtonTintList(ColorStateList.valueOf(accentColor));
    rb.setChecked(value.equals(current));
    return rb;
  }

  private void refreshAllViews() {
    refreshStatus();
    refreshCalendarList();
    refreshPreview();
  }

  private void refreshStatus() {
    String status = CalendarStore.getLastSyncStatus(this);
    long lastMs = CalendarStore.getLastSyncMs(this);
    int eventCount = CalendarStore.loadEvents(this).size();

    if (!SyncManager.anyConnected(this)) {
      statusTitleView.setText("캘린더를 연결해 주세요");
      statusDetailView.setText("일정은 이 휴대폰에만 저장되고 외부 서버로 보내지 않습니다.");
    } else {
      String time = lastMs > 0
          ? "마지막 동기화 " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new Date(lastMs))
          : "동기화 기록 없음";
      boolean ok = "OK".equals(status);
      statusTitleView.setText(ok || lastMs == 0 ? "일정 " + eventCount + "건 표시 중" : "일부 캘린더를 불러오지 못했습니다");
      statusDetailView.setText((ok || lastMs == 0 ? "" : status + "\n") + time + " · 30분마다 자동 동기화");
    }

    sourceList.removeAllViews();
    addSourceButton(DeviceCalendarSource.KEY, new Runnable() {
      @Override
      public void run() {
        connectDevice();
      }
    });
    addSourceButton(NaverCalendarSource.KEY, new Runnable() {
      @Override
      public void run() {
        openNaverDialog();
      }
    });
    if (TimeTreeClient.AVAILABLE) {
      addSourceButton(TimeTreeClient.KEY, new Runnable() {
        @Override
        public void run() {
          TimeTreeClient.openLogin(MainActivity.this, new Runnable() {
            @Override
            public void run() {
              runSync(true);
            }
          });
        }
      });
    }
  }

  private void addSourceButton(final String key, final Runnable connect) {
    final boolean dark = isUiDark();
    final CalendarSource src = SyncManager.source(key);
    final boolean connected = src.isConnected(this);
    int coral = Color.parseColor(dark ? "#EA6A47" : "#E05A3A");
    Button b = new Button(this);
    b.setAllCaps(false);
    b.setTextSize(14.5f);
    b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    b.setText(connected ? src.label() + " 연결됨 · 관리" : src.label() + " 연결");
    b.setTextColor(connected ? Color.parseColor(dark ? "#F3F5F8" : "#1E232B") : Color.WHITE);
    b.setBackground(connected
        ? cardBg(Color.parseColor(dark ? "#2F3645" : "#E8ECF2"), 14, Color.parseColor(dark ? "#313847" : "#E4E8EE"))
        : cardBg(coral, 14, coral));
    b.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        if (connected) openManageDialog(src, connect);
        else connect.run();
      }
    });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
    lp.bottomMargin = dp(8);
    sourceList.addView(b, lp);
  }

  private void openManageDialog(final CalendarSource src, final Runnable connect) {
    new AlertDialog.Builder(this)
        .setTitle(src.label())
        .setMessage((DeviceCalendarSource.KEY.equals(src.key())
            ? "연결을 해제하면 이 앱에 저장된 해당 일정이 삭제됩니다."
            : "연결을 해제하면 이 앱에 저장된 해당 일정과 로그인 정보가 삭제됩니다.")
            + " 원래 캘린더의 일정은 그대로 유지됩니다.")
        .setPositiveButton("다시 연결", new DialogInterface.OnClickListener() {
          @Override
          public void onClick(DialogInterface d, int which) {
            connect.run();
          }
        })
        .setNegativeButton("연결 해제", new DialogInterface.OnClickListener() {
          @Override
          public void onClick(DialogInterface d, int which) {
            executor.execute(new Runnable() {
              @Override
              public void run() {
                SyncManager.disconnect(getApplicationContext(), src.key());
                mainHandler.post(new Runnable() {
                  @Override
                  public void run() {
                    refreshAllViews();
                    updateWidgets();
                  }
                });
              }
            });
          }
        })
        .setNeutralButton("닫기", null)
        .show();
  }

  private void connectDevice() {
    if (DeviceCalendarSource.hasPermission(this)) {
      CalendarStore.setDeviceEnabled(this, true);
      runSync(true);
    } else {
      requestPermissions(new String[] {Manifest.permission.READ_CALENDAR}, REQ_CALENDAR);
    }
  }

  @Override
  public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(requestCode, permissions, results);
    if (requestCode != REQ_CALENDAR || results.length == 0) return;
    if (DeviceCalendarSource.hasPermission(this)) {
      connectDevice();
    } else if (!shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR)) {
      // Denied for good: Android no longer shows its prompt, only the settings page can grant it.
      new AlertDialog.Builder(this)
          .setTitle("캘린더 권한이 필요합니다")
          .setMessage("앱 정보의 권한 메뉴에서 캘린더를 허용한 뒤 다시 연결해 주세요.")
          .setPositiveButton("설정 열기", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int which) {
              startActivity(new Intent(
                  Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
            }
          })
          .setNegativeButton("닫기", null)
          .show();
    }
  }

  private void openNaverDialog() {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(24), dp(8), dp(24), 0);
    final EditText user = new EditText(this);
    user.setHint("네이버 아이디");
    user.setSingleLine(true);
    user.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    box.addView(user);
    final EditText pass = new EditText(this);
    pass.setHint("애플리케이션 비밀번호");
    pass.setSingleLine(true);
    pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    box.addView(pass);

    final AlertDialog dialog = new AlertDialog.Builder(this)
        .setTitle("네이버 캘린더 연결")
        .setMessage("네이버 로그인 비밀번호가 아니라, 2단계 인증을 켠 뒤 발급하는 애플리케이션 비밀번호를 입력하세요. 이 휴대폰에 암호화해 저장하고 네이버 서버에만 보냅니다.")
        .setView(box)
        .setPositiveButton("연결", null)
        .setNegativeButton("취소", null)
        .setNeutralButton("발급 방법", null)
        .create();
    dialog.show();
    // Set after show() so that these buttons do not close the dialog.
    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        try {
          startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(NAVER_APP_PASSWORD_HELP)));
        } catch (ActivityNotFoundException e) {
          Toast.makeText(MainActivity.this, NAVER_APP_PASSWORD_HELP, Toast.LENGTH_LONG).show();
        }
      }
    });
    final Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
    ok.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        final String id = user.getText().toString().trim().replaceFirst("(?i)@naver\\.com$", "");
        final String pw = pass.getText().toString().trim();
        if (id.isEmpty() || pw.isEmpty()) {
          Toast.makeText(MainActivity.this, "아이디와 애플리케이션 비밀번호를 입력해 주세요", Toast.LENGTH_SHORT).show();
          return;
        }
        ok.setEnabled(false);
        ok.setText("확인 중...");
        executor.execute(new Runnable() {
          @Override
          public void run() {
            String error = null;
            try {
              NaverCalendarSource.connect(getApplicationContext(), id, pw);
            } catch (Exception e) {
              error = e instanceof AuthRequiredException ? e.getMessage() : "연결 실패: " + e.getMessage();
            }
            final String message = error;
            mainHandler.post(new Runnable() {
              @Override
              public void run() {
                if (isDestroyed()) return;
                if (message == null) {
                  dialog.dismiss();
                  runSync(true);
                  return;
                }
                ok.setEnabled(true);
                ok.setText("연결");
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
              }
            });
          }
        });
      }
    });
  }

  private void addTapTargetSetting(LinearLayout card, int textPrimary, int stroke, int coral) {
    View line = new View(this);
    line.setBackgroundColor(stroke);
    LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
    lineLp.topMargin = dp(12);
    lineLp.bottomMargin = dp(12);
    card.addView(line, lineLp);

    TextView heading = new TextView(this);
    heading.setText("위젯을 누르면 열 앱");
    heading.setTextSize(14.5f);
    heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    heading.setTextColor(textPrimary);
    card.addView(heading);

    final Map<String, String> apps = CalendarLauncher.installed(this);
    String stored = CalendarStore.getTapTarget(this);
    String current = apps.containsKey(stored) ? stored : CalendarLauncher.AUTO;
    RadioGroup group = new RadioGroup(this);
    RadioButton auto = makeRadio("자동", CalendarLauncher.AUTO, current, textPrimary, coral);
    auto.setTag(CalendarLauncher.AUTO);
    group.addView(auto);
    for (Map.Entry<String, String> app : apps.entrySet()) {
      RadioButton rb = makeRadio(app.getValue(), app.getKey(), current, textPrimary, coral);
      rb.setTag(app.getKey());
      group.addView(rb);
    }
    group.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
      @Override
      public void onCheckedChanged(RadioGroup g, int checkedId) {
        View picked = g.findViewById(checkedId);
        if (picked == null) return;
        CalendarStore.setTapTarget(MainActivity.this, (String) picked.getTag());
        updateWidgets();
      }
    });
    card.addView(group);
  }

  private void updateWidgets() {
    MuseCalendarWidgetProvider.updateAllWidgets(getApplicationContext());
    MuseMiniCalendarWidgetProvider.updateAllWidgets(getApplicationContext());
  }

  private void refreshCalendarList() {
    calendarListContainer.removeAllViews();
    final boolean dark = isUiDark();
    final int textPrimary = Color.parseColor(dark ? "#F3F5F8" : "#1E232B");
    final int textSecondary = Color.parseColor(dark ? "#9AA3B2" : "#6B7280");
    final int coral = Color.parseColor(dark ? "#EA6A47" : "#E05A3A");

    List<CalendarStore.CalendarMeta> calendars = CalendarStore.loadCalendars(this);
    if (calendars.isEmpty()) {
      TextView empty = new TextView(this);
      empty.setText("캘린더를 연결하면 목록이 표시됩니다.");
      empty.setTextSize(13);
      empty.setTextColor(textSecondary);
      calendarListContainer.addView(empty);
      return;
    }

    Set<String> selected = CalendarStore.getSelectedCalendarIds(this);
    for (final CalendarStore.CalendarMeta meta : calendars) {
      CheckBox cb = new CheckBox(this);
      cb.setText(meta.name);
      cb.setTextColor(textPrimary);
      cb.setTextSize(14);
      cb.setButtonTintList(ColorStateList.valueOf(coral));
      cb.setChecked(selected.contains(meta.id));
      cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
        @Override
        public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
          Set<String> next = new LinkedHashSet<>(CalendarStore.getSelectedCalendarIds(MainActivity.this));
          if (isChecked) next.add(meta.id);
          else next.remove(meta.id);
          CalendarStore.setSelectedCalendarIds(MainActivity.this, next);
          runSync(false);
        }
      });
      calendarListContainer.addView(cb);
    }
  }

  private void refreshPreview() {
    if (previewImage == null) return;
    LocalDate today = LocalDate.now();
    boolean dark = MuseCalendarWidgetProvider.isDarkTheme(this);
    boolean mondayStart = CalendarStore.isMondayStart(this);
    boolean showEventDots = CalendarStore.isShowEventDots(this);
    List<EventItem> events = CalendarStore.loadEvents(this);
    Bitmap bmp;
    ViewGroup.LayoutParams lp = previewImage.getLayoutParams();
    if (previewMini) {
      if (lp != null) {
        lp.height = dp(220);
        previewImage.setLayoutParams(lp);
      }
      bmp = WidgetRenderer.renderMini(
          560,
          560,
          today.getYear(),
          today.getMonthValue(),
          CalendarMath.formatDate(today),
          events,
          mondayStart,
          dark,
          showEventDots);
    } else {
      if (lp != null) {
        lp.height = dp(310);
        previewImage.setLayoutParams(lp);
      }
      bmp = WidgetRenderer.render(
          620,
          640,
          today.getYear(),
          today.getMonthValue(),
          CalendarMath.formatDate(today),
          events,
          0,
          mondayStart,
          dark,
          showEventDots,
          true);
    }
    previewImage.setImageBitmap(bmp);
  }

  private void runSync(final boolean refreshCalendarList) {
    if (syncing) {
      syncAgain = true; // e.g. a calendar was ticked while a sync was running
      return;
    }
    syncing = true;
    if (syncBtn != null) {
      syncBtn.setEnabled(false);
      syncBtn.setText("동기화 중...");
    }
    executor.execute(new Runnable() {
      @Override
      public void run() {
        final SyncManager.Result res = SyncManager.syncAll(getApplicationContext(), refreshCalendarList);
        mainHandler.post(new Runnable() {
          @Override
          public void run() {
            syncing = false;
            if (syncBtn != null) {
              syncBtn.setEnabled(true);
              syncBtn.setText("지금 동기화");
            }
            refreshAllViews();
            MuseCalendarWidgetProvider.updateAllWidgets(getApplicationContext());
            MuseMiniCalendarWidgetProvider.updateAllWidgets(getApplicationContext());
            if (syncAgain) {
              syncAgain = false;
              runSync(false);
              return;
            }
            Toast.makeText(MainActivity.this, res.message, Toast.LENGTH_SHORT).show();
          }
        });
      }
    });
  }

  private void requestPinWidget(boolean mini) {
    AppWidgetManager mgr = AppWidgetManager.getInstance(this);
    ComponentName cn = new ComponentName(
        this,
        mini ? MuseMiniCalendarWidgetProvider.class : MuseCalendarWidgetProvider.class);
    if (mgr.isRequestPinAppWidgetSupported()) {
      mgr.requestPinAppWidget(cn, null, null);
    } else {
      String name = mini ? "캘린더 위젯 (2×2)" : "캘린더 위젯 (4×4)";
      Toast.makeText(this, "홈 화면을 길게 눌러 '" + name + "' 위젯을 추가해 주세요.", Toast.LENGTH_LONG).show();
    }
  }

}
