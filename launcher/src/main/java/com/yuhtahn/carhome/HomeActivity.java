package com.yuhtahn.carhome;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Màn hình chính cho box trên xe: ô chạy app (mặc định YouTube Music) ở bên trái,
 * đồng hồ, app ghim và đồng hồ tốc độ.
 */
public class HomeActivity extends Activity {
    private static final String TAG = "CarHome";
    private static final int CARD = 0xC0101419;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int MUTED = 0xB3FFFFFF;
    /** Ô app chiếm phần này của chiều ngang (launcher cũ khoảng 48%, giờ còn 2/3). */
    private static final float SLOT_WEIGHT = 26f;
    /** Chiều cao thanh tiêu đề của cửa sổ nổi trên box (đo được khoảng 62 px). */
    private static final float CAPTION_DP = 0f;
    /** Thanh tiêu đề cửa sổ nổi cao khoảng 62 px trên box. */
    private static final float CAPTION_BAR_DP = 42f;
    /** Hệ thống không cho cửa sổ nổi đặt cao hơn mép dưới thanh trạng thái (36 px). */
    private static final int MIN_WINDOW_TOP = 36;
    /**
     * 5 = WINDOWING_MODE_FREEFORM. Đã thử 6 (MULTI_WINDOW, không có thanh tiêu đề) nhưng
     * app thường không có TaskOrganizer nên cửa sổ không hiện lên.
     */
    private static final int SLOT_MODE = 5;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout slot;
    private ImageView slotIcon;
    private TextView slotLabel;
    private TextView date;
    private TextView lunar;
    private TextView countdown;
    private android.animation.ObjectAnimator glow;
    private LinearLayout grid;
    private SpeedGauge gauge;
    private LocationManager locationManager;
    private long lastSlotLaunch;

