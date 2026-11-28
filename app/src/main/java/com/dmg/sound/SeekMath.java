package com.dmg.sound;

/** Cálculos de la barra de progreso, sin Android (se prueban en el PC). */
final class SeekMath {

    private SeekMath() {
    }

    /**
     * Posición estimada ahora: entre dos lecturas del reproductor la barra avanza sola, al ritmo de
     * la velocidad de reproducción, para moverse de forma continua y no a saltos de un segundo.
     */
    static long estimate(long basePos, long baseAtMs, long nowMs, boolean playing, float speed, long durMs) {
        long p = basePos;
        if (playing) p += (long) ((nowMs - baseAtMs) * (speed > 0f ? speed : 1f));
        if (durMs > 0 && p > durMs) p = durMs;
        return p < 0 ? 0 : p;
    }

    /** Fracción 0..1 de una coordenada x sobre la pista. */
    static float fraction(float x, float left, float width) {
        if (width <= 0f) return 0f;
        float f = (x - left) / width;
        return f < 0f ? 0f : (f > 1f ? 1f : f);
    }

    /**
     * Velocidad del arrastre según cuánto se aleja el dedo de la barra (búsqueda fina, como en los
     * reproductores de referencia): normal, ½ y ¼.
     */
    static float scrubRate(float distancePx, float stepPx) {
        if (distancePx < stepPx) return 1f;
        if (distancePx < 2f * stepPx) return 0.5f;
        return 0.25f;
    }

    /** Nuevo tiempo destino tras mover el dedo dx píxeles con la velocidad rate. */
    static long scrub(long targetMs, float dxPx, float widthPx, long durMs, float rate) {
        if (widthPx <= 0f || durMs <= 0) return targetMs;
        long t = targetMs + Math.round(dxPx / widthPx * durMs * rate);
        return t < 0 ? 0 : (t > durMs ? durMs : t);
    }

    /** m:ss o h:mm:ss. */
    static String fmt(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        long h = s / 3600;
        long m = (s / 60) % 60;
        long sec = s % 60;
        StringBuilder sb = new StringBuilder(8);
        if (h > 0) {
            sb.append(h).append(':');
            if (m < 10) sb.append('0');
        }
        sb.append(m).append(':');
        if (sec < 10) sb.append('0');
        sb.append(sec);
        return sb.toString();
    }

    /** Diferencia con signo para la burbuja: «+0:35» o «−1:02». */
    static String delta(long ms) {
        return (ms < 0 ? "−" : "+") + fmt(Math.abs(ms));
    }

    /** Interpolación con desaceleración (cúbica) para animaciones cortas. */
    static float easeOut(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        float u = 1f - t;
        return 1f - u * u * u;
    }

    /**
     * Cada cuántos ms hay que redibujar para que el cabezal avance como mucho medio píxel: en una
     * canción de 3 min sobre 1.000 px son ~90 ms (11 fps), no 60 fps. Ahorra batería sin perder fluidez.
     */
    static long frameDelayMs(float widthPx, long durMs, float speed) {
        if (widthPx <= 0f || durMs <= 0) return 100;
        double pxPerMs = widthPx / (double) durMs * (speed > 0f ? speed : 1f);
        long d = (long) (0.5 / Math.max(1e-6, pxPerMs));
        return d < 16 ? 16 : (d > 100 ? 100 : d);
    }

    // ------------------------------------------------------------------ regla (RulerSeek)

    /** Posición x de un instante t sobre la regla cuyo centro (cabezal fijo) marca nowMs. */
    static float rulerX(long tMs, long nowMs, float centerX, float pxPerSec) {
        return centerX + (tMs - nowMs) / 1000f * pxPerSec;
    }

    /** Instante bajo la coordenada x. */
    static long rulerTime(float x, long nowMs, float centerX, float pxPerSec) {
        return nowMs + Math.round((x - centerX) / pxPerSec * 1000f);
    }

    /** Primera marca (múltiplo de stepMs) visible a la izquierda. */
    static long firstTick(long nowMs, float centerX, float pxPerSec, long stepMs) {
        long t = rulerTime(0f, nowMs, centerX, pxPerSec);
        long k = Math.floorDiv(t, stepMs);
        return k * stepMs;
    }

    /** Arrastrar la regla: el dedo a la derecha lleva a instantes anteriores (como mover una cinta). */
    static long dragRuler(long targetMs, float dxPx, float pxPerSec, long durMs) {
        long t = targetMs - Math.round(dxPx / pxPerSec * 1000f);
        return t < 0 ? 0 : (durMs > 0 && t > durMs ? durMs : t);
    }

    /** Desplazamiento (px) de un lanzamiento con fricción exponencial tras elapsedMs. */
    static float flingOffset(float v0PxPerSec, float tauMs, float elapsedMs) {
        return v0PxPerSec * tauMs / 1000f * (1f - (float) Math.exp(-elapsedMs / tauMs));
    }

    /** Profundidad del valle de la línea bajo el cabezal (campana gaussiana). */
    static float dip(float x, float centerX, float depth, float sigma) {
        float u = (x - centerX) / sigma;
        return depth * (float) Math.exp(-0.5f * u * u);
    }
}
