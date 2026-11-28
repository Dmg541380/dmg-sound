package com.dmg.sound;

/**
 * Compresor de rango dinámico real: detector de pico enlazado entre canales, curva con rodilla
 * suave (soft knee), ataque y liberación en el dominio de dB y ganancia de compensación.
 * Mide la reducción de ganancia aplicada (para el medidor).
 */
final class DynComp {

    private final int fs;
    private float thr = -18f;
    private float ratio = 1.5f;
    private float knee = 6f;
    private float makeup = 0f;
    private float atkCoef;
    private float relCoef;
    private float grDb; // reducción actual en dB (<= 0)
    private float det;   // detector de pico con retención (≈10 ms)
    private float detCoef;
    /** Mayor reducción (valor más negativo) del bloque en curso. */
    float blockMinGr;

    DynComp(int sampleRate) {
        fs = sampleRate;
        configure(-18f, 1.5f, 15f, 120f, 6f, 0f);
    }

    void configure(float thresholdDb, float ratio, float attackMs, float releaseMs, float kneeDb,
                   float makeupDb) {
        this.thr = thresholdDb;
        this.ratio = Math.max(1f, ratio);
        this.knee = Math.max(0f, kneeDb);
        this.makeup = makeupDb;
        detCoef = (float) Math.exp(-1.0 / (fs * 0.010));
        atkCoef = (float) Math.exp(-1.0 / (fs * Math.max(0.1f, attackMs) / 1000.0));
        relCoef = (float) Math.exp(-1.0 / (fs * Math.max(1f, releaseMs) / 1000.0));
    }

    void reset() {
        grDb = 0f;
        det = 0f;
        blockMinGr = 0f;
    }

    /** Reducción objetivo (dB, <= 0) para un nivel de entrada en dB. */
    private float curve(float lvlDb) {
        float over = lvlDb - thr;
        float slope = 1f / ratio - 1f;
        if (knee > 0f && 2f * over < -knee) return 0f;
        if (knee > 0f && 2f * Math.abs(over) <= knee) {
            float x = over + knee / 2f;
            return slope * x * x / (2f * knee);
        }
        return over > 0f ? slope * over : 0f;
    }

    /** Ganancia lineal para esta muestra (pico de los dos canales). */
    float gain(float peak) {
        det = Math.max(peak, det * detCoef);
        float lvl = 20f * (float) Math.log10(Math.max(det, 1e-6f));
        float target = curve(lvl);
        float coef = target < grDb ? atkCoef : relCoef;
        grDb = coef * grDb + (1f - coef) * target;
        if (grDb > -1e-4f) grDb = 0f;
        if (grDb < blockMinGr) blockMinGr = grDb;
        return (float) Math.pow(10.0, (grDb + makeup) / 20.0);
    }

    float grDb() {
        return grDb;
    }
}
