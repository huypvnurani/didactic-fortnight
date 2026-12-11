package com.yuhtahn.wheelkeys;

import android.annotation.SuppressLint;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * Thanh bên trái kiểu iPhone Duo, phủ lên thanh gốc của Carlinkit: nền là đúng phần ảnh nền
 * phía sau (nhìn như trong suốt), giờ + Wi-Fi ở trên, các app gom trong một khung kính ở giữa,
 * nút Home tròn ở dưới (bấm = Home, bấm 2 lần = Đa nhiệm, giữ = Back).
 */
@SuppressLint("ViewConstructor")
final class SideBar extends FrameLayout {
    private static final String TAG = "WheelKeys";
    /** App trên thanh, theo thứ tự. App nào không có trên máy thì bỏ qua. */
    static final String[] APPS = {
            "com.google.android.apps.youtube.music",
            "com.yuhtahn.wheelkeys",
            "com.suding.settings",
            "com.google.android.apps.bard",
    };

    interface Actions {
        void home();
        void recents();
        void back();
    }

    private final Actions actions;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap wallpaper;
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final StatusCluster cluster;
    private final LinearLayout pill;
    private View home;
    private Bitmap strip;   // phần ảnh nền nằm sau thanh
    private Bitmap frosted; // bản làm mờ của strip, dùng cho các mảng kính
    private final Paint glassPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final android.graphics.Path clip = new android.graphics.Path();

    SideBar(Context c, Actions actions) {
        super(c);
        this.actions = actions;
        setWillNotDraw(false);

        cluster = new StatusCluster(c);
        cluster.setBg(0x00000000);
        addView(cluster, new LayoutParams(LayoutParams.MATCH_PARENT, dp(68), Gravity.TOP));

        pill = new LinearLayout(c);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = dp(5);
        pill.setPadding(p, p, p, p);
        addView(pill, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        buildApps();

        ImageView home = new ImageView(c);
        home.setImageResource(R.drawable.ic_home);
        home.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int hp = dp(9);
        home.setPadding(hp, hp, hp, hp);
        LayoutParams hl = new LayoutParams(dp(40), dp(40), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hl.bottomMargin = dp(12);
        addView(home, hl);
        this.home = home;
        home.setOnTouchListener(homeGestures());

        loadWallpaper();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    StatusCluster cluster() {
        return cluster;
    }

    private void buildApps() {
        pill.removeAllViews();
        PackageManager pm = getContext().getPackageManager();
        int size = dp(38);
        boolean first = true;
        for (String pkg : APPS) {
            Drawable icon;
            try {
                icon = pm.getApplicationIcon(pkg);
            } catch (PackageManager.NameNotFoundException e) {
                continue;
            }
            ImageView v = new ImageView(getContext());
            v.setImageDrawable(icon);
            v.setScaleType(ImageView.ScaleType.FIT_CENTER);
            v.setOnClickListener(x -> open(pkg));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            if (!first) lp.topMargin = dp(7);
            first = false;
            pill.addView(v, lp);
        }
    }

    private void open(String pkg) {
        Intent i = getContext().getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            getContext().startActivity(i);
        } catch (RuntimeException e) {
            Log.w(TAG, "không mở được " + pkg, e);
        }
    }

    private View.OnTouchListener homeGestures() {
        return new View.OnTouchListener() {
            long lastUp;
            boolean held;
            final Runnable hold = () -> {
                held = true;
                actions.back();
            };

            @Override
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        held = false;
                        view.setAlpha(0.6f);
                        handler.postDelayed(hold, 600);
                        return true;
                    case MotionEvent.ACTION_UP:
                        view.setAlpha(1f);
                        handler.removeCallbacks(hold);
                        if (held) return true;
                        long now = SystemClock.uptimeMillis();
                        if (now - lastUp < 450) {
                            lastUp = 0;
                            actions.recents();
                        } else {
                            lastUp = now;
                            actions.home();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        view.setAlpha(1f);
                        handler.removeCallbacks(hold);
                        return true;
                }
                return false;
            }
        };
    }

    /** Lấy ảnh nền hệ thống để vẽ đúng phần nằm sau thanh, nhìn như thanh trong suốt. */
    void loadWallpaper() {
        try {
            Drawable d = WallpaperManager.getInstance(getContext()).getDrawable();
            if (d instanceof BitmapDrawable) wallpaper = ((BitmapDrawable) d).getBitmap();
        } catch (RuntimeException e) {
            Log.w(TAG, "không đọc được ảnh nền", e);
            wallpaper = null;
        }
        strip = null;
        frosted = null;
        invalidate();
    }

    /** Cắt đúng phần ảnh nền nằm sau thanh, rồi làm một bản mờ cho các mảng kính. */
    private void buildStrip() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        // Kích thước màn hình thật (DisplayMetrics của app đã trừ thanh bên trái).
        Rect screen = getContext().getSystemService(android.view.WindowManager.class)
                .getMaximumWindowMetrics().getBounds();
        int sw = screen.width();
        int sh = screen.height();
        strip = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(strip);
        if (wallpaper != null) {
            // Hệ thống phóng ảnh nền cho phủ kín màn hình, phóng thêm 10% (config_wallpaperMaxScale)
            // rồi căn giữa. Đã đo trên box: tỉ lệ 1,16 với ảnh 1816x720.
            float scale = Math.max((float) sw / wallpaper.getWidth(), (float) sh / wallpaper.getHeight()) * 1.1f;
            float left = (sw - wallpaper.getWidth() * scale) / 2f;
            float top = (sh - wallpaper.getHeight() * scale) / 2f;
            src.set(Math.round(-left / scale), Math.round(-top / scale),
                    Math.round((w - left) / scale), Math.round((h - top) / scale));
            dst.set(0, 0, w, h);
            c.drawBitmap(wallpaper, src, dst, paint);
        } else {
            c.drawColor(0xFF262835);
        }
        // Làm mờ: thu nhỏ rồi phóng lại nhiều lần (không cần GPU).
        Bitmap b = strip;
        int bw = Math.max(1, w / 12), bh = Math.max(1, h / 12);
        Bitmap small = Bitmap.createScaledBitmap(b, bw, bh, true);
        Bitmap mid = Bitmap.createScaledBitmap(small, Math.max(1, w / 4), Math.max(1, h / 4), true);
        frosted = Bitmap.createScaledBitmap(mid, w, h, true);
        small.recycle();
        mid.recycle();
    }

