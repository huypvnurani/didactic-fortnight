package com.yuhtahn.wheelkeys;

import android.accessibilityservice.AccessibilityService;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.ImageView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Bắt phím vô lăng (Android Auto đưa vào box dưới dạng KeyEvent) và đổi thành hành động
 * theo cấu hình: bấm 1 lần / bấm 2 lần / giữ lâu. Kèm nút back nổi.
 */
public class WheelKeysService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private static final String TAG = "WheelKeys";
    /** Thời gian chờ lần bấm thứ 2 để tính là bấm 2 lần. */
    private static final long DOUBLE_WINDOW_MS = 450;
    /** Giữ quá thời gian này thì tính là giữ lâu. */
    private static final long HOLD_MS = 600;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SparseArray<KeyState> states = new SparseArray<>();
    private SharedPreferences prefs;
    private AudioManager audio;
    private WindowManager windowManager;
    private View floatBack;
    private View homeZone;
    private View slotCover;
    private android.graphics.Rect coverRect;
    private GradientDrawable coverBg;
    private final Runnable sampler = this::sampleColors;
    @SuppressWarnings("deprecation")
    private final android.content.BroadcastReceiver wallpaperChanged = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, Intent i) {
            if (statusCluster instanceof SideBar) ((SideBar) statusCluster).loadWallpaper();
        }
    };
    private View statusCluster;
    private final android.content.BroadcastReceiver coverReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, Intent i) {
            android.graphics.Rect r = i.getParcelableExtra("rect", android.graphics.Rect.class);
            showCover(r, i.getStringExtra("title"));
        }
    };

    private static final class KeyState {
        boolean down;
        boolean holdFired;
        int clicks;
        Runnable holdTask;
        Runnable singleTask;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        prefs = Config.prefs(this);
        audio = getSystemService(AudioManager.class);
        windowManager = getSystemService(WindowManager.class);
        prefs.registerOnSharedPreferenceChangeListener(this);
        updateFloatBack();
        addStatusCluster();
        registerReceiver(wallpaperChanged, new android.content.IntentFilter(Intent.ACTION_WALLPAPER_CHANGED));
        registerReceiver(coverReceiver, new android.content.IntentFilter("com.yuhtahn.wheelkeys.SLOT_COVER"),
                RECEIVER_EXPORTED);
        Log.i(TAG, "service connected");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Không cần sự kiện cửa sổ; chỉ dùng bộ lọc phím.
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        removeFloatBack();
        showCover(null, null);
        if (statusCluster != null) {
            try {
                windowManager.removeView(statusCluster);
            } catch (RuntimeException ignored) {
            }
            statusCluster = null;
        }
        try {
            unregisterReceiver(wallpaperChanged);
        } catch (RuntimeException ignored) {
        }
        try {
            unregisterReceiver(coverReceiver);
        } catch (RuntimeException ignored) {
        }
        if (homeZone != null) {
            try {
                windowManager.removeView(homeZone);
            } catch (RuntimeException ignored) {
            }
            homeZone = null;
        }
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- phím

    private boolean isHandledKey(int keyCode) {
        for (int k : Config.KEYS) if (k == keyCode) return true;
        return false;
    }

    /** Đang đổ chuông hoặc đang gọi: để nguyên phím cho hệ thống xử lý. */
    private boolean inCall() {
        int mode = audio.getMode();
        return mode == AudioManager.MODE_RINGTONE
                || mode == AudioManager.MODE_IN_CALL
                || mode == AudioManager.MODE_IN_COMMUNICATION;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        final int code = event.getKeyCode();
        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "key " + event);
        if (!isHandledKey(code)) return false;

        final String single = Config.get(this, code, Config.GESTURE_SINGLE);
        final String dbl = Config.get(this, code, Config.GESTURE_DOUBLE);
        final String hold = Config.get(this, code, Config.GESTURE_HOLD);
        final boolean anyCustom = Config.isCustom(single) || Config.isCustom(dbl) || Config.isCustom(hold);

        if (!anyCustom || inCall()) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                record(code, "giữ nguyên (" + (anyCustom ? "đang gọi" : "chưa cài") + ")");
            }
            return false;
        }

        KeyState st = states.get(code);
        if (st == null) {
            st = new KeyState();
            states.put(code, st);
        }
        final KeyState s = st;

        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() > 0 || s.down) return true;
            s.down = true;
            s.holdFired = false;
            if (Config.isCustom(hold)) {
                s.holdTask = () -> {
                    s.holdFired = true;
                    s.clicks = 0;
                    cancel(s.singleTask);
                    fire(code, Config.GESTURE_HOLD);
                };
                handler.postDelayed(s.holdTask, HOLD_MS);
            }
            return true;
        }

        if (event.getAction() == KeyEvent.ACTION_UP) {
            s.down = false;
            cancel(s.holdTask);
            if (s.holdFired) return true;

            s.clicks++;
            if (Config.isCustom(dbl)) {
                if (s.clicks >= 2) {
                    cancel(s.singleTask);
                    s.clicks = 0;
                    fire(code, Config.GESTURE_DOUBLE);
                } else {
                    s.singleTask = () -> {
                        s.clicks = 0;
                        fire(code, Config.GESTURE_SINGLE);
                    };
                    handler.postDelayed(s.singleTask, DOUBLE_WINDOW_MS);
                }
            } else {
                s.clicks = 0;
                fire(code, Config.GESTURE_SINGLE);
            }
            return true;
        }
        return true;
    }

    private void cancel(Runnable r) {
        if (r != null) handler.removeCallbacks(r);
    }

    private void fire(int keyCode, String gesture) {
        String action = Config.get(this, keyCode, gesture);
        record(keyCode, Config.gestureLabel(gesture) + " → " + Config.actionLabel(this, action));
        if (Config.ACTION_DEFAULT.equals(action)) {
            replayDefault(keyCode);
        } else {
            runAction(action);
        }
    }

    private void record(int keyCode, String what) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String line = time + "  " + Config.keyLabel(keyCode) + ": " + what;
        Log.i(TAG, line);
        prefs.edit().putString(Config.PREF_LAST_EVENT, line).apply();
    }

    /** Làm lại việc mà phím vốn làm khi chưa bị đổi. */
    private void replayDefault(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_SEARCH:
                openAssistant();
                break;
            case KeyEvent.KEYCODE_HOME:
                performGlobalAction(GLOBAL_ACTION_HOME);
                break;
            case KeyEvent.KEYCODE_CALL:
            case KeyEvent.KEYCODE_ENDCALL:
                // Ngoài cuộc gọi hai phím này không có việc mặc định.
                break;
            default:
                sendMediaKey(keyCode);
        }
    }

    private void runAction(String action) {
        if (action.startsWith(Config.ACTION_APP_PREFIX)) {
            openApp(action.substring(Config.ACTION_APP_PREFIX.length()));
            return;
        }
        switch (action) {
            case Config.ACTION_PLAY_PAUSE: sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); break;
            case Config.ACTION_NEXT: sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT); break;
            case Config.ACTION_PREV: sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS); break;
            case Config.ACTION_BACK: performGlobalAction(GLOBAL_ACTION_BACK); break;
            case Config.ACTION_HOME: performGlobalAction(GLOBAL_ACTION_HOME); break;
            case Config.ACTION_RECENTS: performGlobalAction(GLOBAL_ACTION_RECENTS); break;
            case Config.ACTION_NOTIFICATIONS: performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); break;
            case Config.ACTION_ASSIST: openAssistant(); break;
            case Config.ACTION_NONE:
            default:
                break;
        }
    }

    private void sendMediaKey(int keyCode) {
        long now = SystemClock.uptimeMillis();
        audio.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
        audio.dispatchMediaKeyEvent(new KeyEvent(now, now + 20, KeyEvent.ACTION_UP, keyCode, 0));
    }

    private void openAssistant() {
        // Cách box Carlinkit tự mở trợ lý: gửi broadcast cho SystemUI.
        Intent box = new Intent("com.android.intent.ext.main.open.assist");
        box.setPackage("com.android.systemui");
        sendBroadcast(box);
    }

    private void openApp(String pkg) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) {
            Log.w(TAG, "không mở được " + pkg);
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Log.w(TAG, "không mở được " + pkg, e);
        }
    }

    // ---------------------------------------------------------------- nút back nổi

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if (Config.PREF_FLOAT_BACK.equals(key)) handler.post(this::updateFloatBack);
    }

    private void updateFloatBack() {
        boolean want = prefs.getBoolean(Config.PREF_FLOAT_BACK, false);
        if (want && floatBack == null) addFloatBack();
        else if (!want) removeFloatBack();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    @SuppressLint("ClickableViewAccessibility")
    private void addFloatBack() {
        ImageView v = new ImageView(this);
        v.setImageResource(R.drawable.ic_back);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp(9);
        v.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0x8C000000);
        bg.setStroke(dp(1), 0x66FFFFFF);
        v.setBackground(bg);

        int size = dp(42);
        final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = prefs.getInt(Config.PREF_FLOAT_X, dp(20));
        lp.y = prefs.getInt(Config.PREF_FLOAT_Y, dp(300));

        final int touchSlop = dp(8);
        v.setOnTouchListener(new View.OnTouchListener() {
            float startRawX, startRawY;
            int startX, startY;
            boolean dragging;
            final Runnable longPress = () -> {
                dragging = true; // không tính là chạm nữa
                performGlobalAction(GLOBAL_ACTION_HOME);
            };

            @Override
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startRawX = e.getRawX();
                        startRawY = e.getRawY();
                        startX = lp.x;
                        startY = lp.y;
                        dragging = false;
                        view.setAlpha(0.6f);
                        handler.postDelayed(longPress, 700);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - startRawX;
                        float dy = e.getRawY() - startRawY;
                        if (!dragging && Math.hypot(dx, dy) > touchSlop) {
                            dragging = true;
                            handler.removeCallbacks(longPress);
                        }
                        if (dragging) {
                            lp.x = startX + Math.round(dx);
                            lp.y = startY + Math.round(dy);
                            windowManager.updateViewLayout(view, lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(longPress);
                        view.setAlpha(1f);
                        if (dragging) {
                            prefs.edit().putInt(Config.PREF_FLOAT_X, lp.x)
                                    .putInt(Config.PREF_FLOAT_Y, lp.y).apply();
                        } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                            performGlobalAction(GLOBAL_ACTION_BACK);
                        }
                        return true;
                }
                return false;
            }
        });

        try {
            windowManager.addView(v, lp);
            floatBack = v;
        } catch (RuntimeException e) {
            Log.w(TAG, "không hiện được nút back nổi", e);
        }
    }

    private void removeFloatBack() {
        if (floatBack != null) {
            try {
                windowManager.removeView(floatBack);
            } catch (RuntimeException ignored) {
            }
            floatBack = null;
        }
    }

    // ------------------------------------------------- nút Home trên thanh bên trái

    /**
     * Nút Home của thanh bên trái (SystemUI Carlinkit) không gửi phím cho app, và giữ lâu
     * thì hệ thống mở Trợ lý. Nên phủ một vùng trong suốt lên đúng chỗ nút đó:
     * bấm 1 lần = Home, bấm 2 lần = Đa nhiệm, giữ = Back.
     */
    @SuppressLint("ClickableViewAccessibility")
    private void addHomeZone() {
        if (homeZone != null) return;
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int w = Math.round(104 * m.widthPixels / 1920f);
        int h = Math.round(120 * m.heightPixels / 720f);
        View v = new View(this);
        final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = m.heightPixels - h;
        v.setOnTouchListener(new View.OnTouchListener() {
            long lastUp;
            boolean held;
            final Runnable hold = () -> {
                held = true;
                performGlobalAction(GLOBAL_ACTION_BACK);
            };

            @Override
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        held = false;
                        handler.postDelayed(hold, HOLD_MS);
                        return true;
                    case MotionEvent.ACTION_UP:
                        handler.removeCallbacks(hold);
                        if (held) return true;
                        long now = SystemClock.uptimeMillis();
                        if (now - lastUp < DOUBLE_WINDOW_MS) {
                            lastUp = 0;
                            performGlobalAction(GLOBAL_ACTION_RECENTS);
                        } else {
                            lastUp = now;
                            performGlobalAction(GLOBAL_ACTION_HOME);
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(hold);
                        return true;
                }
                return false;
            }
        });
        try {
            windowManager.addView(v, lp);
            homeZone = v;
        } catch (RuntimeException e) {
            Log.w(TAG, "không phủ được nút Home", e);
        }
    }

    // --------------------------------------------- che thanh tiêu đề ô app của Car Home

    /** Phủ một dải tối lên thanh tiêu đề cửa sổ nổi (nút phóng to, nút X). r = null để bỏ. */
    private void showCover(android.graphics.Rect r, String title) {
        if (slotCover != null) {
            try {
                windowManager.removeView(slotCover);
            } catch (RuntimeException ignored) {
            }
            slotCover = null;
        }
        if (r == null || r.isEmpty()) return;
        android.widget.TextView v = new android.widget.TextView(this);
        v.setText(title == null ? "" : title);
        v.setTextColor(0x99FFFFFF);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF101419);
        v.setBackground(bg);
        coverBg = bg;
        coverRect = new android.graphics.Rect(r);
        v.setOnTouchListener((view, e) -> true); // chặn chạm để không lỡ bấm X
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                r.width(), r.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = r.left;
        lp.y = r.top;
        try {
            windowManager.addView(v, lp);
            slotCover = v;
            handler.removeCallbacks(sampler);
            handler.postDelayed(sampler, 800);
        } catch (RuntimeException e) {
            Log.w(TAG, "không che được thanh tiêu đề", e);
        }
    }

    /** Phủ thanh bên trái kiểu iPhone Duo lên toàn bộ thanh gốc của Carlinkit. */
    private void addStatusCluster() {
        if (statusCluster != null) return;
        // Thanh gốc rộng 104 px trên màn 1920; lấy kích thước màn hình thật, không phải vùng app.
        android.graphics.Rect screen = windowManager.getMaximumWindowMetrics().getBounds();
        int w = Math.round(104 * screen.width() / 1920f);
        SideBar v = new SideBar(this, new SideBar.Actions() {
            @Override public void home() { performGlobalAction(GLOBAL_ACTION_HOME); }
            @Override public void recents() { performGlobalAction(GLOBAL_ACTION_RECENTS); }
            @Override public void back() { performGlobalAction(GLOBAL_ACTION_BACK); }
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                w, screen.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        try {
            windowManager.addView(v, lp);
            statusCluster = v;
        } catch (RuntimeException e) {
            Log.w(TAG, "không hiện được thanh bên trái", e);
        }
    }

    /**
     * Chụp màn hình (quyền của dịch vụ Trợ năng) để lấy màu ngay dưới dải che và dưới cụm
     * trạng thái, rồi tô cho trùng: dải che hòa vào đầu app, cụm trạng thái hòa vào thanh trái.
     */
    private void sampleColors() {
        if (slotCover == null) return;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            try {
                takeScreenshot(android.view.Display.DEFAULT_DISPLAY, getMainExecutor(),
                        new TakeScreenshotCallback() {
                            @Override
                            public void onSuccess(ScreenshotResult res) {
                                android.hardware.HardwareBuffer hb = res.getHardwareBuffer();
                                try {
                                    android.graphics.Bitmap hw = android.graphics.Bitmap.wrapHardwareBuffer(hb, res.getColorSpace());
                                    if (hw == null) return;
                                    android.graphics.Bitmap b = hw.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                                    hw.recycle();
                                    applySamples(b);
                                    b.recycle();
                                } catch (RuntimeException e) {
                                    Log.w(TAG, "không đọc được ảnh chụp", e);
                                } finally {
                                    hb.close();
                                }
                            }

                            @Override
                            public void onFailure(int code) {
                            }
                        });
            } catch (RuntimeException e) {
                Log.w(TAG, "không chụp được màn hình", e);
            }
        }
        handler.postDelayed(sampler, 1500);
    }

    private void applySamples(android.graphics.Bitmap b) {
        if (slotCover != null && coverBg != null && coverRect != null) {
            int x = Math.min(b.getWidth() - 1, coverRect.left + coverRect.width() / 2);
            int y = Math.min(b.getHeight() - 1, coverRect.bottom + 2);
            coverBg.setColor(0xFF000000 | b.getPixel(x, y));
        }
    }
}
