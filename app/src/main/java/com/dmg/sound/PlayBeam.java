package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.view.View;

/**
 * Botón de reproducir/pausa (v9.8): un círculo blanco liso con un haz de luz que recorre su borde,
 * como un reflejo girando sobre el canto de un disco. El haz toma los colores de Ajustes › Color y
 * late con la música (nivel real de salida). Sin adornos: solo el círculo, el haz y el icono.
 */
final class PlayBeam extends View {

    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beam = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private SweepGradient sweep;
    private RadialGradient haloShader;
    private int cacheKey = Integer.MIN_VALUE;

    private boolean playing;
    private float energy;
    private float bassMax = 0.05f;
    private boolean scheduled;
    private final Runnable frame = this::onFrame;

    PlayBeam(Context c) {
        super(c);
        setClickable(true);
        setContentDescription("Reproducir");
    }

    void setPlaying(boolean on) {
        if (playing != on) {
            playing = on;
            setContentDescription(on ? "Pausar" : "Reproducir");
            invalidate();
        }
        schedule();
    }

    private void schedule() {
        if (scheduled || !isAttachedToWindow() || !isShown()) return;
        if (!playing && energy <= 0.01f) {
            // en pausa el haz sigue girando despacio, pero basta con 20 cuadros por segundo
            scheduled = true;
            postOnAnimationDelayed(frame, 50);
            return;
        }
        scheduled = true;
        postOnAnimationDelayed(frame, 33);
    }

    private void onFrame() {
        scheduled = false;
        float target = 0f;
        if (playing) {
            long wall = System.currentTimeMillis();
            if (wall - Meters.updated < 300) target = Math.max(0f, Math.min(1f, (Meters.outRmsDb + 32f) / 26f));
            if (wall - Spectrum.lastUpdate < 250) {
                float b = 0f;
                for (int i = 0; i < 6; i++) b += Spectrum.levels[i];
                b /= 6f;
                bassMax = Math.max(b, bassMax * 0.995f);
                target = Math.max(target * 0.75f, Math.min(1f, b / (bassMax + 0.04f)));
            }
        }
        energy += (target - energy) * (target > energy ? 0.55f : 0.12f);
        if (energy < 0.001f) energy = 0f;
        invalidate();
        schedule();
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
        super.onDetachedFromWindow();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) schedule();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0) return;
        float cx = w / 2f;
        float cy = h / 2f;
        float rad = Math.min(w, h) / 2f - Ui.dp(3);
        int key = (int) rad ^ (Tint.version << 16);
        if (key != cacheKey) {
            cacheKey = key;
            int a = Tint.accent();
            int b = Tint.at(0.5f);
            // el haz: casi todo apagado y un tramo corto muy brillante que gira
            sweep = new SweepGradient(cx, cy,
                    new int[]{0x00FFFFFF, Ui.withAlpha(a, 0x33), 0xFFFFFFFF, Ui.withAlpha(b, 0xCC), 0x00FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.06f, 0.11f, 0.17f, 0.3f, 1f});
            beam.setStyle(Paint.Style.STROKE);
            beam.setStrokeCap(Paint.Cap.ROUND);
            haloShader = new RadialGradient(cx, cy, rad * 1.45f,
                    new int[]{0, Ui.withAlpha(a, 0x4D), 0}, new float[]{0.68f, 0.85f, 1f}, Shader.TileMode.CLAMP);
            halo.setShader(haloShader);
        }
        // halo exterior, más fuerte con la música
        halo.setAlpha((int) Math.min(255f, 90 + 165 * energy));
        c.drawCircle(cx, cy, rad * 1.45f, halo);
        // disco blanco
        disc.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, rad, disc);
        // haz girando por el borde: una vuelta cada 2,4 s
        float ang = (SystemClock.uptimeMillis() % 2400L) / 2400f * 360f;
        m.setRotate(ang, cx, cy);
        sweep.setLocalMatrix(m);
        beam.setShader(sweep);
        beam.setStrokeWidth(Ui.dp(2.4f) + Ui.dp(1.6f) * energy);
        c.drawCircle(cx, cy, rad + Ui.dp(1.6f), beam);
        // icono
        icon.setColor(0xFF0A0A0B);
        Icons.draw(c, playing ? Icons.PAUSE : Icons.PLAY, cx, cy, Math.min(w, h) * 0.34f, icon);
    }
}
