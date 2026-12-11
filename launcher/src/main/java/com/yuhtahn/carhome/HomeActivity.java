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
    /**
     * Bề rộng ô app (khoảng 472 px), bằng đúng cỡ YouTube Music khi chia đôi màn hình: ở cỡ này
     * app hiện đủ nút và lời bài hát.
     */
    private static final float SLOT_WIDTH_DP = 317f;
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
    private LinearLayout rightSide;
    private ImageView slotIcon;
    private TextView slotLabel;
    private TextView date;
    private TextView lunar;
    private TextView countdown;
    private String lastSlotPkg;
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

    /**
     * Android mặc định phóng ảnh nền thêm 10% ở màn hình chính. Đặt mức "zoom out" = 1 để
     * ảnh hiện đúng cỡ phủ kín, không phóng thêm.
     */
    private void noWallpaperZoom() {
        View decor = getWindow().getDecorView();
        decor.post(() -> {
            if (decor.getWindowToken() == null) return;
            try {
                // API ẩn (cần hidden_api_policy=1 như chế độ cửa sổ nổi).
                android.app.WallpaperManager wm = android.app.WallpaperManager.getInstance(this);
                android.app.WallpaperManager.class
                        .getMethod("setWallpaperZoomOut", android.os.IBinder.class, float.class)
                        .invoke(wm, decor.getWindowToken(), 1f);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w(TAG, "không tắt được phóng ảnh nền", e);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        noWallpaperZoom();
        refresh();
        updateDate();
        String pkg = Apps.slotPackage(this);
        if (pkg != null && !pkg.equals(lastSlotPkg)) lastSlotLaunch = 0; // vừa đổi app cho ô
        lastSlotPkg = pkg;
        startSpeed();
        // Đợi bố cục xong rồi mở app vào ô.
        handler.postDelayed(this::launchSlot, 350);
    }

    @Override
    protected void onPause() {
        if (!MenuActivity.opening) sendCover(null, null);
        MenuActivity.opening = false;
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

        // Ô app sát thanh bên trái và chạy tới đáy màn hình, không lề, để cửa sổ app phủ kín.
        LinearLayout.LayoutParams slotLp = new LinearLayout.LayoutParams(dp(SLOT_WIDTH_DP),
                ViewGroup.LayoutParams.MATCH_PARENT);
        slotLp.topMargin = MIN_WINDOW_TOP;
        root.addView(buildSlot(), slotLp);

        rightSide = new LinearLayout(this);
        rightSide.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(rightSide, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.VERTICAL);
        middle.addView(buildClock(), weighted(5, false));
        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setBackground(card(CARD));
        grid.setPadding(dp(8), dp(8), dp(8), dp(8));
        middle.addView(grid, weighted(5, false));
        rightSide.addView(middle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 44));

        FrameLayout speed = new FrameLayout(this);
        speed.setBackground(card(CARD));
        speed.setPadding(dp(12), dp(12), dp(12), dp(12));
        gauge = new SpeedGauge(this);
        speed.addView(gauge, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        rightSide.addView(speed, weighted(24, true));
        return root;
    }

    private View buildSlot() {
        slot = new FrameLayout(this);
        slot.setBackgroundColor(0xFF0B0E12); // cửa sổ app góc vuông nên ô cũng vuông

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
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, 0);
        placeholder.addView(hint);
        slot.addView(placeholder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        slot.setOnClickListener(v -> {
            lastSlotLaunch = 0;
            launchSlot();
        });
        slot.setOnLongClickListener(v -> {
            MenuActivity.open(this, MenuActivity.PICK_SLOT);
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
        countdown.setOnClickListener(v -> MenuActivity.open(this, MenuActivity.COUNTDOWNS));
        col.addView(countdown, new LinearLayout.LayoutParams(full));
        box.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView gear = new ImageView(this);
        gear.setImageResource(R.drawable.ic_settings);
        gear.setAlpha(0.7f);
        gear.setPadding(dp(12), dp(12), dp(12), dp(12));
        gear.setOnClickListener(v -> MenuActivity.open(this, MenuActivity.MENU));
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
            // Các thẻ bên phải: trên và dưới cách mép bằng nhau, ngang hàng với mép trên ô app.
            int edge = MIN_WINDOW_TOP - dp(6); // dp(6) = lề của mỗi thẻ
            v.setPadding(nav.left, 0, 0, 0);
            rightSide.setPadding(pad, edge, nav.right + pad, nav.bottom + edge);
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
                                MenuActivity.unpin(this, app.pkg);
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
        // Cửa sổ nổi mất một dải cao bằng thanh tiêu đề ở cả trên lẫn dưới: dải trên được Wheel
        // Keys che, dải dưới thì kéo cửa sổ dài quá đáy màn hình để nó nằm ngoài vùng nhìn thấy.
        // Cửa sổ thấp hơn khoảng 480dp thì YouTube Music chỉ hiện ảnh bìa, mất nút và lời bài hát.
        int screenBottom = getWindowManager().getMaximumWindowMetrics().getBounds().bottom;
        Rect bounds = new Rect(loc[0], Math.max(loc[1], MIN_WINDOW_TOP), loc[0] + slot.getWidth(),
                screenBottom + dp(CAPTION_BAR_DP));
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


    // ---------------------------------------------------------------- khác

    private void openAllApps() {
        startActivity(new Intent(this, AppsActivity.class));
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
