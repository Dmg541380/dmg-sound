package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Tira de neón de 28 segmentos: se llena con el degradé del tema, late con la música (cada tira
 * escucha su parte del espectro) y pasa a ámbar/rojo cuando el ajuste entra en zona extrema.
 */
final class NeonSlider extends View {

    interface Listener {
        void onChange(float value, boolean fromUser);
    }

    private static final int SEG = 28;

    private final String name;
    private final String icon;
    private final int bandLo;
    private final int bandHi;
    private final Paint seg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float value;
    private float live;
    private int lastSeg = -1;
    private Listener listener;
    private boolean running;

    NeonSlider(Context c, String icon, String name, int bandLo, int bandHi) {
        super(c);
        this.icon = icon;
        this.name = name;
        this.bandLo = bandLo;
        this.bandHi = bandHi;
        text.setColor(0xFFFFFFFF);
        text.setFakeBoldText(true);
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setValue(float v) {
        value = Math.max(0f, Math.min(1f, v));
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(92));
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

    private static int zoneColor(float t, int accent) {
        if (t < 0.7f) return Ui.blend(accent, 0xFFFF4FD8, t / 0.7f * 0.6f);
        if (t < 0.88f) return Ui.blend(0xFFFFB02E, 0xFFFF7A1A, (t - 0.7f) / 0.18f);
        return Ui.blend(0xFFFF5A3C, 0xFFFF2457, (t - 0.88f) / 0.12f);
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        int accent = Theme.accent();
        // lectura en vivo de su zona del espectro (suavizada)
        float sum = 0;
        for (int b = bandLo; b < bandHi; b++) sum += Spectrum.levels[b];
        float tgt = sum / Math.max(1, bandHi - bandLo);
        boolean fresh = System.currentTimeMillis() - Spectrum.lastUpdate < 400;
        live += ((fresh ? tgt : 0f) - live) * 0.25f;

        // título y valor
        text.setTextSize(Ui.dp(16));
        text.setAlpha(255);
        cv.drawText(icon + "  " + name, 0, Ui.dp(20), text);
        int pct = Math.round(value * 100);
        text.setTextAlign(Paint.Align.RIGHT);
        text.setTextSize(Ui.dp(20));
        text.setColor(zoneColor(value, accent));
        cv.drawText(pct + "", w, Ui.dp(22), text);
        text.setTextSize(Ui.dp(11));
        text.setColor(0x99FFFFFF);
        String zone = value < 0.7f ? "SEGURO" : (value < 0.88f ? "INTENSO" : "EXTREMO");
        cv.drawText(zone, w - Ui.dp(34), Ui.dp(20), text);
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(0xFFFFFFFF);

        // halo detrás de la tira (crece con la música)
        float top = Ui.dp(36);
        float h = Ui.dp(44);
        int c0 = zoneColor(value, accent);
        halo.setShader(new LinearGradient(0, top - Ui.dp(10), 0, top + h + Ui.dp(14),
                new int[]{0x00000000, (c0 & 0xFFFFFF) | ((int) (30 + 90 * live * value) << 24), 0x00000000},
                null, Shader.TileMode.CLAMP));
        cv.drawRect(0, top - Ui.dp(10), w * Math.max(0.06f, value), top + h + Ui.dp(14), halo);

        float gap = Ui.dp(3);
        float sw = (w - gap * (SEG - 1)) / SEG;
        int lit = Math.round(value * SEG);
        for (int i = 0; i < SEG; i++) {
            float x = i * (sw + gap);
            float t = (i + 0.5f) / SEG;
            boolean on = i < lit;
            // los segmentos encendidos "respiran" con la música; los últimos cerca de la punta más
            float amp = on ? 0.55f + 0.45f * Math.min(1f, live * 1.6f + (i == lit - 1 ? 0.4f : 0f)) : 0f;
            float sh = h * (on ? (0.62f + 0.38f * amp) : 0.42f);
            float y = top + (h - sh) / 2f;
            r.set(x, y, x + sw, y + sh);
            if (on) {
                int col = zoneColor(t, accent);
                seg.setColor(col);
                seg.setAlpha((int) (150 + 105 * amp));
            } else {
                seg.setColor(0x1FFFFFFF);
            }
            cv.drawRoundRect(r, sw / 2f, sw / 2f, seg);
        }
        if (running) postInvalidateOnAnimation();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                set(e.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                set(e.getX());
                return true;
            default:
                return true;
        }
    }

    private void set(float x) {
        float v = Math.round(Math.max(0f, Math.min(1f, x / getWidth())) * SEG) / (float) SEG;
        int s = Math.round(v * SEG);
        if (s != lastSeg) {
            lastSeg = s;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        value = v;
        invalidate();
        if (listener != null) listener.onChange(v, true);
    }
}
