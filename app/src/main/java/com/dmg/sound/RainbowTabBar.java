package com.dmg.sound;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * Barra de menú minimalista de cristal: una pastilla grande y translúcida, con brillo en el borde
 * como el vidrio, y una burbuja de cristal que se desliza bajo la pestaña activa.
 * (Mantiene el nombre de clase anterior para no tocar el resto de la app.)
 */
final class RainbowTabBar extends View {

    interface Listener {
        void onTab(int index);
    }

    private final String[] labels;
    private final int[] icons;
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubble = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final Paint waveFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();
    private final Path clip = new Path();
    private Shader rainbow;
    private ValueAnimator clock;
    private float phase;
    private boolean attached;
    private ValueAnimator slide;
    private float indicatorX = -1f;
    private int selected;
    private boolean dragging;
    private float press;
    private Listener listener;

    RainbowTabBar(Context c, String[] labels, int[] icons) {
        super(c);
        this.labels = labels;
        this.icons = icons;

        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Ui.dp(1.2f));
        bubbleEdge.setStyle(Paint.Style.STROKE);
        bubbleEdge.setStrokeWidth(Ui.dp(1f));

        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Ui.dp(2));
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeWidth(Ui.dp(8));
        glow.setAlpha(40);

        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(Ui.dp(11.5f));
        labelPaint.setFakeBoldText(true);
    }

    void setListener(Listener l) {
        listener = l;
    }

    int getSelectedTab() {
        return selected;
    }

    /** Cambia de pestaña desde código; -1 deja la barra sin pestaña activa (por ejemplo en Ajustes). */
    void select(int index) {
        selected = index;
        if (index >= 0 && getWidth() > 0) animateTo(centerOf(index));
        invalidate();
    }

    /** Aplica en vivo un cambio de color del tema. */
    void refreshTheme() {
        buildShader();
        startClock();
        invalidate();
    }

    /** Degradado con los colores actuales del tema. */
    private void buildShader() {
        int w = getWidth();
        if (w <= 0) return;
        int[] flow = Theme.flow();
        int n = flow.length;
        int[] colors = new int[n + 1];
        System.arraycopy(flow, 0, colors, 0, n);
        colors[n] = flow[0];
        rainbow = new LinearGradient(0, 0, w, 0, colors, null, Shader.TileMode.REPEAT);
        rim.setShader(rainbow);
        waveFill.setShader(rainbow);
        glow.setShader(rainbow);
        bubbleEdge.setShader(rainbow);
    }

    private void startClock() {
        if (clock != null) clock.cancel();
        clock = null;
        // con una skin nueva la barra es una cápsula de vidrio quieta: sin animación (batería)
        if (!attached || Theme.speed <= 0.02f || !PlayerSkin.current().classic) {
            phase = 0f;
            return;
        }
        clock = ValueAnimator.ofFloat(0f, 1f);
        clock.setDuration((long) (3800f / Math.max(0.1f, Theme.speed)));
        clock.setRepeatCount(ValueAnimator.INFINITE);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        clock.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        startClock();
    }

    /** Con la app en segundo plano o la pantalla apagada se detiene la animación (batería). */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        attached = visibility == VISIBLE && isAttachedToWindow();
        if (attached) startClock();
        else if (clock != null) clock.cancel();
    }

    /** Margen libre alrededor de la barra, donde el borde de color se desvanece hacia afuera. */
    private float halo() {
        return Ui.dp(11);
    }

    private float pad() {
        return halo() + Ui.dp(5);
    }

    private float tabWidth() {
        return (getWidth() - 2 * pad()) / labels.length;
    }

    private float centerOf(int i) {
        return pad() + tabWidth() * (i + 0.5f);
    }

    private int nearest(float x) {
        if (!PlayerSkin.current().classic && getWidth() > 0) {
            // barra de vidrio: las pestañas tienen anchos distintos (la activa lleva su nombre)
            layoutSlots(getWidth(), activeF());
            for (int i = 0; i < labels.length; i++) {
                if (x < slotX[i] + slotW[i]) return i;
            }
            return labels.length - 1;
        }
        int i = (int) ((x - pad()) / tabWidth());
        return Math.max(0, Math.min(labels.length - 1, i));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        body.setShader(new LinearGradient(0, 0, 0, h, 0x40FFFFFF,
                0x1AFFFFFF, Shader.TileMode.CLAMP));
        sheen.setShader(new LinearGradient(0, 0, 0, h * 0.5f, 0x38FFFFFF, 0x00FFFFFF,
                Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(0, 0, w, h,
                new int[]{0xCCFFFFFF, 0x14FFFFFF, 0x59FFFFFF},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        buildShader();
        indicatorX = centerOf(Math.max(0, selected));
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        if (clock != null) clock.cancel();
        if (slide != null) slide.cancel();
        super.onDetachedFromWindow();
    }

    private void animateTo(final float x) {
        if (slide != null) slide.cancel();
        final float start = indicatorX < 0 ? x : indicatorX;
        slide = ValueAnimator.ofFloat(0f, 1f);
        slide.setDuration(380);
        slide.setInterpolator(new DecelerateInterpolator(2f));
        slide.addUpdateListener(a -> {
            indicatorX = start + (x - start) * (float) a.getAnimatedValue();
            invalidate();
        });
        slide.start();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                press = 1f;
                moveTarget = -1f;
                getParent().requestDisallowInterceptTouchEvent(true);
                pendingIdx = nearest(x);
                animateTo(centerOf(pendingIdx));
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging && !PlayerSkin.current().classic) {
                    // barra de vidrio: la burbuja salta suave a la pestaña bajo el dedo (tercios del ancho)
                    int idx = Math.max(0, Math.min(labels.length - 1, (int) (x / Math.max(1f, getWidth() / (float) labels.length))));
                    float target = centerOf(idx);
                    if (Math.abs(target - moveTarget) > 1f) {
                        moveTarget = target;
                        pendingIdx = idx;
                        animateTo(target);
                    }
                    return true;
                }
                if (dragging) {
                    if (slide != null) slide.cancel();
                    float half = tabWidth() / 2f;
                    indicatorX = Math.max(pad() + half, Math.min(getWidth() - pad() - half, x));
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    dragging = false;
                    press = 0f;
                    int idx = e.getActionMasked() == MotionEvent.ACTION_UP
                            ? (PlayerSkin.current().classic ? nearest(indicatorX) : pendingIdx) : selected;
                    animateTo(centerOf(Math.max(0, idx)));
                    if (idx != selected) {
                        selected = idx;
                        if (listener != null) listener.onTab(idx);
                    }
                    invalidate();
                }
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    /** Ondas de agua de arcoíris que fluyen dentro de la barra (tres capas a distinto ritmo). */
    private void drawWaves(Canvas canvas, int w, float r) {
        float left = halo();
        float right = w - halo();
        float top = halo();
        float bottom = getHeight() - halo();
        float bh = bottom - top;
        clip.reset();
        clip.addRoundRect(left, top, right, bottom, r, r, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        double twoPi = Math.PI * 2;
        int[] alphas = {80, 56, 40};
        float[] levels = {0.40f, 0.52f, 0.64f};
        float[] amps = {0.14f, 0.11f, 0.09f};
        float[] waves = {1.1f, 1.7f, 2.4f};
        int[] dirs = {1, -1, 2};
        float step = Ui.dp(5);
        for (int k = 0; k < 3; k++) {
            wavePath.reset();
            float y0 = top + bh * levels[k];
            float amp = bh * amps[k];
            double ph = twoPi * phase * dirs[k];
            wavePath.moveTo(left, bottom);
            for (float x = left; x <= right + step; x += step) {
                double t = (x - left) / (right - left) * twoPi * waves[k];
                wavePath.lineTo(x, y0 + (float) (amp * Math.sin(t + ph)));
            }
            wavePath.lineTo(right + step, bottom);
            wavePath.close();
            waveFill.setAlpha(alphas[k]);
            canvas.drawPath(wavePath, waveFill);
        }
        canvas.restore();
    }

    private final Paint pillEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int pillH = -1;
    private int pillVer = -1;

    private float moveTarget = -1f;
    private int pendingIdx;
    private int tintVer = -1;

    /** Avisa de la forma exacta del vidrio (cápsula + burbuja) para recortar el ecualizador detrás. */
    interface GlassListener {
        void onGlass(float left, float top, float right, float bottom, float radius,
                     float knobX, float knobY, float knobR);
    }

    private GlassListener glassListener;
    private final float[] lastGlass = new float[8];

    void setGlassListener(GlassListener l) {
        glassListener = l;
        java.util.Arrays.fill(lastGlass, Float.NaN);
        invalidate();
    }

    private void reportGlass(float l, float t, float r, float b, float rad, float kx, float ky, float kr) {
        if (glassListener == null) return;
        float[] v = {l, t, r, b, rad, kx, ky, kr};
        boolean same = true;
        for (int i = 0; i < v.length; i++) {
            if (Math.abs(v[i] - lastGlass[i]) > 0.5f) {
                same = false;
                break;
            }
        }
        if (same) return;
        System.arraycopy(v, 0, lastGlass, 0, v.length);
        glassListener.onGlass(l, t, r, b, rad, kx, ky, kr);
    }
    private final float[] slotX = new float[8];
    private final float[] slotW = new float[8];

    /** Pestaña activa en fracción (0..n−1), o −1 si no hay ninguna (p. ej. en «Suena»). */
    private float activeF() {
        if (selected < 0 && !dragging) return -1f;
        float tw = tabWidth();
        float f = (indicatorX - pad() - tw / 2f) / tw;
        return Math.max(0f, Math.min(labels.length - 1, f));
    }

    private float slotBase() {
        return Ui.dp(58);
    }

    /**
     * Reparto de la barra de vidrio: cada pestaña ocupa un hueco para su icono; la activa se ensancha
     * para mostrar su nombre al lado de la burbuja (como el interruptor «Light» de la referencia).
     * Con f fraccionario el ensanche se reparte entre las dos vecinas: la animación es continua.
     */
    private void layoutSlots(int w, float f) {
        float total = 0f;
        for (int i = 0; i < labels.length; i++) {
            float act = f < 0 ? 0f : Math.max(0f, 1f - Math.abs(f - i));
            float extra = Ui.dp(6) + pillLabel.measureText(labels[i]) + Ui.dp(22);
            slotW[i] = slotBase() + extra * act;
            total += slotW[i];
        }
        float x = (w - total) / 2f;
        for (int i = 0; i < labels.length; i++) {
            slotX[i] = x;
            x += slotW[i];
        }
    }

    /**
     * Barra inferior de vidrio esmerilado (v9.5, como el interruptor «Light» de la referencia): cápsula
     * translúcida y, en la pestaña activa, una burbuja de vidrio más alta que la cápsula con el icono
     * encendido y el nombre al lado. Las demás pestañas muestran solo su icono. La burbuja se desliza.
     */
    private void drawPill(Canvas canvas, int w, int h) {
        if (pillH != h || pillVer != PlayerSkin.version || tintVer != Tint.version) {
            pillH = h;
            pillVer = PlayerSkin.version;
            tintVer = Tint.version;
            pillLabel.setTextSize(Ui.dp(16));
            pillLabel.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));
            pillLabel.setTextAlign(Paint.Align.LEFT);
        }
        float cy = h / 2f;
        float capH = Ui.dp(54);
        float f = activeF();
        layoutSlots(w, f);
        // la cápsula abraza su contenido y se estira con suavidad cuando la pestaña activa cambia
        float inset = halo();
        float left = Math.max(inset, slotX[0] - Ui.dp(8));
        float right = Math.min(w - inset, slotX[labels.length - 1] + slotW[labels.length - 1] + Ui.dp(8));
        rect.set(left, cy - capH / 2f, right, cy + capH / 2f);
        float r = capH / 2f;
        // sombra, base oscura y vidrio esmerilado
        pillFill.setShader(null);
        pillFill.setStyle(Paint.Style.FILL);
        pillFill.setColor(0x33000000);
        canvas.drawRoundRect(rect.left, rect.top + Ui.dp(3), rect.right, rect.bottom + Ui.dp(3), r, r, pillFill);
        // vidrio claro, sin fondo negro: se ve el fondo del tema a través
        pillFill.setColor(0x26000000);
        canvas.drawRoundRect(rect, r, r, pillFill);
        pillFill.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, 0x33FFFFFF, 0x12FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, pillFill);
        pillFill.setShader(null);
        pillEdge.setStyle(Paint.Style.STROKE);
        pillEdge.setStrokeWidth(Math.max(1f, Ui.dp(1)));
        pillEdge.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, 0x73FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, pillEdge);
        // tinte de Ajustes › Color: un velo y el borde con los colores elegidos
        pillFill.setShader(Tint.across(rect.left, rect.right, 0x2E));
        canvas.drawRoundRect(rect, r, r, pillFill);
        pillFill.setShader(null);
        pillEdge.setShader(Tint.across(rect.left, rect.right, 0xA6));
        canvas.drawRoundRect(rect, r, r, pillEdge);
        pillEdge.setShader(null);

        float iconS = Ui.dp(22);
        // burbuja de vidrio sobre la pestaña activa
        if (f >= 0f) {
            int i0 = (int) Math.floor(f);
            int i1 = Math.min(labels.length - 1, i0 + 1);
            float t = f - i0;
            float c0 = slotX[i0] + slotBase() / 2f;
            float c1 = slotX[i1] + slotBase() / 2f;
            float kx = c0 + (c1 - c0) * t;
            float kr = Ui.dp(32) + press * Ui.dp(2);
            drawGlassKnob(canvas, kx, cy, kr);
            reportGlass(rect.left, rect.top, rect.right, rect.bottom, r, kx, cy, kr);
        } else {
            reportGlass(rect.left, rect.top, rect.right, rect.bottom, r, 0, 0, 0);
        }
        Paint.FontMetrics fm = pillLabel.getFontMetrics();
        float base = cy - (fm.ascent + fm.descent) / 2f;
        for (int i = 0; i < labels.length; i++) {
            float act = f < 0 ? 0f : Math.max(0f, 1f - Math.abs(f - i));
            float ix = slotX[i] + slotBase() / 2f;
            // el icono y el nombre activos toman el color del tema en ese punto de la barra
            int tc = Ui.blend(0xFFFFFFFF, Tint.at((ix - rect.left) / Math.max(1f, rect.width())), 0.55f);
            iconPaint.setColor(Ui.blend(0x99FFFFFF, tc, act));
            Icons.draw(canvas, icons[i], ix, cy, iconS, iconPaint);
            if (act > 0.02f) {
                pillLabel.setColor(Ui.withAlpha(tc, (int) (0xF2 * act)));
                canvas.drawText(labels[i], slotX[i] + slotBase() + Ui.dp(4), base, pillLabel);
            }
        }
    }

    private final Paint knobP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF knobR = new RectF();

    /** Burbuja de vidrio: cuerpo translúcido, borde con dos brillos opuestos y refracción abajo. */
    private void drawGlassKnob(Canvas c, float x, float y, float rad) {
        knobP.setStyle(Paint.Style.FILL);
        knobP.setShader(new android.graphics.RadialGradient(x, y + Ui.dp(5), rad * 1.25f,
                new int[]{0x66000000, 0x00000000}, new float[]{0.7f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y + Ui.dp(5), rad * 1.25f, knobP);
        knobP.setShader(new android.graphics.RadialGradient(x - rad * 0.2f, y - rad * 0.35f, rad * 1.2f,
                new int[]{0x4DFFFFFF, 0x1AFFFFFF, 0x2EFFFFFF}, new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, rad, knobP);
        // brillo detrás del icono, con el color del tema en ese punto de la barra
        int kc = Tint.at(rect.width() > 0 ? (x - rect.left) / rect.width() : 0.5f);
        knobP.setShader(new android.graphics.RadialGradient(x, y, rad * 0.9f,
                new int[]{Ui.withAlpha(kc, 0x59), Ui.withAlpha(kc, 0x1A), 0x00FFFFFF},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, rad * 0.9f, knobP);
        // borde: brillos arriba a la izquierda y abajo a la derecha
        knobP.setStyle(Paint.Style.STROKE);
        knobP.setStrokeWidth(Math.max(1f, Ui.dp(1.4f)));
        android.graphics.SweepGradient sw = new android.graphics.SweepGradient(x, y,
                new int[]{0xE6FFFFFF, 0x33FFFFFF, 0xE6FFFFFF, 0x33FFFFFF, 0xE6FFFFFF},
                new float[]{0f, 0.25f, 0.5f, 0.75f, 1f});
        android.graphics.Matrix mm = new android.graphics.Matrix();
        mm.setRotate(45f, x, y);
        sw.setLocalMatrix(mm);
        knobP.setShader(sw);
        c.drawCircle(x, y, rad - knobP.getStrokeWidth() / 2f, knobP);
        knobP.setShader(null);
        // aro del color del tema justo por fuera del borde de vidrio
        knobP.setStrokeWidth(Math.max(1f, Ui.dp(1.6f)));
        knobP.setColor(Ui.withAlpha(kc, 0x99));
        c.drawCircle(x, y, rad + Ui.dp(1.6f), knobP);
        // refracción: media luna clara abajo a la derecha
        knobP.setStrokeWidth(Ui.dp(3));
        knobP.setStrokeCap(Paint.Cap.ROUND);
        knobP.setColor(0x4DFFFFFF);
        float in = Ui.dp(4.5f);
        knobR.set(x - rad + in, y - rad + in, x + rad - in, y + rad - in);
        c.drawArc(knobR, 15f, 70f, false, knobP);
        knobP.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w == 0) return;
        if (!PlayerSkin.current().classic) {
            drawPill(canvas, w, h);
            return;
        }

        // Cuerpo de cristal
        float inset = halo();
        rect.set(inset, inset, w - inset, h - inset);
        float r = Ui.dp(22);
        canvas.drawRoundRect(rect, r, r, body);
        rect.inset(Ui.dp(1), Ui.dp(1));
        canvas.drawRoundRect(rect, r, r, sheen);
        rect.set(inset, inset, w - inset, h - inset);
        canvas.drawRoundRect(rect, r, r, edge);
        if (rainbow != null) {
            matrix.setTranslate(phase * w, 0);
            rainbow.setLocalMatrix(matrix);
            drawWaves(canvas, w, r);
            // Degradé hacia afuera: anillos que se ensanchan y se desvanecen
            int steps = 8;
            float gap = halo() / steps;
            glow.setStrokeWidth(gap * 1.5f);
            for (int i = steps; i >= 1; i--) {
                float f = 1f - (i - 1f) / steps;
                glow.setAlpha((int) (120 * f * f));
                float g = i * gap - gap / 2f;
                canvas.drawRoundRect(rect.left - g, rect.top - g, rect.right + g, rect.bottom + g,
                        r + g, r + g, glow);
            }
            canvas.drawRoundRect(rect, r, r, rim);
        }

        // Burbuja de cristal bajo la pestaña activa
        float tabW = tabWidth();
        float indW = tabW * 0.92f + press * Ui.dp(4);
        float indH = h - 2 * pad() + press * Ui.dp(2);
        if (selected >= 0) {
            rect.set(indicatorX - indW / 2f, (h - indH) / 2f, indicatorX + indW / 2f,
                    (h + indH) / 2f);
            float ir = Ui.dp(16);
            bubble.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    Ui.withAlpha(0xFFFFFFFF, 0x52), Ui.withAlpha(Theme.accent(), 0x30),
                    Shader.TileMode.CLAMP));
            canvas.drawRoundRect(rect, ir, ir, bubble);
            bubbleEdge.setStrokeWidth(Ui.dp(1.6f));
            canvas.drawRoundRect(rect, ir, ir, bubbleEdge);
        }

        // Iconos y nombres
        for (int i = 0; i < labels.length; i++) {
            float cx = centerOf(i);
            float near = selected < 0 ? 0f : Math.max(0f, 1f - Math.abs(indicatorX - cx) / tabW);
            int color = Ui.blend(0x99FFFFFF, 0xFFFFFFFF, near);
            iconPaint.setColor(color);
            Icons.draw(canvas, icons[i], cx, h * 0.40f, Ui.dp(28), iconPaint);
            labelPaint.setColor(color);
            canvas.drawText(labels[i], cx, h * 0.78f, labelPaint);
        }
    }
}