    private final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            refresh();
        }
    };

    private final LocationListener speedListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location l) {
            gauge.setSpeed(l.hasSpeed() ? l.getSpeed() * 3.6f : 0f);
        }

        @Override
        public void onProviderDisabled(String p) {
            gauge.setSpeed(-1);
        }

        @Override
        public void onProviderEnabled(String p) {}

        @Override
        public void onStatusChanged(String p, int s, Bundle b) {}
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        locationManager = getSystemService(LocationManager.class);
        View ui = buildUi();
        layoutUnderStatusBar(ui);
        setContentView(ui);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(packagesChanged, f);

        IntentFilter t = new IntentFilter(Intent.ACTION_TIME_TICK);
        t.addAction(Intent.ACTION_DATE_CHANGED);
        t.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                updateDate();
            }
        }, t);

        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
        }
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(packagesChanged);
        } catch (IllegalArgumentException ignored) {
        }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        startSpeed();
        // Đợi bố cục xong rồi mở app vào ô.
        handler.postDelayed(this::launchSlot, 350);
    }

    @Override
    protected void onPause() {
        sendCover(null, null);
        locationManager.removeUpdates(speedListener);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        // Đang ở màn hình chính thì back không làm gì.
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        startSpeed();
    }

    // ---------------------------------------------------------------- UI

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private GradientDrawable card(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(18));
        return d;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout.LayoutParams weighted(float w, boolean horizontal) {
        LinearLayout.LayoutParams lp = horizontal
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, w);
        int m = dp(6);
        lp.setMargins(m, m, m, m);
        return lp;
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(dp(8), dp(8), dp(8), dp(8));

        root.addView(buildSlot(), weighted(SLOT_WEIGHT, true));

        LinearLayout middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.VERTICAL);
        middle.addView(buildClock(), weighted(5, false));
        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setBackground(card(CARD));
        grid.setPadding(dp(8), dp(8), dp(8), dp(8));
        middle.addView(grid, weighted(5, false));
        root.addView(middle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 44));

        FrameLayout speed = new FrameLayout(this);
        speed.setBackground(card(CARD));
        speed.setPadding(dp(12), dp(12), dp(12), dp(12));
        gauge = new SpeedGauge(this);
        speed.addView(gauge, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(speed, weighted(24, true));
        return root;
    }

    private View buildSlot() {
        slot = new FrameLayout(this);
        slot.setBackground(card(0xCC0B0E12));

        LinearLayout placeholder = new LinearLayout(this);
        placeholder.setOrientation(LinearLayout.VERTICAL);
        placeholder.setGravity(Gravity.CENTER);
        slotIcon = new ImageView(this);
        placeholder.addView(slotIcon, new LinearLayout.LayoutParams(dp(72), dp(72)));
        slotLabel = text("", 17, MUTED, false);
        slotLabel.setGravity(Gravity.CENTER);
        slotLabel.setPadding(dp(16), dp(12), dp(16), 0);
        placeholder.addView(slotLabel);
        TextView hint = text("Giữ để đổi app", 13, 0x80FFFFFF, false);
        hint.setPadding(0, dp(6), 0, 0);
        placeholder.addView(hint);
        slot.addView(placeholder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        slot.setOnClickListener(v -> {
            lastSlotLaunch = 0;
            launchSlot();
        });
        slot.setOnLongClickListener(v -> {
            pickSlotApp();
            return true;
        });
        return slot;
    }

    private View buildClock() {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(card(CARD));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("HH:mm");
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 56);
        clock.setTextColor(TEXT);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
        clock.setGravity(Gravity.CENTER);
        clock.setIncludeFontPadding(false);
        LinearLayout.LayoutParams full = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        col.addView(clock, full);
        date = text("", 18, MUTED, false);
        date.setGravity(Gravity.CENTER);
        date.setPadding(0, dp(2), 0, 0);
        col.addView(date, new LinearLayout.LayoutParams(full));
        lunar = text("", 17, MUTED, false);
        lunar.setGravity(Gravity.CENTER);
        lunar.setPadding(0, dp(2), 0, 0);
        col.addView(lunar, new LinearLayout.LayoutParams(full));
        countdown = text("", 17, MUTED, false);
        countdown.setGravity(Gravity.CENTER);
        countdown.setPadding(dp(8), dp(6), dp(8), dp(2));
        countdown.setOnClickListener(v -> manageCountdowns());
        col.addView(countdown, new LinearLayout.LayoutParams(full));
        box.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView gear = new ImageView(this);
        gear.setImageResource(R.drawable.ic_settings);
        gear.setAlpha(0.7f);
        gear.setPadding(dp(12), dp(12), dp(12), dp(12));
        gear.setOnClickListener(v -> showMenu());
        box.addView(gear, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.END));
        updateDate();
        return box;
    }

    private void updateDate() {
        if (date == null) return;
        String[] days = {"Chủ Nhật", "Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy"};
        java.util.Calendar cal = java.util.Calendar.getInstance();
        String d = days[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1] + ", "
                + new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(new Date());
        date.setText(d);

        if (lunar != null) {
            LunarCalendar.Lunar today = LunarCalendar.fromSolar(cal.get(java.util.Calendar.DAY_OF_MONTH),
                    cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.YEAR));
            java.util.Calendar next = (java.util.Calendar) cal.clone();
            next.add(java.util.Calendar.DAY_OF_MONTH, 1);
            LunarCalendar.Lunar tomorrow = LunarCalendar.fromSolar(next.get(java.util.Calendar.DAY_OF_MONTH),
                    next.get(java.util.Calendar.MONTH) + 1, next.get(java.util.Calendar.YEAR));
            boolean lastDay = tomorrow.day == 1;
            // Mùng 1, 14, 15 và ngày cuối tháng âm: tô vàng.
            boolean special = today.day == 1 || today.day == 14 || today.day == 15 || lastDay;
            lunar.setText(today.label());
            lunar.setTextColor(special ? 0xFFFFD54F : MUTED);
            lunar.setTypeface(special ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        updateCountdown();
    }

    /**
     * Vẽ tràn lên phần trên (thanh trạng thái), chỉ chừa chỗ cho thanh điều hướng bên trái.
     * Khoảng trên cố định nên ô app luôn khớp, dù cửa sổ nào đang được chọn.
     */
    private void layoutUnderStatusBar(View root) {
        getWindow().setDecorFitsSystemWindows(false);
        final int pad = dp(8);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets nav = insets.getInsets(android.view.WindowInsets.Type.navigationBars());
            v.setPadding(nav.left + pad, MIN_WINDOW_TOP, nav.right + pad, nav.bottom + pad);
            return android.view.WindowInsets.CONSUMED;
        });
    }

    /** Đếm ngược tới mốc gần nhất; đúng ngày thì sáng lên. */
    private void updateCountdown() {
        if (countdown == null) return;
        Countdown.Next next = Countdown.next(this);
        if (glow != null) {
            glow.cancel();
            glow = null;
            countdown.setAlpha(1f);
        }
        countdown.setBackground(null);
        if (next == null) {
            countdown.setText("Chạm để thêm ngày đếm ngược");
            countdown.setTextColor(0x80FFFFFF);
            countdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            countdown.setTypeface(Typeface.DEFAULT);
            countdown.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
        } else if (next.daysLeft == 0) {
            countdown.setText("★  HÔM NAY " + next.day.label() + "  ★");
            countdown.setTextColor(0xFFFFE082);
            countdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            countdown.setTypeface(Typeface.DEFAULT_BOLD);
            countdown.setShadowLayer(dp(10), 0, 0, 0xFFFFB300);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0x33FFB300);
            bg.setStroke(dp(2), 0xCCFFC107);
            bg.setCornerRadius(dp(20));
            countdown.setBackground(bg);
            glow = android.animation.ObjectAnimator.ofFloat(countdown, "alpha", 1f, 0.55f);
            glow.setDuration(900);
            glow.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            glow.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            glow.start();
        } else {
            countdown.setText("Còn " + next.daysLeft + " ngày tới " + next.day.label());
            countdown.setTextColor(0xFF90CAF9);
            countdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            countdown.setTypeface(Typeface.DEFAULT_BOLD);
            countdown.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
        }
    }

    private void manageCountdowns() {
        final List<Countdown.Day> days = Countdown.load(this);
        java.time.LocalDate today = java.time.LocalDate.now();
        String[] items = new String[days.size() + 1];
        for (int k = 0; k < days.size(); k++) {
            Countdown.Next n = Countdown.next(java.util.Collections.singletonList(days.get(k)), today);
            items[k] = days.get(k).label() + (n == null ? ""
                    : n.daysLeft == 0 ? "   (hôm nay)" : "   (còn " + n.daysLeft + " ngày)");
        }
        items[days.size()] = "+ Thêm ngày";
        show(new AlertDialog.Builder(this)
                .setTitle("Ngày đếm ngược")
                .setItems(items, (d, w) -> {
                    if (w == days.size()) {
                        addCountdown();
                    } else {
                        Countdown.Day day = days.get(w);
                        show(new AlertDialog.Builder(this)
                                .setTitle("Xóa ngày " + day.label() + "?")
                                .setPositiveButton("Xóa", (d2, w2) -> {
                                    Countdown.remove(this, day);
                                    updateCountdown();
                                })
                                .setNegativeButton("Thôi", null)
                                .create(), this::place);
                    }
                })
                .create(), this::place);
    }

    /** Chọn ngày/tháng (lặp lại hằng năm) bằng hai cột cuộn gọn, không có năm. */
    private void addCountdown() {
        java.time.LocalDate today = java.time.LocalDate.now();
        final android.widget.NumberPicker day = new android.widget.NumberPicker(this);
        day.setMinValue(1);
        day.setMaxValue(31);
        day.setValue(today.getDayOfMonth());
        final android.widget.NumberPicker month = new android.widget.NumberPicker(this);
        month.setMinValue(1);
        month.setMaxValue(12);
        month.setValue(today.getMonthValue());
        String[] months = new String[12];
        for (int k = 0; k < 12; k++) months[k] = "Tháng " + (k + 1);
        month.setDisplayedValues(months);
        android.widget.NumberPicker.OnValueChangeListener fix = (pk, o, n) -> {
            int max = java.time.YearMonth.of(2024, month.getValue()).lengthOfMonth(); // 2024 nhuận: cho chọn 29/2
            day.setMaxValue(max);
        };
        month.setOnValueChangedListener(fix);
        fix.onValueChange(month, 0, 0);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(16), dp(8), dp(16), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(12), 0, dp(12), 0);
        row.addView(day, lp);
        row.addView(month, new LinearLayout.LayoutParams(lp));

        show(new AlertDialog.Builder(this)
                .setTitle("Thêm ngày đếm ngược")
                .setView(row)
                .setPositiveButton("Thêm", (d, w) -> {
                    Countdown.add(this, day.getValue(), month.getValue());
                    updateCountdown();
                })
                .setNegativeButton("Thôi", null)
                .create(), this::place);
    }

    private void refresh() {
        String pkg = Apps.slotPackage(this);
        Apps.App app = pkg == null ? null : Apps.load(this, pkg);
        if (app != null) {
            slotIcon.setImageDrawable(app.icon);
            slotLabel.setText("Chạm để mở " + app.label);
        } else {
            slotIcon.setImageResource(R.drawable.ic_apps);
            slotLabel.setText("Chưa có app cho ô này");
        }
        buildGrid();
    }

    private void buildGrid() {
        grid.removeAllViews();
        List<String> pinned = Apps.pinned(this);
        final int cols = 4, rows = 2;
        int idx = 0;
        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < cols; c++) {
                boolean last = (r == rows - 1 && c == cols - 1);
                View cell;
                if (last) {
                    cell = cell(null, "Tất cả ứng dụng", v -> openAllApps(), null);
                    ((ImageView) ((LinearLayout) cell).getChildAt(0)).setImageResource(R.drawable.ic_apps);
                } else if (idx < pinned.size()) {
                    final Apps.App app = Apps.load(this, pinned.get(idx++));
                    cell = app == null ? new View(this) : cell(app, app.label,
                            v -> Apps.launch(this, app.pkg),
                            v -> {
                                confirmUnpin(app);
                                return true;
                            });
                } else {
                    cell = new View(this);
                }
                row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
            grid.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        }
    }

    private View cell(Apps.App app, String label, View.OnClickListener click,
                      View.OnLongClickListener longClick) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(this);
        if (app != null) icon.setImageDrawable(app.icon);
        v.addView(icon, new LinearLayout.LayoutParams(dp(54), dp(54)));
        TextView t = text(label, 14, TEXT, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(4), dp(4), dp(4), 0);
        v.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        v.setOnClickListener(click);
        if (longClick != null) v.setOnLongClickListener(longClick);
        v.setBackgroundResource(android.R.drawable.list_selector_background);
        return v;
    }

    // ---------------------------------------------------------------- ô app

    /** Mở app của ô trong cửa sổ nổi, đặt đúng vào khung ô. */
    private void launchSlot() {
        if (SystemClock.elapsedRealtime() - lastSlotLaunch < 1500) return;
        String pkg = Apps.slotPackage(this);
        if (pkg == null || slot.getWidth() == 0) return;
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        int[] loc = new int[2];
        slot.getLocationOnScreen(loc);
        // Đẩy cửa sổ lên để thanh tiêu đề xám của cửa sổ nổi nằm ngoài khung ô.
        int caption = dp(CAPTION_DP);
        Rect bounds = new Rect(loc[0], loc[1] - caption, loc[0] + slot.getWidth(), loc[1] + slot.getHeight());
        ActivityOptions opts = ActivityOptions.makeBasic();
        opts.setLaunchBounds(bounds);
        if (getDisplay() != null) opts.setLaunchDisplayId(getDisplay().getDisplayId());
        setFreeform(opts);
        lastSlotLaunch = SystemClock.elapsedRealtime();
        try {
            startActivity(i, opts.toBundle());
            Log.i(TAG, "slot " + pkg + " " + bounds);
            CharSequence name = "";
            sendCover(new Rect(bounds.left, Math.max(bounds.top, MIN_WINDOW_TOP),
                    bounds.right, Math.max(bounds.top, MIN_WINDOW_TOP) + dp(CAPTION_BAR_DP)), name);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "không mở được app vào ô", e);
        }
    }

    /**
     * Ô app là cửa sổ nằm trên launcher, nên hộp thoại của launcher bị nó che. Đặt mọi hộp
     * thoại vào vùng bên phải ô app.
     */
    private void show(AlertDialog d, java.util.function.Consumer<AlertDialog> placer) {
        placer.accept(d);
        d.show();
    }

    private void place(AlertDialog d) {
        android.view.Window w = d.getWindow();
        if (w == null || slot == null) return;
        int[] loc = new int[2];
        slot.getLocationOnScreen(loc);
        int left = loc[0] + slot.getWidth() + dp(12);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        android.view.WindowManager.LayoutParams lp = w.getAttributes();
        lp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        lp.x = left;
        lp.width = Math.min(dp(560), screenW - left - dp(12));
        w.setAttributes(lp);
    }

    /**
     * Nhờ Wheel Keys che thanh tiêu đề (nút phóng to, nút X) của cửa sổ nổi. App thường không
     * vẽ đè được lên app khác, còn dịch vụ Trợ năng của Wheel Keys thì được.
     * rect = null để bỏ che.
     */
    private void sendCover(Rect rect, CharSequence title) {
        Intent i = new Intent("com.yuhtahn.wheelkeys.SLOT_COVER");
        i.setPackage("com.yuhtahn.wheelkeys");
        if (rect != null) {
            i.putExtra("rect", rect);
            i.putExtra("title", title == null ? "" : title.toString());
        }
        sendBroadcast(i);
    }

    /**
     * Cho app mở ở chế độ cửa sổ nổi (WINDOWING_MODE_FREEFORM = 5). API ẩn, cần
     * "settings put global hidden_api_policy 1" và bật freeform trên box.
     */
    private static void setFreeform(ActivityOptions opts) {
        try {
            ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(opts, SLOT_MODE);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "không đặt được chế độ cửa sổ nổi", e);
        }
    }

    private void pickSlotApp() {
        final List<Apps.App> apps = Apps.all(this);
        String[] labels = new String[apps.size()];
        for (int k = 0; k < apps.size(); k++) labels[k] = apps.get(k).label;
        show(new AlertDialog.Builder(this)
                .setTitle("Chọn app cho ô bên trái")
                .setItems(labels, (d, which) -> {
                    Apps.prefs(this).edit().putString(Apps.PREF_SLOT_PKG, apps.get(which).pkg).apply();
                    refresh();
                    lastSlotLaunch = 0;
                    launchSlot();
                })
                .create(), this::place);
    }

    // ---------------------------------------------------------------- khác

    private void openAllApps() {
        startActivity(new Intent(this, AppsActivity.class));
    }

    private void confirmUnpin(Apps.App app) {
        show(new AlertDialog.Builder(this)
                .setTitle(app.label)
                .setItems(new String[]{"Bỏ ghim khỏi màn hình chính"}, (d, w) -> {
                    Apps.togglePin(this, app.pkg);
                    buildGrid();
                })
                .create(), this::place);
    }

    private void showMenu() {
        String[] items = {"Đổi app cho ô bên trái", "Ngày đếm ngược", "Tất cả ứng dụng",
                "Cài đặt Android", "Chọn launcher mặc định"};
        show(new AlertDialog.Builder(this)
                .setTitle("Car Home")
                .setItems(items, (d, w) -> {
                    switch (w) {
                        case 0: pickSlotApp(); break;
                        case 1: manageCountdowns(); break;
                        case 2: openAllApps(); break;
                        case 3: startActivity(new Intent(Settings.ACTION_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
                        case 4: startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
                    }
                })
                .create(), this::place);
    }

    private void startSpeed() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            gauge.setSpeed(-1);
            return;
        }
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0,
                    speedListener, Looper.getMainLooper());
        } catch (IllegalArgumentException | SecurityException e) {
            gauge.setSpeed(-1);
        }
    }
}
