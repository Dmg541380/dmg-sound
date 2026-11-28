package com.dmg.sound;

import java.nio.ByteBuffer;

/**
 * Analizador de espectro ligero (Goertzel) para el ecualizador de fondo. Mira el audio que
 * pasa por el reproductor sin tocarlo y no necesita ningún permiso.
 */
final class Spectrum {

    static final int BANDS = 28;
    private static final int N = 1024;
    private static final double F_MIN = 45, F_MAX = 14000;

    /** Niveles 0..1 por banda (se escriben desde el hilo de audio). */
    static final float[] levels = new float[BANDS];
    /** Momento (ms) de la última actualización: si pasa de ~200 ms, el audio está en pausa. */
    static volatile long lastUpdate;

    private static final float[] window = new float[N];
    private static final float[] mono = new float[N];
    private static double[] coeff;
    private static double[] freqs;
    private static int rate;

    static {
        for (int i = 0; i < N; i++) {
            window[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (N - 1)));
        }
    }

    private Spectrum() {
    }

    private static void setup(int sampleRate) {
        rate = sampleRate;
        coeff = new double[BANDS];
        freqs = new double[BANDS];
        double top = Math.min(F_MAX, sampleRate * 0.45);
        for (int b = 0; b < BANDS; b++) {
            double f = F_MIN * Math.pow(top / F_MIN, b / (double) (BANDS - 1));
            freqs[b] = f;
            coeff[b] = 2 * Math.cos(2 * Math.PI * f / sampleRate);
        }
    }

    /** Analiza los últimos {@code N} cuadros del búfer sin consumirlo. */
    static void analyze(ByteBuffer in, boolean isFloat, int channels, int sampleRate) {
        try {
            int bps = isFloat ? 4 : 2;
            int frames = in.remaining() / bps / channels;
            if (frames < 64) return;
            if (rate != sampleRate || coeff == null) setup(sampleRate);
            int n = Math.min(N, frames);
            int start = in.position() + (frames - n) * channels * bps;
            for (int i = 0; i < n; i++) {
                float sum = 0f;
                for (int c = 0; c < channels; c++) {
                    int p = start + (i * channels + c) * bps;
                    sum += isFloat ? in.getFloat(p) : in.getShort(p) / 32768f;
                }
                mono[i] = sum / channels * window[i];
            }
            for (int b = 0; b < BANDS; b++) {
                double k = coeff[b];
                double s1 = 0, s2 = 0;
                for (int i = 0; i < n; i++) {
                    double s0 = mono[i] + k * s1 - s2;
                    s2 = s1;
                    s1 = s0;
                }
                double power = s1 * s1 + s2 * s2 - k * s1 * s2;
                double amp = 4 * Math.sqrt(Math.max(power, 0)) / n;
                double db = 20 * Math.log10(amp + 1e-9);
                db += 2.5 * Math.log(freqs[b] / 250.0) / Math.log(2); // compensa la caída natural
                float v = (float) ((db + 64) / 50);
                levels[b] = v < 0f ? 0f : (v > 1f ? 1f : v);
            }
            lastUpdate = System.currentTimeMillis();
        } catch (RuntimeException ignored) {
            // El análisis nunca debe romper el audio
        }
    }
}
