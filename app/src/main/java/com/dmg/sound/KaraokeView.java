package com.dmg.sound;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Letra estilo karaoke: la línea actual se llena de luz al ritmo de la voz, las demás se
 * desvanecen arriba y abajo. Toca una línea para saltar a ese momento; arrastra para leer.
 */
final class KaraokeView extends View {

    interface Seeker {
        void seekTo(long ms);
    }

    /** Se adelanta un poco para que la letra aparezca justo antes de cantarse. */
    private static final long LEAD_MS = 220;

    private final TextPaint base = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint lit = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint msg = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final GestureDetector taps;

    private List<Lyrics.Line> lines = new ArrayList<>();
    private boolean synced;
    private String message = "";
    private StaticLayout[] layouts = new StaticLayout[0];
    private StaticLayout[] litLayouts = new StaticLayout[0];
    private float[] tops = new float[0];
    private float total;
    private int layoutWidth;

    private LongSupplier position;
    private Seeker seeker;
    private Runnable onTap;
    private ValueAnimator clock;
    private float offset;       // centro de lo que se ve, en coordenadas de la lista
    private boolean offsetInit;
    private long manualUntil;
    private long syncOffset;
    private float lastY;
    private boolean dragging;
    private int current = -1;
    private float fraction;
    private float sizeDp = 26;     // tamaño de la letra
    private int topInset;          // hueco de las píldoras de arriba
    private int bottomInset;       // hueco de la fila de sincronía

