package com.dmg.sound;

/** Mediciones reales del audio que pasa por el motor (las actualiza el hilo de audio). */
final class Meters {

    static volatile float inPeakDb = -90f;
    static volatile float outPeakDb = -90f;
    static volatile float outRmsDb = -90f;
    static volatile float compGrDb;      // <= 0
    static volatile float limGrDb;       // <= 0
    static volatile long clipTime;       // última vez que hubo recorte digital
    static volatile long clipCount;
    static volatile long updated;
    static volatile String chain = "";

    private Meters() {
    }

    static float db(float lin) {
        return lin < 1e-5f ? -100f : 20f * (float) Math.log10(lin);
    }

    /** Mide un bloque intercalado (n muestras). */
    static float peak(float[] a, int n) {
        float p = 0f;
        for (int i = 0; i < n; i++) {
            float v = a[i] < 0 ? -a[i] : a[i];
            if (v > p) p = v;
        }
        return p;
    }

    static float rms(float[] a, int n) {
        if (n == 0) return 0f;
        double s = 0;
        for (int i = 0; i < n; i++) s += a[i] * a[i];
        return (float) Math.sqrt(s / n);
    }

    static void clipped(float[] a, int n) {
        int c = 0;
        for (int i = 0; i < n; i++) if (a[i] >= 0.9999f || a[i] <= -0.9999f) c++;
        if (c > 0) {
            clipCount += c;
            clipTime = System.currentTimeMillis();
        }
    }

    static boolean clipRecent() {
        return System.currentTimeMillis() - clipTime < 1500;
    }

    static boolean live() {
        return System.currentTimeMillis() - updated < 600;
    }
}