    /** Một mảng kính: nền mờ + lớp sáng + viền bắt sáng ở trên, tối dần xuống dưới. */
    private void drawGlass(Canvas canvas, RectF r, float radius) {
        // bóng đổ mềm: nhiều lớp bo tròn loang dần ra ngoài, lệch xuống dưới
        glassPaint.setShader(null);
        glassPaint.setStyle(Paint.Style.FILL);
        glassPaint.setColor(0x16000000);
        for (int k = 7; k >= 1; k--) {
            float g = dp(1.3f) * k;
            dst.set(r.left - g, r.top - g + dp(2.5f), r.right + g, r.bottom + g + dp(2.5f));
            canvas.drawRoundRect(dst, radius + g, radius + g, glassPaint);
        }
        glassPaint.setColor(0xFFFFFFFF); // độ trong của cọ nhân vào shader, phải trả về đặc

        int save = canvas.save();
        clip.reset();
        clip.addRoundRect(r, radius, radius, android.graphics.Path.Direction.CW);
        canvas.clipPath(clip);
        if (frosted != null) canvas.drawBitmap(frosted, 0, 0, paint);
        // phủ tối nhẹ cho dễ nhìn trên ảnh sáng, rồi lớp sáng: trên sáng hơn dưới
        canvas.drawColor(0x40101418);
        glassPaint.setShader(new android.graphics.LinearGradient(0, r.top, 0, r.bottom,
                new int[]{0x4DFFFFFF, 0x1AFFFFFF, 0x26FFFFFF}, new float[]{0f, 0.55f, 1f},
                android.graphics.Shader.TileMode.CLAMP));
        canvas.drawRect(r, glassPaint);
        canvas.restoreToCount(save);

        // viền bắt sáng
        glassPaint.setStyle(Paint.Style.STROKE);
        glassPaint.setStrokeWidth(dp(1.4f));
        glassPaint.setShader(new android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom,
                new int[]{0xF2FFFFFF, 0x59FFFFFF, 0xA6FFFFFF}, new float[]{0f, 0.5f, 1f},
                android.graphics.Shader.TileMode.CLAMP));
        float in = dp(0.6f);
        dst.set(r.left + in, r.top + in, r.right - in, r.bottom - in);
        canvas.drawRoundRect(dst, radius - in, radius - in, glassPaint);
        glassPaint.setShader(null);
        glassPaint.setStyle(Paint.Style.FILL);
    }

    private final RectF glassRect = new RectF();

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        strip = null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (strip == null) buildStrip();
        if (strip != null) canvas.drawBitmap(strip, 0, 0, paint);
        // tối nhẹ ở trên cùng cho giờ và vòng sóng dễ đọc trên ảnh sáng
        glassPaint.setStyle(Paint.Style.FILL);
        glassPaint.setColor(0xFFFFFFFF);
        glassPaint.setShader(new android.graphics.LinearGradient(0, 0, 0, cluster.getBottom() + dp(24),
                0x80000000, 0x00000000, android.graphics.Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, getWidth(), cluster.getBottom() + dp(24), glassPaint);
        glassPaint.setShader(null);
        if (pill.getChildCount() > 0) {
            glassRect.set(pill.getLeft(), pill.getTop(), pill.getRight(), pill.getBottom());
            drawGlass(canvas, glassRect, dp(17));
        }
        if (home != null) {
            glassRect.set(home.getLeft(), home.getTop(), home.getRight(), home.getBottom());
            drawGlass(canvas, glassRect, home.getWidth() / 2f);
        }
    }
}
