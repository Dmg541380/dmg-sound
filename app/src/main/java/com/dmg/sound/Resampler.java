package com.dmg.sound;

/**
 * Remuestreador estéreo en streaming con filtro paso bajo (sinc con ventana Kaiser).
 *
 * Sustituye a la interpolación lineal sin filtro: al bajar de 48 kHz o 96 kHz a 44,1 kHz el
 * contenido por encima de 22,05 kHz se plegaba hacia la banda audible (aliasing). Aquí el filtro
 * corta en el 95 % de la frecuencia de Nyquist de salida, con ventana Kaiser (beta 8) y 48
 * cruces por cero a cada lado medidos en muestras de salida.
 *
 * Las fases del filtro se precalculan. Si la relación de frecuencias tiene un denominador pequeño
 * (44,1 ↔ 48 kHz = 147/160) las fases son exactas; si no, se interpola linealmente entre 512
 * fases. Cada fase está normalizada a ganancia 1 en continua. Si la frecuencia de entrada ya es
 * la de salida, las muestras pasan sin tocar.
 *
 * Uso: push() con cada bloque decodificado y finish() al final; el resultado queda en outL/outR.
 */
final class Resampler {

    private static final int CROSSINGS = 48;
    private static final double CUTOFF = 0.95;
    private static final double BETA = 8.0;
    private static final int EXACT_MAX = 2048;
    private static final int INTERP_PHASES = 512;

    final int inRate;
    final int outRate;
    private final boolean same;
    private final boolean exact;
    private final long num;      // M
    private final long den;      // L
    private final double ratio;  // inRate / outRate
    private final int half;      // medio ancho del núcleo en muestras de entrada
    private final int taps;      // 2 * half
    private final int phases;
    private final float[] table; // phases * taps

    private float[] bl = new float[0];
    private float[] br = new float[0];
    private long base;           // índice absoluto de bl[0]
    private int len;             // muestras válidas en bl/br
    private long nextOut;        // índice de la próxima muestra de salida
    private long totalIn;

    float[] outL = new float[0];
    float[] outR = new float[0];

    Resampler(int inRate, int outRate) {
        if (inRate < 1000 || inRate > 768000) inRate = outRate;
        this.inRate = inRate;
        this.outRate = outRate;
        this.same = inRate == outRate;
        this.ratio = inRate / (double) outRate;
        long g = gcd(inRate, outRate);
        this.num = inRate / g;
        this.den = outRate / g;
        double scale = Math.max(1.0, ratio);
        this.half = same ? 0 : (int) Math.ceil(CROSSINGS * scale);
        this.taps = 2 * half;
        this.exact = !same && den <= EXACT_MAX;
        this.phases = same ? 0 : (exact ? (int) den : INTERP_PHASES + 1);
        if (same) {
            table = null;
        } else {
            table = new float[phases * taps];
            double i0 = bessel0(BETA);
            for (int p = 0; p < phases; p++) {
                double frac = exact ? p / (double) den : p / (double) INTERP_PHASES;
                double sum = 0;
                double[] w = new double[taps];
                for (int k = 0; k < taps; k++) {
                    double x = (k - half + 1) - frac;          // distancia al centro, en muestras de entrada
                    double u = x / (CROSSINGS * scale);
                    double win = Math.abs(u) >= 1 ? 0 : bessel0(BETA * Math.sqrt(1 - u * u)) / i0;
                    double a = CUTOFF * x / scale;
                    double sinc = Math.abs(a) < 1e-12 ? 1.0 : Math.sin(Math.PI * a) / (Math.PI * a);
                    w[k] = sinc * win;
                    sum += w[k];
                }
                for (int k = 0; k < taps; k++) table[p * taps + k] = (float) (w[k] / sum);
            }
        }
    }

