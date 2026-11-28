package com.dmg.sound;

/**
 * Espacial inmersivo para audífonos: dos altavoces virtuales delante (a ±30°) con lo esencial
 * de cómo oye una cabeza: el oído lejano recibe el sonido unos 0,3 ms después, más grave y más
 * bajo (sombra de la cabeza). A eso se suman reflexiones tempranas y una cola de sala corta,
 * que sacan el sonido de dentro de la cabeza y lo ponen "afuera", como en una habitación.
 */
final class Binaural {

    private final int fs;
    private float amount;

    // Oído lejano: retardo + filtro paso bajo
    private final float[] itdL;
    private final float[] itdR;
    private final int itd;
    private int itdPos;
    private float farL;
    private float farR;
    private final float farCoef;

    // Reflexiones tempranas
    private final float[] erA;
    private final float[] erB;
    private final int[] tapA = new int[3];
    private final int[] tapB = new int[3];
    private int erPos;
    private float erLpL;
    private float erLpR;
    private final float erCoef;

    // Cola de sala: 4 combs por oído (largos distintos para que no sea mono)
    private final float[][] combL = new float[4][];
    private final float[][] combR = new float[4][];
    private final int[] combPosL = new int[4];
    private final int[] combPosR = new int[4];
    private final float[] dampL = new float[4];
    private final float[] dampR = new float[4];
    private static final double[] COMB_MS = {29.7, 37.1, 41.1, 43.7};
    private static final float FEEDBACK = 0.74f;
    private static final float DAMP = 0.38f;
    private static final float IN_GAIN = 0.22f;

    float outL;
    float outR;

    Binaural(int sampleRate) {
        fs = sampleRate;
        itd = Math.max(1, (int) Math.round(0.00030 * fs));
        itdL = new float[itd + 1];
        itdR = new float[itd + 1];
        farCoef = (float) (1.0 - Math.exp(-2 * Math.PI * 1400.0 / fs));
        erCoef = (float) (1.0 - Math.exp(-2 * Math.PI * 5500.0 / fs));
        int erLen = (int) (0.040 * fs) + 2;
        erA = new float[erLen];
        erB = new float[erLen];
        double[] ta = {11.0, 17.5, 26.0};
        double[] tb = {12.5, 19.0, 29.0};
        for (int i = 0; i < 3; i++) {
            tapA[i] = (int) Math.round(ta[i] / 1000.0 * fs);
            tapB[i] = (int) Math.round(tb[i] / 1000.0 * fs);
        }
        for (int i = 0; i < 4; i++) {
            combL[i] = new float[(int) Math.round(COMB_MS[i] / 1000.0 * fs)];
            combR[i] = new float[(int) Math.round((COMB_MS[i] + 1.7 + i * 0.9) / 1000.0 * fs)];
        }
    }

    void setAmount(float a) {
        amount = a < 0f ? 0f : (a > 1f ? 1f : a);
    }

    void process(float l, float r) {
        final float a = amount;

        // 1) Altavoces virtuales: oído cercano directo + oído lejano retardado y apagado
        float dr = itdR[itdPos];
        float dl = itdL[itdPos];
        itdL[itdPos] = l;
        itdR[itdPos] = r;
        itdPos = (itdPos + 1) % itdL.length;
        farL += farCoef * (dr - farL);
        farR += farCoef * (dl - farR);
        float headL = l * (1f - 0.20f * a) + farL * 0.62f * a;
        float headR = r * (1f - 0.20f * a) + farR * 0.62f * a;

        // 2) Reflexiones tempranas de la sala (cruzadas entre oídos)
        erA[erPos] = l;
        erB[erPos] = r;
        int len = erA.length;
        float eL = erA[(erPos - tapA[0] + len) % len] * 0.22f
                + erB[(erPos - tapA[1] + len) % len] * 0.15f
                + erA[(erPos - tapA[2] + len) % len] * 0.10f;
        float eR = erB[(erPos - tapB[0] + len) % len] * 0.22f
                + erA[(erPos - tapB[1] + len) % len] * 0.15f
                + erB[(erPos - tapB[2] + len) % len] * 0.10f;
        erPos = (erPos + 1) % len;
        erLpL += erCoef * (eL - erLpL);
        erLpR += erCoef * (eR - erLpR);

        // 3) Cola de sala corta
        float mono = (l + r) * 0.5f;
        float tailL = 0f;
        float tailR = 0f;
        for (int i = 0; i < 4; i++) {
            float[] bl = combL[i];
            float yl = bl[combPosL[i]];
            dampL[i] += DAMP * (yl - dampL[i]);
            bl[combPosL[i]] = mono * IN_GAIN + dampL[i] * FEEDBACK;
            combPosL[i] = (combPosL[i] + 1) % bl.length;
            tailL += yl;

            float[] br = combR[i];
            float yr = br[combPosR[i]];
            dampR[i] += DAMP * (yr - dampR[i]);
            br[combPosR[i]] = mono * IN_GAIN + dampR[i] * FEEDBACK;
            combPosR[i] = (combPosR[i] + 1) % br.length;
            tailR += yr;
        }

        float er = 0.85f * a;
        float tail = 0.15f * a;
        float makeup = 1f + 0.15f * a;
        outL = (headL + erLpL * er + tailL * tail) * makeup;
        outR = (headR + erLpR * er + tailR * tail) * makeup;
    }
}
