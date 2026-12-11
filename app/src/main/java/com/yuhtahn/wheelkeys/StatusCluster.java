package com.yuhtahn.wheelkeys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.telephony.CellSignalStrength;
import android.telephony.CellSignalStrengthGsm;
import android.telephony.CellSignalStrengthLte;
import android.telephony.CellSignalStrengthNr;
import android.telephony.CellSignalStrengthWcdma;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.util.TypedValue;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Cụm trạng thái kiểu iPhone Duo cho góc trên thanh bên trái: giờ, một vòng cung quanh biểu
 * tượng Wi-Fi (độ mạnh Wi-Fi), 5 chấm bên dưới (sóng di động).
 */
final class StatusCluster extends View {
    static final int BG = 0xFF3D4356; // màu thanh bên trái của Carlinkit

    private final Paint time = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            poll();
            invalidate();
            handler.postDelayed(this, 3000);
        }
    };

    private String clock = "";
    private boolean wifiOn;
    private int wifiLevel; // 0..4
    private int cellLevel; // 0..4
    private String cellType = "";

    private int bg = BG;

    /** Đổi nền theo màu thật của thanh bên trái (thanh tối đi khi app dùng giao diện tối). */
    void setBg(int color) {
        if (color == bg) return;
        bg = color;
        setBackgroundColor(color);
    }

    StatusCluster(Context c) {
        super(c);
        time.setColor(0xFFFFFFFF);
        time.setTextAlign(Paint.Align.CENTER);
        time.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        time.setTextSize(sp(15));
        time.setShadowLayer(dp(2), 0, dp(0.5f), 0x80000000);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setStrokeWidth(dp(2.2f));
        track.setColor(0x55FFFFFF);
        fill.set(track);
        fill.setColor(0xFFFFFFFF);
        glyph.setStyle(Paint.Style.STROKE);
        glyph.setStrokeCap(Paint.Cap.ROUND);
        glyph.setStrokeWidth(dp(1.8f));
        label.setColor(0xFFFFFFFF);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        label.setTextSize(sp(13));
        setBackgroundColor(BG);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        handler.post(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }

    @SuppressWarnings("deprecation")
    private void poll() {
        clock = new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
        Context c = getContext();
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
            wifiOn = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            if (wifiOn) {
                WifiManager wm = c.getSystemService(WifiManager.class);
                wifiLevel = Math.min(4, WifiManager.calculateSignalLevel(wm.getConnectionInfo().getRssi(), 5));
            } else {
                wifiLevel = 0;
            }
        } catch (RuntimeException e) {
            wifiOn = false;
        }
        try {
            TelephonyManager tm = c.getSystemService(TelephonyManager.class);
            SignalStrength ss = tm.getSignalStrength();
            cellLevel = 0;
            cellType = "";
            if (ss != null) {
                cellLevel = ss.getLevel();
                List<CellSignalStrength> list = ss.getCellSignalStrengths();
                for (CellSignalStrength s : list) {
                    if (s instanceof CellSignalStrengthNr) { cellType = "5G"; break; }
                    if (s instanceof CellSignalStrengthLte) cellType = "4G";
                    else if (s instanceof CellSignalStrengthWcdma && cellType.isEmpty()) cellType = "3G";
                    else if (s instanceof CellSignalStrengthGsm && cellType.isEmpty()) cellType = "2G";
                }
            }
        } catch (RuntimeException e) {
            cellLevel = 0;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float cx = w / 2f;

        // Giờ
        float y = dp(22);
        canvas.drawText(clock, cx, y, time);

        // Vòng cung: hở phía dưới, phần sáng = độ mạnh Wi-Fi
        float rad = dp(14);
        float cy = y + dp(8) + rad;
        r.set(cx - rad, cy - rad, cx + rad, cy + rad);
        canvas.drawArc(r, 140, 260, false, track);
        if (wifiOn) canvas.drawArc(r, 140, 260 * (wifiLevel + 1) / 5f, false, fill);

        // Biểu tượng Wi-Fi: 3 cung + chấm
        int on = 0xFFFFFFFF;
        int off = 0x55FFFFFF;
        float gy = cy + dp(3);
        for (int k = 1; k <= 3; k++) {
            float gr = dp(3f) * k;
            r.set(cx - gr, gy - gr, cx + gr, gy + gr);
            glyph.setColor(wifiOn && wifiLevel >= k ? on : off);
            canvas.drawArc(r, 225, 90, false, glyph);
        }
        glyph.setStyle(Paint.Style.FILL);
        glyph.setColor(wifiOn ? on : off);
        canvas.drawCircle(cx, gy, dp(1.3f), glyph);
        glyph.setStyle(Paint.Style.STROKE);

        // 5 chấm sóng di động ở khe dưới vòng
        float dy = cy + rad - dp(1);
        float gap = dp(3.6f);
        glyph.setStyle(Paint.Style.FILL);
        for (int k = 0; k < 5; k++) {
            glyph.setColor(k <= cellLevel && !cellType.isEmpty() ? on : off);
            canvas.drawCircle(cx + (k - 2) * gap, dy, dp(1.1f), glyph);
        }
        glyph.setStyle(Paint.Style.STROKE);
    }
}
