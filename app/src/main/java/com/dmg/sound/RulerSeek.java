package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Barra de progreso tipo regla. El cabezal queda fijo en el centro, donde va sonando la canción, y la
 * regla del tiempo se desliza por debajo al ritmo de la música. El cabezal es una bolita de luz apoyada
 * encima de la línea, en su valle, que brilla más con la música (nivel real de salida y golpes de
 * graves); la línea conserva su forma. Arriba, el tiempo en cifras grandes.
 * Se arrastra la regla con el dedo (con inercia al soltar) y suena un «clic» háptico cada 10 s.
 * Tocar una marca salta a ese momento. Accesible con TalkBack (±10 s y posición exacta).
 */
final class RulerSeek extends View {

    interface Listener {
        void onScrubStart();

        void onSeek(long ms);

        /** El gesto se canceló sin mover la regla: no hay que buscar nada. */
        void onScrubCancel();
    }

    private static final long MINOR_MS = 2_000;
    private static final long MID_MS = 10_000;
    private static final long LABEL_MS = 30_000;
    private static final float TAU_MS = 325f;
    private static final long GLIDE_MS = 260;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pastLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Matrix m = new Matrix();

    private int accent;
    private int skinVersion = -1;
    private int shaderW = -1;
    private RadialGradient glowShader;
    private RadialGradient haloShader;

    /** Energía de la música 0..1 (nivel de salida y golpes de graves), suavizada: enciende el punto de luz. */
    private float energy;
    private float bassMax = 0.05f;

    private long durMs;
    private long basePos;
    private long baseAt;
    private boolean playing;
    private float speed = 1f;

    private boolean dragging;
    private boolean flinging;
    private boolean moved;
    private long targetMs;
    private long startMs;
    private float downX;
    private float lastX;
    private float flingV;
    private long flingAt;
    private long flingFrom;
    private long lastTickMark = Long.MIN_VALUE;
    private long lastHaptic;
    private long glideFrom;
    private long glideTo;
    private long glideAt;
    private float press;          // 0..1 brillo al tocar
    private long lastA11ySec = -1;
    private VelocityTracker vt;
    private Listener listener;

    private final Runnable frame = this::onFrame;
    private boolean scheduled;

    RulerSeek(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(2));
        line.setStrokeCap(Paint.Cap.ROUND);
        pastLine.setStyle(Paint.Style.STROKE);
        pastLine.setStrokeWidth(Ui.dp(2));
        pastLine.setStrokeCap(Paint.Cap.ROUND);
        tick.setStrokeCap(Paint.Cap.ROUND);
        labelP.setTextAlign(Paint.Align.CENTER);
        labelP.setTextSize(Ui.dp(11));
        labelP.setFontFeatureSettings("tnum");
        big.setTextAlign(Paint.Align.CENTER);
        big.setTextSize(Ui.dp(40));
        big.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        big.setFontFeatureSettings("tnum");
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(Ui.dp(12));
        small.setFontFeatureSettings("tnum");
        core.setStyle(Paint.Style.FILL);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    void setListener(Listener l) {
        listener = l;
    }

    /** Estado del reproductor (en cada sondeo). */
    void setTimeline(long posMs, long durationMs, boolean isPlaying, float playSpeed) {
        long now = SystemClock.uptimeMillis();
        if (!dragging && !flinging && glideAt == 0) {
            long shown = SeekMath.estimate(basePos, baseAt, now, playing, speed, durMs);
            if (Math.abs(shown - posMs) > 1500 && durationMs == durMs && durMs > 0) glideTo(shown, posMs, now);
        }
        durMs = Math.max(0, durationMs);
        basePos = posMs;
        baseAt = now;
        playing = isPlaying;
        speed = playSpeed > 0f ? playSpeed : 1f;
        updateA11y();
        schedule();
    }

    private void glideTo(long from, long to, long now) {
        glideFrom = from;
        glideTo = to;
        glideAt = now;
    }

    private long shownMs(long now) {
        if (dragging || flinging) return targetMs;
        long est = SeekMath.estimate(basePos, baseAt, now, playing, speed, durMs);
        if (glideAt > 0) {
            float t = (now - glideAt) / (float) GLIDE_MS;
            if (t >= 1f) {
                glideAt = 0;
            } else {
                long to = Math.abs(glideTo - est) < 2000 ? est : glideTo;
                return glideFrom + Math.round((to - glideFrom) * SeekMath.easeOut(t));
            }
        }
        return est;
    }