    /** Añade n muestras de entrada y devuelve cuántas muestras de salida hay listas en outL/outR. */
    int push(float[] l, float[] r, int n) {
        if (n <= 0) return 0;
        if (same) {
            ensureOut(n);
            System.arraycopy(l, 0, outL, 0, n);
            System.arraycopy(r, 0, outR, 0, n);
            totalIn += n;
            return n;
        }
        append(l, r, n);
        totalIn += n;
        return emit(false);
    }

    /** Termina el flujo: completa las muestras que dependen del final (con silencio). */
    int finish() {
        if (same) return 0;
        float[] z = new float[half + 2];
        append(z, z, z.length);
        return emit(true);
    }

    /** Muestras de entrada recibidas. */
    long consumed() {
        return totalIn;
    }

    private void append(float[] l, float[] r, int n) {
        // descartar lo que ya no hará falta
        long need = firstNeeded(nextOut);
        int drop = (int) Math.max(0, Math.min(len, need - base));
        if (drop > 4096 || (drop > 0 && len + n > bl.length)) {
            System.arraycopy(bl, drop, bl, 0, len - drop);
            System.arraycopy(br, drop, br, 0, len - drop);
            len -= drop;
            base += drop;
        }
        if (len + n > bl.length) {
            int cap = Math.max(len + n, bl.length * 2);
            bl = java.util.Arrays.copyOf(bl, cap);
            br = java.util.Arrays.copyOf(br, cap);
        }
        System.arraycopy(l, 0, bl, len, n);
        System.arraycopy(r, 0, br, len, n);
        len += n;
    }

    private long firstNeeded(long n) {
        return centerIndex(n) - half + 1;
    }

    private long centerIndex(long n) {
        return exact ? (n * num) / den : (long) Math.floor(n * ratio);
    }

    private int emit(boolean flush) {
        // número máximo de salidas posibles con lo que hay
        long avail = base + len;
        int cap = (int) Math.min(Integer.MAX_VALUE / 2, (len + half) / Math.max(ratio, 1e-6) + 8);
        ensureOut(cap);
        int count = 0;
        while (true) {
            long i0 = centerIndex(nextOut);
            if (i0 + half >= avail) break;                    // faltan muestras futuras
            if (flush && nextOut * ratio >= totalIn) break;   // ya se cubrió la duración original
            float[] row = table;
            int rowOff;
            double wInterp = 0;
            if (exact) {
                rowOff = (int) ((nextOut * num) % den) * taps;
            } else {
                double c = nextOut * ratio;
                double f = (c - i0) * INTERP_PHASES;
                int p = (int) f;
                if (p >= INTERP_PHASES) p = INTERP_PHASES - 1;
                wInterp = f - p;
                rowOff = p * taps;
            }
            long first = i0 - half + 1;
            int s = (int) (first - base);                     // puede ser negativo (antes del inicio): ceros
            double al = 0, ar = 0;
            if (exact) {
                for (int k = 0; k < taps; k++) {
                    int idx = s + k;
                    if (idx < 0) continue;
                    float w = row[rowOff + k];
                    al += w * bl[idx];
                    ar += w * br[idx];
                }
            } else {
                int rowOff2 = rowOff + taps;
                for (int k = 0; k < taps; k++) {
                    int idx = s + k;
                    if (idx < 0) continue;
                    double w = row[rowOff + k] + (row[rowOff2 + k] - row[rowOff + k]) * wInterp;
                    al += w * bl[idx];
                    ar += w * br[idx];
                }
            }
            outL[count] = (float) al;
            outR[count] = (float) ar;
            count++;
            nextOut++;
            if (count >= outL.length) break;
        }
        return count;
    }

    private void ensureOut(int n) {
        if (outL.length < n) {
            outL = new float[n];
            outR = new float[n];
        }
    }

    private static long gcd(long a, long b) {
        while (b != 0) {
            long t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    private static double bessel0(double x) {
        double sum = 1, term = 1, q = x * x / 4;
        for (int k = 1; k < 60; k++) {
            term *= q / ((double) k * k);
            sum += term;
            if (term < 1e-14 * sum) break;
        }
        return sum;
    }
}