    KaraokeView(Context c) {
        super(c);
        base.setTypeface(Typeface.DEFAULT_BOLD);
        base.setTextSize(Ui.dp(26));
        base.setColor(Ui.WHITE);
        lit.setTypeface(Typeface.DEFAULT_BOLD);
        lit.setTextSize(Ui.dp(26));
        msg.setTextSize(Ui.dp(16));
        msg.setColor(Ui.MUTED);
        msg.setTextAlign(Paint.Align.CENTER);
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (onTap != null) onTap.run();
                else tapAt(e.getY());
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                // mantener pulsado una línea: saltar a ese momento de la canción
                if (onTap != null && !dragging) tapAt(e.getY());
            }
        });
    }

    /** Tamaño de la letra, en dp. Más grande en pantalla completa. */
    void setTextSize(float dp) {
        if (Math.abs(dp - sizeDp) < 0.5f) return;
        sizeDp = dp;
        base.setTextSize(Ui.dp(dp));
        lit.setTextSize(Ui.dp(dp));
        layoutWidth = 0;
        buildLayouts();
        invalidate();
    }

    /** Huecos arriba y abajo para que la letra no quede debajo de las píldoras. */
    void setInsets(int top, int bottom) {
        topInset = top;
        bottomInset = bottom;
        invalidate();
    }

    /** Altura donde se centra la línea que suena. */
    private float midY() {
        return (getHeight() + topInset - bottomInset) / 2f;
    }

    /** Toque simple (pantalla completa); el salto a una línea pasa a mantener pulsado. */
    void setOnTap(Runnable r) {
        onTap = r;
    }

    void setSources(LongSupplier position, Seeker seeker) {
        this.position = position;
        this.seeker = seeker;
    }

    /** Ajuste fino de sincronía en ms: positivo = la letra sale antes. */
    void setSyncOffset(long ms) {
        syncOffset = ms;
        invalidate();
    }

    void setMessage(String m) {
        lines = new ArrayList<>();
        synced = false;
        message = m;
        layouts = new StaticLayout[0];
        current = -1;
        updateClock();
        invalidate();
    }

    void setResult(Lyrics.Result r) {
        if (r.lines.isEmpty()) {
            setMessage(r.message);
            return;
        }
        lines = r.lines;
        synced = r.synced;
        message = "";
        offsetInit = false;
        current = -1;
        layoutWidth = 0;
        buildLayouts();
        updateClock();
        invalidate();
    }

    // ------------------------------------------------------------ medidas

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        layoutWidth = 0;
        buildLayouts();
    }

    private void buildLayouts() {
        int w = getWidth() - 2 * Ui.dp(14);
        if (w <= 0 || lines.isEmpty() || w == layoutWidth) return;
        layoutWidth = w;
        layouts = new StaticLayout[lines.size()];
        litLayouts = new StaticLayout[lines.size()];
        tops = new float[lines.size()];
        float y = 0;
        float gap = Ui.dp((synced ? 20 : 12) * (sizeDp / 26f));
        for (int i = 0; i < lines.size(); i++) {
            String t = lines.get(i).text;
            if (t.isEmpty()) t = "♪";
            layouts[i] = StaticLayout.Builder.obtain(t, 0, t.length(), base, w)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(0f, 1.05f)
                    .build();
            litLayouts[i] = StaticLayout.Builder.obtain(t, 0, t.length(), lit, w)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(0f, 1.05f)
                    .build();
            tops[i] = y;
            y += layouts[i].getHeight() + gap;
        }
        total = y;
        if (!offsetInit) {
            offset = center(0);
            offsetInit = true;
        }
    }

    private float center(int i) {
        return tops[i] + layouts[i].getHeight() / 2f;
    }

    // ------------------------------------------------------------ reloj

    private void updateClock() {
        boolean run = synced && !lines.isEmpty() && isShown() && isAttachedToWindow();
        if (run && clock == null) {
            clock = ValueAnimator.ofFloat(0f, 1f);
            clock.setDuration(1000);
            clock.setRepeatCount(ValueAnimator.INFINITE);
            clock.setInterpolator(new LinearInterpolator());
            clock.addUpdateListener(a -> {
                step();
                invalidate();
            });
            clock.start();
        } else if (!run && clock != null) {
            clock.cancel();
            clock = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateClock();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (clock != null) {
            clock.cancel();
            clock = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        updateClock();
    }

    /** Calcula la línea actual, cuánto de ella ya se cantó y a dónde debe ir el desplazamiento. */
    private void step() {
        if (layouts.length == 0 || position == null) return;
        long now = position.getAsLong() + LEAD_MS + syncOffset;
        int idx = -1;
        int lo = 0;
        int hi = lines.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).ms <= now) {
                idx = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        current = idx;
        if (idx >= 0) {
            long start = lines.get(idx).ms;
            long end = idx + 1 < lines.size() ? lines.get(idx + 1).ms : start + 4000;
            // Una línea no tarda más de ~6 s en cantarse aunque haya un silencio largo después
            long len = Math.max(400, Math.min(end - start, 6000));
            fraction = Math.max(0f, Math.min(1f, (now - start) / (float) len));
        } else {
            fraction = 0f;
        }
        if (System.currentTimeMillis() > manualUntil && !dragging) {
            float target = center(Math.max(0, idx));
            offset += (target - offset) * 0.14f;
        }
    }

    // ------------------------------------------------------------ dibujo

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (layouts.length == 0) {
            if (!message.isEmpty()) {
                StaticLayout l = StaticLayout.Builder.obtain(message, 0, message.length(), msg,
                        Math.max(1, w - Ui.dp(48))).setAlignment(Layout.Alignment.ALIGN_CENTER).build();
                canvas.save();
                canvas.translate(Ui.dp(24), (h - l.getHeight()) / 2f);
                l.draw(canvas);
                canvas.restore();
            }
            return;
        }
        int accent = Theme.accent();
        lit.setColor(Ui.WHITE);
        lit.setShadowLayer(Ui.dp(14), 0, 0, accent);
        float pad = Ui.dp(14);

        for (int i = 0; i < layouts.length; i++) {
            StaticLayout l = layouts[i];
            float top = midY() - offset + tops[i];
            if (top > h || top + l.getHeight() < 0) continue;
            float mid = top + l.getHeight() / 2f;
            float dist = Math.abs(mid - midY()) / Math.max(1f, midY());
            boolean isCur = synced && i == current;
            float alpha = isCur ? 1f : Math.max(0.10f, (synced ? 0.55f : 0.85f) - dist * 0.55f);
            float scale = isCur ? 1f : 0.9f;

            canvas.save();
            canvas.translate(pad, top);
            canvas.scale(scale, scale, l.getWidth() / 2f, l.getHeight() / 2f);
            if (isCur) {
                base.setColor(0x66FFFFFF); // letra aún sin cantar: tenue
            } else {
                base.setColor(((int) (alpha * 255) << 24) | 0x00FFFFFF);
            }
            l.draw(canvas);
            if (isCur && fraction > 0f) {
                // Relleno de luz que avanza línea por línea, de izquierda a derecha
                StaticLayout ll = litLayouts[i];
                int n = l.getLineCount();
                float prog = fraction * n;
                for (int j = 0; j < n; j++) {
                    float f = Math.max(0f, Math.min(1f, prog - j));
                    if (f <= 0f) break;
                    float left = l.getLineLeft(j);
                    float right = left + (l.getLineRight(j) - left) * f;
                    canvas.save();
                    canvas.clipRect(left - Ui.dp(6), l.getLineTop(j) - Ui.dp(6),
                            right + (f >= 1f ? Ui.dp(6) : 0), l.getLineBottom(j) + Ui.dp(6));
                    ll.draw(canvas);
                    canvas.restore();
                }
            }
            canvas.restore();
        }
    }

    // ------------------------------------------------------------ toque

    private void tapAt(float y) {
        if (!synced || seeker == null || layouts.length == 0) return;
        float listY = y - midY() + offset;
        for (int i = 0; i < layouts.length; i++) {
            if (listY >= tops[i] - Ui.dp(8) && listY <= tops[i] + layouts[i].getHeight() + Ui.dp(8)) {
                long ms = Math.max(0, lines.get(i).ms - 50);
                manualUntil = 0;
                seeker.seekTo(ms);
                return;
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        taps.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                lastY = e.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dy = e.getY() - lastY;
                if (Math.abs(dy) > Ui.dp(3) || dragging) {
                    dragging = true;
                    lastY = e.getY();
                    offset = Math.max(0, Math.min(total, offset - dy));
                    manualUntil = System.currentTimeMillis() + 3500;
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }
}