    // ------------------------------------------------------------------ ritmo

    private float pxPerSec() {
        return Ui.dp(5);
    }

    private void schedule() {
        if (scheduled || !isAttachedToWindow()) return;
        scheduled = true;
        postOnAnimation(frame);
    }

    private void onFrame() {
        scheduled = false;
        long now = SystemClock.uptimeMillis();
        if (flinging) stepFling(now);
        updateEnergy();
        boolean pressAnim = (dragging || flinging) ? press < 1f : press > 0f;
        if (pressAnim) press = Math.max(0f, Math.min(1f, press + ((dragging || flinging) ? 0.12f : -0.08f)));
        invalidate();
        if (!isShown()) return;
        if (dragging || flinging || glideAt > 0 || pressAnim) {
            scheduled = true;
            postOnAnimation(frame);
        } else if (playing || energy > 0.01f) {
            // el punto de luz late con la música: ~30 fotogramas por segundo mientras suena
            scheduled = true;
            postOnAnimationDelayed(frame, 33);
        }
    }

    /**
     * Nivel real de la música: RMS de salida del DSP (−32 a −6 dBFS → 0..1) y golpes de graves del
     * espectro (normalizados a su máximo reciente). Sube rápido y baja despacio, como un LED.
     */
    private void updateEnergy() {
        float target = 0f;
        if (playing) {
            long wall = System.currentTimeMillis();
            if (wall - Meters.updated < 300) target = Math.max(0f, Math.min(1f, (Meters.outRmsDb + 32f) / 26f));
            if (wall - Spectrum.lastUpdate < 250) {
                float b = 0f;
                for (int i = 0; i < 6; i++) b += Spectrum.levels[i];
                b /= 6f;
                bassMax = Math.max(b, bassMax * 0.995f);
                float bn = Math.min(1f, b / (bassMax + 0.04f));
                target = Math.max(target * 0.75f, bn);
            }
        }
        energy += (target - energy) * (target > energy ? 0.55f : 0.12f);
        if (energy < 0.001f) energy = 0f;
    }

