package com.dmg.sound;

/**
 * Realce de graves psicoacústico: en vez de subir los graves (que satura y no se oye en bocinas
 * pequeñas), genera armónicos suaves (2.º y 3.º) de la banda grave y los suma a la señal.
 * La salida del grave original no se toca; los armónicos siguen la envolvente del grave, así
 * que son proporcionales (no inventan graves donde no los hay) y están acotados.
 */
final class BassEnhancer {

    private final int fs;
    private AudioDsp.Biquad lp1;
    private AudioDsp.Biquad lp2;
    private AudioDsp.Biquad hp1;
    private AudioDsp.Biquad hp2;
    private AudioDsp.Biquad top;
    private float env;
    private final float envAtk;
    private final float envRel;
    private float freq = -1f;
    private float amount;

    BassEnhancer(int sampleRate) {
        fs = sampleRate;
        envAtk = (float) Math.exp(-1.0 / (fs * 0.004));
        envRel = (float) Math.exp(-1.0 / (fs * 0.060));
        configure(80f, 0.3f);
    }

    void configure(float f0, float amount) {
        this.amount = Math.max(0f, Math.min(1f, amount));
        if (Math.abs(f0 - freq) < 0.5f) return;
        freq = f0;
        lp1 = AudioDsp.Biquad.lowPass(fs, f0, 0.5412);
        lp2 = AudioDsp.Biquad.lowPass(fs, f0, 1.3066);
        hp1 = AudioDsp.Biquad.highPass(fs, f0 * 0.95, 0.5412);
        hp2 = AudioDsp.Biquad.highPass(fs, f0 * 0.95, 1.3066);
        top = AudioDsp.Biquad.lowPass(fs, Math.min(fs * 0.45, f0 * 5.0), 0.707);
    }

    void reset() {
        env = 0f;
    }

    /** Devuelve los armónicos a sumar (mismos en los dos canales). */
    float harmonics(float mono) {
        float b = lp2.process(0, lp1.process(0, mono));
        float a = Math.abs(b);
        env = a > env ? envAtk * env + (1f - envAtk) * a : envRel * env + (1f - envRel) * a;
        if (env < 1e-5f) return 0f;
        float n = b / env;
        if (n > 1.6f) n = 1.6f;
        else if (n < -1.6f) n = -1.6f;
        // 2.º armónico (n² sin su valor medio) + 3.er armónico (tanh), mitad y mitad
        float h2 = n * n - 0.5f;
        float h3 = (float) Math.tanh(2.5f * n) - 0.8f * n;
        float h = 0.5f * h2 + 0.5f * h3;
        h = top.process(0, hp2.process(0, hp1.process(0, h)));
        // la altura de los armónicos depende de la envolvente y se frena en graves muy fuertes
        float lvl = env * (1f - Math.min(0.8f, env * 1.2f));
        // 2.0 (antes 4.0): con la cantidad por defecto (30 %) los armónicos quedaban a -13 dB del
        // fundamental en 60 Hz (≈ 22 %), demasiado para un realce que debe sonar limpio
        return h * lvl * amount * 2.0f;
    }
}
