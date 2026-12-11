package com.yuhtahn.carhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** Đồng hồ tốc độ dạng vòng cung. */
public class SpeedGauge extends View {
    private static final float MAX_KMH = 160f;
    private static final float START = 135f;
    private static final float SWEEP = 270f;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private float kmh = -1;

    public SpeedGauge(Context c) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setStrokeWidth(10 * d);
        track.setColor(0x33FFFFFF);
        arc.set(track);
        arc.setColor(0xFF42A5F5);
        number.setColor(0xFFFFFFFF);
        number.setTextAlign(Paint.Align.CENTER);
        number.setTypeface(Typeface.DEFAULT_BOLD);
        unit.setColor(0xB3FFFFFF);
        unit.setTextAlign(Paint.Align.CENTER);
    }

    /** Tốc độ km/h, số âm nghĩa là chưa có GPS. */
    public void setSpeed(float kmh) {
        this.kmh = kmh;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float size = Math.min(w, h) - track.getStrokeWidth() * 2;
        float cx = w / 2f, cy = h / 2f;
        box.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
        canvas.drawArc(box, START, SWEEP, false, track);
        if (kmh > 0) {
            float frac = Math.min(kmh / MAX_KMH, 1f);
            arc.setColor(kmh > 80 ? 0xFFFFA726 : 0xFF42A5F5);
            canvas.drawArc(box, START, SWEEP * frac, false, arc);
        }
        number.setTextSize(size * 0.30f);
        unit.setTextSize(size * 0.10f);
        String n = kmh < 0 ? "--" : String.valueOf(Math.round(kmh));
        canvas.drawText(n, cx, cy + size * 0.10f, number);
        canvas.drawText("km/h", cx, cy + size * 0.28f, unit);
    }
}
