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
import android.graphics.drawable.GradientDrawable;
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

    SideBar(Context c, Actions actions) {
        super(c);
        this.actions = actions;
        setWillNotDraw(false);

        cluster = new StatusCluster(c);
        cluster.setBg(0x00000000);
        addView(cluster, new LayoutParams(LayoutParams.MATCH_PARENT, dp(100), Gravity.TOP));

        pill = new LinearLayout(c);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = dp(6);
        pill.setPadding(p, p, p, p);
        GradientDrawable glass = new GradientDrawable();
        glass.setCornerRadius(dp(18));
        glass.setColor(0x38FFFFFF);
        glass.setStroke(dp(1), 0x55FFFFFF);
        pill.setBackground(glass);
        addView(pill, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        buildApps();

        ImageView home = new ImageView(c);
        home.setImageResource(R.drawable.ic_home);
        home.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int hp = dp(9);
        home.setPadding(hp, hp, hp, hp);
        GradientDrawable round = new GradientDrawable();
        round.setShape(GradientDrawable.OVAL);
        round.setColor(0x38FFFFFF);
        round.setStroke(dp(1), 0x55FFFFFF);
        home.setBackground(round);
        LayoutParams hl = new LayoutParams(dp(40), dp(40), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hl.bottomMargin = dp(12);
        addView(home, hl);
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
        int size = dp(36);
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
            if (!first) lp.topMargin = dp(8);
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
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        if (wallpaper != null) {
            // Ảnh nền được phóng cho vừa chiều cao màn hình và căn giữa theo chiều ngang.
            float scale = Math.max((float) sw / wallpaper.getWidth(), (float) sh / wallpaper.getHeight());
            float drawnW = wallpaper.getWidth() * scale;
            float left = (sw - drawnW) / 2f;
            float top = (sh - wallpaper.getHeight() * scale) / 2f;
            int sx0 = Math.round((0 - left) / scale);
            int sx1 = Math.round((getWidth() - left) / scale);
            int sy0 = Math.round((0 - top) / scale);
            int sy1 = Math.round((getHeight() - top) / scale);
            src.set(sx0, sy0, sx1, sy1);
            dst.set(0, 0, getWidth(), getHeight());
            canvas.drawBitmap(wallpaper, src, dst, paint);
            canvas.drawColor(0x33000000);
        } else {
            canvas.drawColor(0xFF262835);
        }
        super.onDraw(canvas);
    }
}
