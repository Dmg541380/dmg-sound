package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.widget.FrameLayout;

/**
 * Contenedor que dibuja detrás de su contenido barras de audio que suben desde abajo con la
 * música, con el degradé de arcoíris del tema fluyendo y difuminadas hacia los dos lados.
 * Lee el espectro que ya calcula el motor (sin permisos) y solo anima mientras suena.
 */
final class EqBarsFrame extends FrameLayout implements Choreographer.FrameCallback {

    private static final int BARS = 22;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Matrix matrix = new Matrix();
    private final float[] level = new float[BARS];
    private Shader rainbow;
    private boolean running;
    private boolean playing;
    private float phase;
    private int[] skinBars;
    private boolean segmented;
    private boolean fadeEdges = true;

    EqBarsFrame(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    /** Colores de abajo hacia arriba (null = degradé del tema), bloques tipo Winamp y bordes. */
    void setStyle(int[] colors, boolean blocks, boolean fade) {
        skinBars = colors;
        segmented = blocks;
        fadeEdges = fade;
        onSizeChanged(getWidth(), getHeight(), 0, 0);
        invalidate();
    }

    void setPlaying(boolean on) {
        playing = on;
        if (on) start();
    }

    private void start() {
        if (running || !isAttachedToWindow()) return;
        running = true;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        int[] flow = Theme.flow();
        int n = flow.length;
        int[] colors = new int[n + 1];
        System.arraycopy(flow, 0, colors, 0, n);
        colors[n] = flow[0];
        if (skinBars != null && h > 0) {
            int[] c = skinBars.length == 1 ? new int[]{skinBars[0], skinBars[0]} : skinBars;
            rainbow = new LinearGradient(0, h, 0, 0, c, null, Shader.TileMode.CLAMP);
        } else {
            rainbow = new LinearGradient(0, 0, w, 0, colors, null, Shader.TileMode.REPEAT);
        }
        paint.setShader(rainbow);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (playing) start();
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!running) return;
        boolean live = playing && System.currentTimeMillis() - Spectrum.lastUpdate < 250;
        float sum = 0f;
        for (int i = 0; i < BARS; i++) {
            int band = Math.min(Spectrum.BANDS - 1, i * Spectrum.BANDS / BARS);
            float target = live ? Math.min(1f, Spectrum.levels[band] * 1.3f) : 0f;
            level[i] += (target - level[i]) * (target > level[i] ? 0.55f : 0.13f);
            sum += level[i];
        }
        float speed = Math.max(0f, Theme.speed);
        phase = (frameTimeNanos / 1_000_000_000f * speed / 3.8f) % 1f;
        invalidate();
        if (!playing && sum < 0.02f) {
            running = false;
            return;
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w > 0 && rainbow != null) {
            if (skinBars == null) {
                matrix.setTranslate(phase * w, 0);
                rainbow.setLocalMatrix(matrix);
            }
            float slot = w / BARS;
            float bw = slot * 0.58f;
            for (int i = 0; i < BARS; i++) {
                float cx = (i + 0.5f) * slot;
                // Difuminado hacia los dos lados: transparentes en las orillas, visibles al centro
                float edge = Math.min(cx, w - cx) / (w * 0.5f);
                float fade = Math.min(1f, edge * 1.9f);
                float bh = Ui.dp(3) + (h * 0.95f - Ui.dp(3)) * level[i];
                if (segmented) {
                    paint.setAlpha(190);
                    float blk = Ui.dp(4);
                    float gap = Ui.dp(1.5f);
                    int cnt = Math.max(1, (int) (bh / (blk + gap)));
                    for (int k = 0; k < cnt; k++) {
                        float bottom = h - k * (blk + gap);
                        rect.set(cx - bw / 2f, bottom - blk, cx + bw / 2f, bottom);
                        canvas.drawRect(rect, paint);
                    }
                    continue;
                }
                float a = fadeEdges ? fade * fade : 1f;
                paint.setAlpha((int) ((skinBars != null ? 200 : 150) * a));
                rect.set(cx - bw / 2f, h - bh, cx + bw / 2f, h);
                canvas.drawRoundRect(rect, bw / 2f, bw / 2f, paint);
            }
        }
        super.dispatchDraw(canvas);
    }
}
