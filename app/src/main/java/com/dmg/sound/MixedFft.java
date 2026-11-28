package com.dmg.sound;

/**
 * FFT compleja de tamaño 2^a · 3^b (el modelo de IA usa 6144 = 3 · 2048).
 * Recursiva con radix 2 y 3, sin reservar memoria en cada llamada.
 */
final class MixedFft {

    private final int n;
    private final float[] cosT;
    private final float[] sinT;
    private final float[] tr;
    private final float[] ti;
    private final int[] factors;

    MixedFft(int n) {
        this.n = n;
        int m = n;
        int cnt = 0;
        int[] f = new int[40];
        while (m % 3 == 0) { f[cnt++] = 3; m /= 3; }
        while (m % 2 == 0) { f[cnt++] = 2; m /= 2; }
        if (m != 1) throw new IllegalArgumentException("Tamaño no soportado: " + n);
        factors = java.util.Arrays.copyOf(f, cnt);
        cosT = new float[n];
        sinT = new float[n];
        for (int i = 0; i < n; i++) {
            double a = -2.0 * Math.PI * i / n;
            cosT[i] = (float) Math.cos(a);
            sinT[i] = (float) Math.sin(a);
        }
        tr = new float[n];
        ti = new float[n];
    }

    /** Transformada directa en el lugar. */
    void forward(float[] re, float[] im) {
        rec(re, im, 0, 1, n, 0, tr, ti);
        System.arraycopy(tr, 0, re, 0, n);
        System.arraycopy(ti, 0, im, 0, n);
    }

    /** Inversa (sin dividir por n se hace aquí: sí divide). */
    void inverse(float[] re, float[] im) {
        // inversa = conj(fft(conj(x))) / n
        for (int i = 0; i < n; i++) im[i] = -im[i];
        forward(re, im);
        float s = 1f / n;
        for (int i = 0; i < n; i++) {
            re[i] *= s;
            im[i] = -im[i] * s;
        }
    }

    /**
     * Calcula la FFT de tamaño len de x[off + k*stride] y la deja en outR/outI[o..o+len).
     * (decimación en el tiempo)
     */
    private void rec(float[] xr, float[] xi, int off, int stride, int len, int fi,
                     float[] or, float[] oi) {
        rec2(xr, xi, off, stride, len, fi, or, oi, 0);
    }

    private void rec2(float[] xr, float[] xi, int off, int stride, int len, int fi,
                      float[] or, float[] oi, int o) {
        if (len == 1) {
            or[o] = xr[off];
            oi[o] = xi[off];
            return;
        }
        int p = factors[fi];
        int m = len / p;
        for (int q = 0; q < p; q++) {
            rec2(xr, xi, off + q * stride, stride * p, m, fi + 1, or, oi, o + q * m);
        }
        int tw = n / len; // paso en la tabla de twiddles
        if (p == 2) {
            for (int k = 0; k < m; k++) {
                float wr = cosT[k * tw];
                float wi = sinT[k * tw];
                int a = o + k;
                int b = a + m;
                float br = or[b] * wr - oi[b] * wi;
                float bi = or[b] * wi + oi[b] * wr;
                float ar = or[a];
                float ai = oi[a];
                or[a] = ar + br;
                oi[a] = ai + bi;
                or[b] = ar - br;
                oi[b] = ai - bi;
            }
        } else {
            final float c = -0.5f;
            final float s = -0.8660254037844386f; // sin(-2π/3)
            for (int k = 0; k < m; k++) {
                int a = o + k;
                int b = a + m;
                int d = b + m;
                float w1r = cosT[k * tw];
                float w1i = sinT[k * tw];
                float w2r = cosT[2 * k * tw];
                float w2i = sinT[2 * k * tw];
                float x0r = or[a];
                float x0i = oi[a];
                float x1r = or[b] * w1r - oi[b] * w1i;
                float x1i = or[b] * w1i + oi[b] * w1r;
                float x2r = or[d] * w2r - oi[d] * w2i;
                float x2i = or[d] * w2i + oi[d] * w2r;
                float sr = x1r + x2r;
                float si = x1i + x2i;
                float dr = x1r - x2r;
                float di = x1i - x2i;
                or[a] = x0r + sr;
                oi[a] = x0i + si;
                float mr = x0r + c * sr;
                float mi = x0i + c * si;
                // y1 = m + j*s*d ; y2 = m - j*s*d
                or[b] = mr - s * di;
                oi[b] = mi + s * dr;
                or[d] = mr + s * di;
                oi[d] = mi - s * dr;
            }
        }
    }
}
