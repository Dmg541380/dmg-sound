package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Mando circular de vidrio (v9.8): un disco translúcido con un arco de 270° que se llena con los
 * colores del tema y una bolita de luz en la punta. En el centro, el valor en grande y el nombre
 * debajo. Se gira con el dedo alrededor del disco (o se toca un punto del arco). Sirve para el
 * volumen (0..100) y para el modo de sonido (PURE / HI-FI / POWER), que va por pasos.
 */
final class GlassDial extends View {

    interface Listener {
        /** done = true al soltar (o con TalkBack). */
        void onChange(int value, boolean done);
    }

    private static final float START = 135f;   // abajo a la izquierda
    private static final float SWEEP = 270f;   // hasta abajo a la derecha

    private final String label;
    private final String[] options;
    private final int max;
    private int value;
    private Listener listener;
    private boolean dragging;
    private float press;

    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int cacheKey = -1;

    /** Continuo: 0..max. */
    GlassDial(Context c, String label, int max) {
        this(c, label, max, null);
    }

    /** Por pasos, una opción por posición. */
    GlassDial(Context c, String label, String[] options) {
        this(c, label, options.length - 1, options);
    }

    private GlassDial(Context c, String label, int max, String[] options) {
        super(c);
        this.label = label;
        this.max = Math.max(1, max);
        this.options = options;
        edge.setStyle(Paint.Style.STROKE);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        arcP.setStyle(Paint.Style.STROKE);
        arcP.setStrokeCap(Paint.Cap.ROUND);
        big.setTextAlign(Paint.Align.CENTER);
        big.setColor(0xFFFFFFFF);
        big.setFontFeatureSettings("tnum");
        big.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        small.setTextAlign(Paint.Align.CENTER);
        small.setColor(0x99FFFFFF);
        setFocusable(true);
        setContentDescription(label);
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setValue(int v) {
        if (dragging) return;
        v = Math.max(0, Math.min(max, v));
        if (v != value) {
            value = v;
            invalidate();
        }
    }

    int value() {
        return value;
    }

    private String valueText() {
        if (options != null) return options[Math.max(0, Math.min(options.length - 1, value))];
        return String.valueOf(Math.round(value * 100f / max));
    }

    private float radius() {
        return Math.min(getWidth(), getHeight()) / 2f - Ui.dp(10);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float cx = w / 2f;
        float cy = h / 2f;
        float rad = radius();
        int key = (int) (rad * 10) ^ (Tint.version << 16);
        if (key != cacheKey) {
            cacheKey = key;
            body.setShader(new LinearGradient(0, cy - rad, 0, cy + rad, 0x2EFFFFFF, 0x0FFFFFFF, Shader.TileMode.CLAMP));
            edge.setShader(new LinearGradient(0, cy - rad, 0, cy + rad, 0x59FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP));
            // el arco recorre los colores elegidos en Ajustes › Color
            arcP.setShader(Tint.sweep(cx, cy, 0xF2, START));
            big.setTextSize(Ui.dp(options != null ? 20 : 26));
            small.setTextSize(Ui.dp(12));
        }
        // disco de vidrio
        c.drawCircle(cx, cy, rad, body);
        edge.setStrokeWidth(Math.max(1f, Ui.dp(1)));
        c.drawCircle(cx, cy, rad, edge);

        float ring = rad - Ui.dp(7);
        r.set(cx - ring, cy - ring, cx + ring, cy + ring);
        track.setStrokeWidth(Ui.dp(4));
        track.setColor(0x38FFFFFF);
        c.drawArc(r, START, SWEEP, false, track);

        float frac = value / (float) max;
        arcP.setStrokeWidth(Ui.dp(4 + 1 * press));
        if (frac > 0.001f) c.drawArc(r, START, SWEEP * frac, false, arcP);

        // bolita de luz en la punta del arco
        double a = Math.toRadians(START + SWEEP * frac);
        float bx = cx + (float) Math.cos(a) * ring;
        float by = cy + (float) Math.sin(a) * ring;
        int tint = Tint.at(frac);
        float gr = Ui.dp(11 + 5 * press);
        glow.setShader(new RadialGradient(bx, by, gr,
                new int[]{Ui.blend(tint, 0xFFFFFFFF, 0.7f), Ui.withAlpha(tint, 0xAA), Ui.withAlpha(tint, 0x2A), 0},
                new float[]{0f, 0.18f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(bx, by, gr, glow);
        core.setColor(Ui.blend(tint, 0xFFFFFFFF, 0.8f));
        c.drawCircle(bx, by, Ui.dp(4 + press), core);

        // valor y nombre
        Paint.FontMetrics fm = big.getFontMetrics();
        c.drawText(valueText(), cx, cy - (fm.ascent + fm.descent) / 2f - Ui.dp(5), big);
        c.drawText(label, cx, cy + Ui.dp(20), small);
    }

    // ------------------------------------------------------------ gestos

    /** Fracción 0..1 del punto tocado dentro del arco de 270°, sin saltar de un extremo al otro. */
    private float fracAt(float x, float y) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        double deg = Math.toDegrees(Math.atan2(y - cy, x - cx));
        double rel = (deg - START + 360.0) % 360.0;
        if (rel > SWEEP) {
            // está en el hueco de abajo: se queda en el extremo más cercano
            return rel < SWEEP + (360 - SWEEP) / 2.0 ? 1f : 0f;
        }
        return (float) (rel / SWEEP);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float d = (float) Math.hypot(e.getX() - cx, e.getY() - cy);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (d > radius() + Ui.dp(12)) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                press = 1f;
                move(e, false);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                move(e, false);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return false;
                dragging = false;
                press = 0f;
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    move(e, true);
                    performClick();
                }
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void move(MotionEvent e, boolean done) {
        int v = Math.round(fracAt(e.getX(), e.getY()) * max);
        boolean changed = v != value;
        value = v;
        if (changed) {
            int step = options != null ? 1 : Math.max(1, max / 15);
            if (options != null || v % step == 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        invalidate();
        if (listener != null && (changed || done)) listener.onChange(value, done);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    // ------------------------------------------------------------ accesibilidad

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setContentDescription(label + " " + valueText());
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0, max, value));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        int step = options != null ? 1 : Math.max(1, max / 10);
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            value = Math.max(0, Math.min(max,
                    value + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? step : -step)));
            invalidate();
            if (listener != null) listener.onChange(value, true);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }
}