    private void stepFling(long now) {
        float el = now - flingAt;
        float off = SeekMath.flingOffset(flingV, TAU_MS, el);
        targetMs = SeekMath.dragRuler(flingFrom, off, pxPerSec(), durMs);
        tickHaptic(targetMs);
        boolean atEdge = targetMs <= 0 || targetMs >= durMs;
        if (Math.abs(flingV) * Math.exp(-el / TAU_MS) < Ui.dp(20) || atEdge) {
            flinging = false;
            commit();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        schedule();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        scheduled = false;
        if (vt != null) {
            vt.recycle();
            vt = null;
        }
        if (dragging || flinging) {
            // se fue de la pantalla a mitad de un gesto: se aplica donde quedó
            dragging = false;
            flinging = false;
            commit();
        }
        super.onDetachedFromWindow();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) schedule();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), wSpec), Ui.dp(150));
    }

    // ------------------------------------------------------------------ geometría

    private float lineY() {
        return Ui.dp(104);
    }

    private void ensurePaints() {
        PlayerSkin s = PlayerSkin.current();
        int a = s.ruler();
        if (a == accent && PlayerSkin.version == skinVersion && shaderW == getWidth()) return;
        accent = a;
        skinVersion = PlayerSkin.version;
        shaderW = getWidth();
        float w = getWidth();
        float fade = Ui.dp(36) / Math.max(1f, w);
        // la línea se desvanece en los bordes; lo ya escuchado (izquierda) queda más apagado
        line.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{0x00000000, accent, accent, 0x00000000}, new float[]{0f, fade, 1f - fade, 1f},
                Shader.TileMode.CLAMP));
        pastLine.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{Ui.withAlpha(accent, 0), Ui.withAlpha(accent, 0x59), Ui.withAlpha(accent, 0xCC), Ui.withAlpha(accent, 0xCC)},
                new float[]{0f, fade * 2, 0.5f, 1f}, Shader.TileMode.CLAMP));
        glowShader = new RadialGradient(0, 0, Ui.dp(64),
                new int[]{Ui.withAlpha(accent, 0x70), Ui.withAlpha(accent, 0x22), 0}, new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP);
        glow.setShader(glowShader);
        // halo del punto de luz: centro casi blanco que se tiñe del color de la regla hacia afuera
        haloShader = new RadialGradient(0, 0, Ui.dp(36),
                new int[]{Ui.blend(accent, 0xFFFFFFFF, 0.55f), Ui.withAlpha(accent, 0xAA), Ui.withAlpha(accent, 0x2A), 0},
                new float[]{0f, 0.16f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        halo.setShader(haloShader);
        core.setColor(Ui.blend(accent, 0xFFFFFFFF, 0.7f));
        big.setColor(accent);
    }

    // ------------------------------------------------------------------ dibujo

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        if (w <= 0) return;
        ensurePaints();
        long now = SystemClock.uptimeMillis();
        long pos = shownMs(now);
        float cx = w / 2f;
        float ly = lineY();
        float pps = pxPerSec();
        float depth = Ui.dp(9 + 3 * press);
        float sigma = Ui.dp(26);

        float e = energy;

        // brillo bajo el valle
        m.setScale(1.25f, 0.62f);
        m.postTranslate(cx, ly + depth);
        glowShader.setLocalMatrix(m);
        glow.setAlpha((int) Math.min(255f, 130 + 70 * e + 55 * press));
        c.drawOval(cx - Ui.dp(80), ly + depth - Ui.dp(40), cx + Ui.dp(80), ly + depth + Ui.dp(40), glow);

        // línea con valle: solo entre el inicio y el final de la canción
        float x0 = Math.max(0f, SeekMath.rulerX(0, pos, cx, pps));
        float x1 = durMs > 0 ? Math.min(w, SeekMath.rulerX(durMs, pos, cx, pps)) : w;
        float step = Ui.dp(2);
        // la línea conserva su forma (sin vibrar): la música solo enciende la bolita
        if (x0 < cx) {
            path.reset();
            path.moveTo(x0, ly + SeekMath.dip(x0, cx, depth, sigma));
            for (float x = x0 + step; x < cx; x += step) path.lineTo(x, ly + SeekMath.dip(x, cx, depth, sigma));
            path.lineTo(cx, ly + depth);
            c.drawPath(path, pastLine);
        }
        if (x1 > cx) {
            path.reset();
            path.moveTo(cx, ly + depth);
            for (float x = cx + step; x < x1; x += step) path.lineTo(x, ly + SeekMath.dip(x, cx, depth, sigma));
            path.lineTo(x1, ly + SeekMath.dip(x1, cx, depth, sigma));
            c.drawPath(path, line);
        }

        // marcas de tiempo: cada 2 s, más altas cada 10 s y con número cada 30 s
        long t0 = Math.max(0, SeekMath.firstTick(pos, cx, pps, MINOR_MS));
        float ty = ly + Ui.dp(16);
        for (long t = t0; ; t += MINOR_MS) {
            if (durMs > 0 && t > durMs) break;
            float x = SeekMath.rulerX(t, pos, cx, pps);
            if (x > w) break;
            if (x < 0) continue;
            boolean mid = t % MID_MS == 0;
            boolean lab = t % LABEL_MS == 0;
            float near = Math.max(0f, 1f - Math.abs(x - cx) / Ui.dp(70));
            float edge = Math.min(1f, Math.min(x, w - x) / Ui.dp(36));
            int base = lab ? 0x99 : (mid ? 0x70 : 0x40);
            tick.setColor(Ui.blend(Ui.withAlpha(0xFFFFFFFF, (int) (base * edge)), Ui.withAlpha(accent, (int) (0xE6 * edge)), near));
            tick.setStrokeWidth(Ui.dp(lab ? 1.6f : 1.1f));
            float th = Ui.dp(lab ? 13 : (mid ? 10 : 6));
            c.drawLine(x, ty, x, ty + th, tick);
            if (lab) {
                labelP.setColor(Ui.withAlpha(0xFFFFFFFF, (int) (0x88 * edge)));
                c.drawText(SeekMath.fmt(t), x, ty + th + Ui.dp(15), labelP);
            }
        }

        // cabezal: una bolita de luz apoyada encima de la línea, en el valle; brilla más con la música
        float br = Ui.dp(5.5f) + Ui.dp(1.5f) * press;
        float by = ly + depth - br - Ui.dp(1.5f);
        float hr = Ui.dp(12) + Ui.dp(18) * e + Ui.dp(6) * press;
        m.setScale(hr / Ui.dp(36), hr / Ui.dp(36));
        m.postTranslate(cx, by);
        haloShader.setLocalMatrix(m);
        halo.setAlpha((int) Math.min(255f, 90 + 165 * e + 60 * press));
        c.drawCircle(cx, by, hr, halo);
        core.setColor(Ui.blend(accent, 0xFFFFFFFF, 0.35f + 0.45f * e));
        c.drawCircle(cx, by, br, core);
        core.setColor(0xCCFFFFFF);
        c.drawCircle(cx - br * 0.3f, by - br * 0.3f, br * 0.35f, core);

        // tiempo grande arriba; debajo, la diferencia al arrastrar o el total
        big.setAlpha(255);
        c.drawText(SeekMath.fmt(pos), cx, Ui.dp(42), big);
        String sub;
        if (dragging || flinging) {
            sub = SeekMath.delta(pos - startMs);
            small.setColor(Ui.withAlpha(accent, 0xDD));
        } else {
            sub = durMs > 0 ? "de " + SeekMath.fmt(durMs) + "  ·  −" + SeekMath.fmt(durMs - pos) : "";
            small.setColor(0x80FFFFFF);
        }
        c.drawText(sub, cx, Ui.dp(60), small);
    }

    // ------------------------------------------------------------------ toque

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (durMs <= 0) return false;
        long now = SystemClock.uptimeMillis();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                if (vt == null) vt = VelocityTracker.obtain();
                vt.clear();
                vt.addMovement(e);
                long cur = shownMs(now);
                if (!flinging) startMs = cur;
                flinging = false;
                glideAt = 0;
                dragging = true;
                moved = false;
                targetMs = cur;
                downX = e.getX();
                lastX = downX;
                lastTickMark = Math.floorDiv(targetMs, MID_MS);
                if (listener != null) listener.onScrubStart();
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                schedule();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging || vt == null) return true;
                vt.addMovement(e);
                if (Math.abs(e.getX() - downX) > Ui.dp(6)) moved = true;
                if (moved) {
                    targetMs = SeekMath.dragRuler(targetMs, e.getX() - lastX, pxPerSec(), durMs);
                    tickHaptic(targetMs);
                }
                lastX = e.getX();
                schedule();
                return true;
            case MotionEvent.ACTION_UP: {
                if (!dragging || vt == null) return true;
                vt.addMovement(e);
                vt.computeCurrentVelocity(1000);
                float v = vt.getXVelocity();
                dragging = false;
                if (!moved) {
                    // toque: salta al instante bajo el dedo
                    long t = SeekMath.rulerTime(e.getX(), startMs, getWidth() / 2f, pxPerSec());
                    targetMs = Math.max(0, Math.min(durMs, t));
                    glideTo(startMs, targetMs, now);
                    commit();
                } else if (Math.abs(v) > Ui.dp(300)) {
                    flinging = true;
                    flingV = v;
                    flingAt = now;
                    flingFrom = targetMs;
                } else {
                    commit();
                }
                performClick();
                schedule();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return true;
                dragging = false;
                flinging = false;
                if (moved) commit();
                else if (listener != null) listener.onScrubCancel();
                schedule();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void tickHaptic(long t) {
        long mark = Math.floorDiv(t, MID_MS);
        if (mark != lastTickMark) {
            lastTickMark = mark;
            long now = SystemClock.uptimeMillis();
            if (now - lastHaptic > 35) {
                lastHaptic = now;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void commit() {
        basePos = targetMs;
        baseAt = SystemClock.uptimeMillis();
        if (listener != null) listener.onSeek(targetMs);
        updateA11y();
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    // ------------------------------------------------------------------ accesibilidad

    private long nowPos() {
        return SeekMath.estimate(basePos, baseAt, SystemClock.uptimeMillis(), playing, speed, durMs);
    }

    private void updateA11y() {
        long s = nowPos() / 1000;
        if (s == lastA11ySec) return;
        lastA11ySec = s;
        setContentDescription("Posición " + SeekMath.fmt(s * 1000) + " de " + SeekMath.fmt(durMs));
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,
                0f, durMs / 1000f, nowPos() / 1000f));
        if (durMs > 0) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (durMs > 0) {
            long cur = nowPos();
            long to = -1;
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) to = Math.min(durMs, cur + 10_000);
            else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) to = Math.max(0, cur - 10_000);
            else if (action == android.R.id.accessibilityActionSetProgress && args != null) {
                to = (long) (args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, cur / 1000f) * 1000);
            }
            if (to >= 0) {
                targetMs = Math.max(0, Math.min(durMs, to));
                commit();
                invalidate();
                return true;
            }
        }
        return super.performAccessibilityAction(action, args);
    }
}
