package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Control de cristal tipo "centro de control": una pastilla grande que se llena con el degradé
 * del tema. Se toca o se arrastra en cualquier punto (cómodo con una mano). Muestra el valor.
 */
final class GlassSlider extends View {

    interface Listener {
        void onChange(float value, boolean fromUser);
    }

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path clip = new Path();
    private float value;
    private int lastTick = -1;
    private Listener listener;

    GlassSlider(Context c) {
        super(c);
        bg.setColor(0x26FFFFFF);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Ui.dp(1));
        rim.setColor(0x44FFFFFF);
        text.setColor(0xFFFFFFFF);
        text.setFakeBoldText(true);
        text.setTextSize(Ui.dp(15));
        tick.setColor(0x33FFFFFF);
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
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(52));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        float rad = h / 2f;
        r.set(Ui.dp(1), Ui.dp(1), w - Ui.dp(1), h - Ui.dp(1));
        cv.drawRoundRect(r, rad, rad, bg);

        int[] flow = Theme.flow();
        int accent = Theme.accent();
        int a = flow.length > 0 ? flow[0] : accent;
        int b = flow.length > 1 ? flow[flow.length - 1] : accent;
        float fw = Math.max(h, w * value);
        clip.reset();
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        fill.setShader(new LinearGradient(0, 0, w, 0, new int[]{a, b}, null,
                Shader.TileMode.CLAMP));
        fill.setAlpha(value < 0.005f ? 0 : 215);
        r.set(0, 0, fw, h);
        cv.drawRect(r, fill);
        // brillo de cristal en la mitad de arriba
        fill.setShader(new LinearGradient(0, 0, 0, h, 0x55FFFFFF, 0x00FFFFFF,
                Shader.TileMode.CLAMP));
        fill.setAlpha(255);
        r.set(0, 0, w, h * 0.55f);
        cv.drawRect(r, fill);
        cv.restore();
        r.set(Ui.dp(1), Ui.dp(1), w - Ui.dp(1), h - Ui.dp(1));
        cv.drawRoundRect(r, rad, rad, rim);

        // perilla blanca al final del relleno
        float kx = Math.max(rad, Math.min(w - rad, w * value));
        tick.setColor(0xFFFFFFFF);
        cv.drawCircle(kx, h / 2f, Ui.dp(8), tick);
        tick.setColor(0x33FFFFFF);

        String t = Math.round(value * 100) + "%";
        text.setTextAlign(Paint.Align.RIGHT);
        float tw = text.measureText(t);
        float tx = w - Ui.dp(18);
        if (kx > tx - tw - Ui.dp(14)) tx = Math.max(tw + Ui.dp(18), kx - Ui.dp(18));
        cv.drawText(t, tx, h / 2f + Ui.dp(5), text);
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
        float nv = Math.max(0f, Math.min(1f, x / (float) getWidth()));
        nv = Math.round(nv * 100f) / 100f;
        if (nv == value) return;
        value = nv;
        int t = Math.round(nv * 10f);
        if (t != lastTick) {
            lastTick = t;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        invalidate();
        if (listener != null) listener.onChange(value, true);
    }
}
