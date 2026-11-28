package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.MotionEvent;
import android.view.View;

/**
 * Dial de cristal: arco de 270° con el degradé de color del tema, halo que crece con el valor y
 * número en el centro. Se mueve arrastrando hacia arriba o abajo (o girando el dedo).
 */
final class KnobView extends View {

    interface Listener {
        void onChange(float value, boolean fromUser);
    }

    private final String label;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cap = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private float value;
    private float downY;
    private float downValue;
    private Listener listener;

    KnobView(Context c, String label) {
        super(c);
        this.label = label;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setColor(0x26FFFFFF);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        disc.setStyle(Paint.Style.FILL);
        dot.setColor(0xFFFFFFFF);
        num.setColor(0xFFFFFFFF);
        num.setTextAlign(Paint.Align.CENTER);
        num.setFakeBoldText(true);
        cap.setColor(0xCCFFFFFF);
        cap.setTextAlign(Paint.Align.CENTER);
        cap.setFakeBoldText(true);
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
        int size = MeasureSpec.getSize(w);
        setMeasuredDimension(size, size + Ui.dp(22));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float d = w - Ui.dp(12);
        float cx = w / 2f;
        float cy = Ui.dp(6) + d / 2f;
        float stroke = Ui.dp(9);
        float rad = d / 2f - stroke;
        oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
        track.setStrokeWidth(stroke);
        arc.setStrokeWidth(stroke);

        int[] flow = Theme.flow();
        int accent = Theme.accent();

        // halo detrás del disco: respira con el valor
        halo.setShader(new RadialGradient(cx, cy, rad + Ui.dp(14),
                new int[]{(accent & 0x00FFFFFF) | ((int) (40 + 110 * value) << 24),
                        accent & 0x00FFFFFF},
                new float[]{0.55f, 1f}, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, rad + Ui.dp(14), halo);

        disc.setShader(new RadialGradient(cx, cy - rad * 0.4f, rad * 1.3f,
                0x40FFFFFF, 0x10FFFFFF, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, rad - stroke * 0.6f, disc);

        cv.drawArc(oval, 135f, 270f, false, track);
        if (value > 0.005f) {
            int n = flow.length == 0 ? 1 : flow.length;
            int[] cols = new int[n + 1];
            float[] pos = new float[n + 1];
            for (int i = 0; i < n; i++) {
                cols[i] = flow.length == 0 ? accent : flow[i];
                pos[i] = n == 1 ? 0f : 0.75f * i / (n - 1);
            }
            cols[n] = cols[n - 1];
            pos[n] = 1f;
            if (pos[n - 1] >= 1f) pos[n - 1] = 0.999f;
            cv.save();
            cv.rotate(135f, cx, cy);
            arc.setShader(new SweepGradient(cx, cy, cols, pos));
            cv.drawArc(oval, 0f, 270f * value, false, arc);
            arc.setShader(null);
            cv.restore();
        }
        double ang = Math.toRadians(135 + 270 * value);
        float px = cx + (float) Math.cos(ang) * rad;
        float py = cy + (float) Math.sin(ang) * rad;
        cv.drawCircle(px, py, Ui.dp(5), dot);

        num.setTextSize(Ui.dp(26));
        cv.drawText(Math.round(value * 100) + "", cx, cy + Ui.dp(9), num);
        cap.setTextSize(Ui.dp(11));
        cv.drawText(label.toUpperCase(), cx, getHeight() - Ui.dp(4), cap);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                downY = e.getY();
                downValue = value;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dv = (downY - e.getY()) / (float) Ui.dp(170);
                float nv = Math.max(0f, Math.min(1f, downValue + dv));
                nv = Math.round(nv * 100f) / 100f;
                if (nv != value) {
                    value = nv;
                    invalidate();
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    if (listener != null) listener.onChange(value, true);
                }
                return true;
            }
            default:
                return true;
        }
    }
}
