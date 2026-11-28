package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Medidores reales del motor: pico, RMS, reducción del compresor y del limitador, y clipping. */
final class MeterView extends View {

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float peak = -90f;
    private float hold = -90f;
    private long holdAt;
    private float rms = -90f;
    private float comp;
    private float lim;
    private boolean running;

    MeterView(Context c) {
        super(c);
        bg.setColor(0x22FFFFFF);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(Ui.dp(11));
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(132));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        super.onDetachedFromWindow();
    }

    private static float fall(float cur, float tgt, float rate) {
        return tgt > cur ? tgt : cur - rate;
    }

    private void row(Canvas cv, int i, String label, float frac, int color, String value, boolean fromRight) {
        int w = getWidth();
        float labelW = Ui.dp(46);
        float valW = Ui.dp(50);
        float top = Ui.dp(6) + i * Ui.dp(24);
        float h = Ui.dp(12);
        float x0 = labelW;
        float x1 = w - valW;
        r.set(x0, top, x1, top + h);
        cv.drawRoundRect(r, h / 2, h / 2, bg);
        frac = Math.max(0f, Math.min(1f, frac));
        if (frac > 0.002f) {
            bar.setColor(color);
            if (fromRight) r.set(x1 - (x1 - x0) * frac, top, x1, top + h);
            else r.set(x0, top, x0 + (x1 - x0) * frac, top + h);
            cv.drawRoundRect(r, h / 2, h / 2, bar);
        }
        text.setTextAlign(Paint.Align.LEFT);
        cv.drawText(label, 0, top + h - Ui.dp(1), text);
        text.setTextAlign(Paint.Align.RIGHT);
        cv.drawText(value, w, top + h - Ui.dp(1), text);
    }

    @Override
    protected void onDraw(Canvas cv) {
        boolean live = Meters.live();
        long now = System.currentTimeMillis();
        float p = live ? Meters.outPeakDb : -90f;
        peak = fall(peak, p, 1.2f);
        if (p >= hold || now - holdAt > 1200) {
            hold = Math.max(p, hold - 2f);
            if (p >= hold) holdAt = now;
        }
        rms = fall(rms, live ? Meters.outRmsDb : -90f, 0.8f);
        comp = live ? Meters.compGrDb : 0f;
        lim = live ? Meters.limGrDb : 0f;

        int accent = Theme.accent();
        boolean hot = peak > -1.5f;
        row(cv, 0, "PICO", (peak + 60f) / 60f, hot ? 0xFFFF453A : (peak > -6f ? 0xFFFFB02E : accent),
                live ? String.format(java.util.Locale.US, "%.1f dB", Math.max(-60f, peak)) : "—", false);
        row(cv, 1, "RMS", (rms + 60f) / 60f, accent,
                live ? String.format(java.util.Locale.US, "%.1f dB", Math.max(-60f, rms)) : "—", false);
        row(cv, 2, "COMP", -comp / 12f, 0xFF64D2FF,
                String.format(java.util.Locale.US, "%.1f dB", comp), true);
        row(cv, 3, "LIM", -lim / 12f, 0xFFFF9F0A,
                String.format(java.util.Locale.US, "%.1f dB", lim), true);

        // marca de retención del pico y luz de clipping
        float x0 = Ui.dp(46);
        float x1 = getWidth() - Ui.dp(50);
        float hx = x0 + (x1 - x0) * Math.max(0f, Math.min(1f, (hold + 60f) / 60f));
        bar.setColor(0xFFFFFFFF);
        cv.drawRect(hx - Ui.dp(1), Ui.dp(5), hx + Ui.dp(1), Ui.dp(19), bar);
        boolean clip = Meters.clipRecent();
        bar.setColor(clip ? 0xFFFF453A : 0x33FFFFFF);
        cv.drawCircle(Ui.dp(8), getHeight() - Ui.dp(14), Ui.dp(5), bar);
        text.setTextAlign(Paint.Align.LEFT);
        cv.drawText(clip ? "CLIP — recorte digital detectado" : "Sin recorte digital",
                Ui.dp(20), getHeight() - Ui.dp(10), text);
        if (running) postInvalidateOnAnimation();
    }
}
