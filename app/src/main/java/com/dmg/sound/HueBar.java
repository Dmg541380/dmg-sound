package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** Barra de tonos: arrastra para elegir cualquier color del arcoíris. */
final class HueBar extends View {

    interface Listener {
        /** {@code done} es verdadero al soltar el dedo. */
        void onHue(float hue, boolean done);
    }

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float hue = 280f;
    private Listener listener;

    HueBar(Context c) {
        super(c);
        ring.setColor(Ui.WHITE);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Ui.dp(3));
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setHue(float h) {
        hue = h;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        int[] colors = new int[13];
        for (int i = 0; i < colors.length; i++) {
            colors[i] = Color.HSVToColor(new float[]{i * 30f, 0.78f, 1f});
        }
        bar.setShader(new LinearGradient(pad(), 0, w - pad(), 0, colors, null,
                Shader.TileMode.CLAMP));
    }

    private float pad() {
        return Ui.dp(16);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float h = getHeight();
        float th = Ui.dp(14);
        rect.set(pad(), h / 2f - th / 2f, getWidth() - pad(), h / 2f + th / 2f);
        canvas.drawRoundRect(rect, th / 2f, th / 2f, bar);
        float x = pad() + hue / 360f * (getWidth() - 2 * pad());
        dot.setColor(Color.HSVToColor(new float[]{hue, 0.78f, 1f}));
        canvas.drawCircle(x, h / 2f, Ui.dp(12), dot);
        canvas.drawCircle(x, h / 2f, Ui.dp(12), ring);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE
                || a == MotionEvent.ACTION_UP) {
            float span = getWidth() - 2 * pad();
            if (span > 0) {
                hue = Math.max(0f, Math.min(359f, (e.getX() - pad()) / span * 360f));
                invalidate();
                if (listener != null) listener.onHue(hue, a == MotionEvent.ACTION_UP);
            }
            return true;
        }
        if (a == MotionEvent.ACTION_CANCEL) {
            if (listener != null) listener.onHue(hue, true);
            return true;
        }
        return super.onTouchEvent(e);
    }
}
