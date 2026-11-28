package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Ecualizador de 15 bandas con deslizadores verticales de cristal (-12 a +12 dB). */
final class EqView extends View {

    interface Listener {
        void onChange(float[] gains, boolean fromUser);
    }

    private static final float RANGE = 12f;
    private static final String[] LABELS = {"25", "40", "63", "100", "160", "250", "400", "630", "1k", "1.6k", "2.5k", "4k", "6.3k", "10k", "16k"};

    private final float[] gains = new float[LiveDsp.BANDS];
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Paint curve = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path();
    private final Path area = new Path();
    private Listener listener;
    private int active = -1;

    EqView(Context c) {
        super(c);
        track.setColor(0x22FFFFFF);
        text.setColor(0x99FFFFFF);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(Ui.dp(8.5f));
        curve.setStyle(Paint.Style.STROKE);
        curve.setStrokeWidth(Ui.dp(2.5f));
        curve.setStrokeCap(Paint.Cap.ROUND);
        glow.setStyle(Paint.Style.FILL);
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setGains(float[] g) {
        for (int i = 0; i < gains.length; i++) gains[i] = g[i];
        invalidate();
    }

    private float top() {
        return Ui.dp(14);
    }

    private float bottom() {
        return getHeight() - Ui.dp(26);
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth() / (float) gains.length;
        float t = top();
        float b = bottom();
        float mid = (t + b) / 2f;
        int accent = Theme.accent();
        fill.setColor(accent);
        knob.setColor(0xFFFFFFFF);
        float tw = Ui.dp(1.5f);
        // curva de respuesta suave que muestra el efecto real de los 15 controles
        line.reset();
        area.reset();
        float px = 0;
        float py = 0;
        for (int i = 0; i < gains.length; i++) {
            float cx = w * (i + 0.5f);
            float y = mid - gains[i] / RANGE * (b - t) / 2f;
            if (i == 0) {
                line.moveTo(0, y);
                area.moveTo(0, mid);
                area.lineTo(0, y);
                line.lineTo(cx, y);
                area.lineTo(cx, y);
            } else {
                float mx = (px + cx) / 2f;
                line.cubicTo(mx, py, mx, y, cx, y);
                area.cubicTo(mx, py, mx, y, cx, y);
            }
            px = cx;
            py = y;
        }
        line.lineTo(getWidth(), py);
        area.lineTo(getWidth(), py);
        area.lineTo(getWidth(), mid);
        area.close();
        glow.setShader(new LinearGradient(0, t, 0, b, (accent & 0x00FFFFFF) | 0x55000000,
                (accent & 0x00FFFFFF) | 0x08000000, Shader.TileMode.CLAMP));
        cv.drawPath(area, glow);
        curve.setColor(accent);
        cv.drawPath(line, curve);
        for (int i = 0; i < gains.length; i++) {
            float cx = w * (i + 0.5f);
            r.set(cx - tw, t, cx + tw, b);
            cv.drawRoundRect(r, tw, tw, track);
            float y = mid - gains[i] / RANGE * (b - t) / 2f;
            cv.drawCircle(cx, y, Ui.dp(i == active ? 8 : 5.5f), knob);
            cv.drawText(LABELS[i], cx, getHeight() - Ui.dp(8), text);
        }
        track.setAlpha(60);
        cv.drawRect(0, mid - 1, getWidth(), mid + 1, track);
        track.setColor(0x22FFFFFF);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float w = getWidth() / (float) gains.length;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                active = Math.max(0, Math.min(gains.length - 1, (int) (e.getX() / w)));
                update(e.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (active >= 0) {
                    active = Math.max(0, Math.min(gains.length - 1, (int) (e.getX() / w)));
                    update(e.getY());
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                active = -1;
                return true;
            default:
                return true;
        }
    }

    private void update(float y) {
        float t = top();
        float b = bottom();
        float v = ((t + b) / 2f - y) / ((b - t) / 2f) * RANGE;
        v = Math.round(Math.max(-RANGE, Math.min(RANGE, v)) * 2f) / 2f;
        if (Math.abs(v) < 0.3f) v = 0f;
        gains[active] = v;
        invalidate();
        if (listener != null) listener.onChange(gains.clone(), true);
    }
}
