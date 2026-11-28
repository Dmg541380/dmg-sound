package com.dmg.sound;

/**
 * Quitavoz espectral (STFT de 2048 muestras, salto de 512). Por cada frecuencia decide si el sonido
 * es "voz": va en el centro del estéreo (L≈R), es armónico y sostenido (no un golpe seco) y está
 * en el rango de la voz (≈120 Hz–10 kHz). Eso se resta; los graves, los golpes de batería y todo
 * lo que va a los lados se conservan. Agrega 2048 muestras (~46 ms) de retardo constante.
 */
final class VocalRemover {

    private static final int N = 2048;
    private static final int HOP = 512;
    private static final int BINS = N / 2 + 1;
    private static final int HIST = 5;

    private final float sr;
    private final float[] win = new float[N];
    private final float[] cosT = new float[N / 2];
    private final float[] sinT = new float[N / 2];
    private final int[] rev = new int[N];
    private final float[] re = new float[N];
    private final float[] im = new float[N];
    private final float[] inL = new float[N];
    private final float[] inR = new float[N];
    private final float[] dryL = new float[N];
    private final float[] dryR = new float[N];
    private final float[] oaL = new float[N];
    private final float[] oaR = new float[N];
    private final float[][] hist = new float[HIST][BINS];
    private final float[] mag = new float[BINS];
    private final float[] fw = new float[BINS];
    private final float[] ms = new float[BINS];
    private final float[] med = new float[9];
    private int histPos;
    private int wp;
    private int cnt;
    private int age;
    private float amt;
    private boolean running;
    private boolean warm;

    VocalRemover(int sampleRate) {
        sr = sampleRate;
        for (int n = 0; n < N; n++) {
            win[n] = (float) Math.sqrt(0.5 - 0.5 * Math.cos(2.0 * Math.PI * n / N));
        }
        for (int i = 0; i < N / 2; i++) {
            cosT[i] = (float) Math.cos(2.0 * Math.PI * i / N);
            sinT[i] = (float) -Math.sin(2.0 * Math.PI * i / N);
        }
        int bits = Integer.numberOfTrailingZeros(N);
        for (int i = 0; i < N; i++) rev[i] = Integer.reverse(i) >>> (32 - bits);
        for (int k = 0; k < BINS; k++) {
            float f = k * sr / N;
            float w;
            if (f < 90f) w = 0f;
            else if (f < 220f) w = (f - 90f) / 130f;
            else if (f <= 9000f) w = 1f;
            else if (f < 14000f) w = 1f - 0.75f * (f - 9000f) / 5000f;
            else w = 0.25f;
            fw[k] = w;
        }
    }

    boolean warm() {
        return warm;
    }

    private void fft(boolean inverse) {
        for (int i = 0; i < N; i++) {
            int j = rev[i];
            if (j > i) {
                float t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= N; len <<= 1) {
            int half = len >> 1;
            int step = N / len;
            for (int i = 0; i < N; i += len) {
                for (int k = 0; k < half; k++) {
                    float wr = cosT[k * step];
                    float wi = inverse ? -sinT[k * step] : sinT[k * step];
                    int a = i + k;
                    int b = a + half;
                    float xr = re[b] * wr - im[b] * wi;
                    float xi = re[b] * wi + im[b] * wr;
                    re[b] = re[a] - xr;
                    im[b] = im[a] - xi;
                    re[a] += xr;
                    im[a] += xi;
                }
            }
        }
    }

    private float median(int n) {
        for (int i = 1; i < n; i++) {
            float v = med[i];
            int j = i - 1;
            while (j >= 0 && med[j] > v) {
                med[j + 1] = med[j];
                j--;
            }
            med[j + 1] = v;
        }
        return med[n / 2];
    }

    /** Procesa un frame de N muestras terminado en la posición actual y lo suma al acumulador. */
    private void frame() {
        for (int n = 0; n < N; n++) {
            int idx = (wp + n) & (N - 1);
            re[n] = inL[idx] * win[n];
            im[n] = inR[idx] * win[n];
        }
        fft(false);
        float a1 = Math.min(1f, amt);
        float ex = Math.max(0f, amt - 1f);   // nivel «máximo»: baja también la voz que no está en el centro
        float[] cur = hist[histPos];
        // Primera pasada: magnitud del centro (L+R)/2 de cada frecuencia
        for (int k = 0; k < BINS; k++) {
            int o = (N - k) & (N - 1);
            float a = re[k];
            float b = im[k];
            float c = re[o];
            float d = im[o];
            float lr = (a + c) * 0.5f;
            float li = (b - d) * 0.5f;
            float rr = (b + d) * 0.5f;
            float ri = -(a - c) * 0.5f;
            float mr = (lr + rr) * 0.5f;
            float mi = (li + ri) * 0.5f;
            mag[k] = (float) Math.sqrt(mr * mr + mi * mi);
            cur[k] = mag[k];
        }
        // Segunda pasada: máscara y reconstrucción
        for (int k = 0; k < BINS; k++) {
            int o = (N - k) & (N - 1);
            float a = re[k];
            float b = im[k];
            float c = re[o];
            float d = im[o];
            float lr = (a + c) * 0.5f;
            float li = (b - d) * 0.5f;
            float rr = (b + d) * 0.5f;
            float ri = -(a - c) * 0.5f;
            float mr = (lr + rr) * 0.5f;
            float mi = (li + ri) * 0.5f;
            float sr2 = (lr - rr) * 0.5f;
            float si = (li - ri) * 0.5f;
            float magM = mag[k];
            float magS = (float) Math.sqrt(sr2 * sr2 + si * si);
            // armónico = mediana en el tiempo; percusivo = mediana en frecuencia
            for (int h = 0; h < HIST; h++) med[h] = hist[h][k];
            float hm = median(HIST);
            int cntM = 0;
            for (int j = k - 4; j <= k + 4; j++) {
                int jj = j < 0 ? -j : (j >= BINS ? 2 * (BINS - 1) - j : j);
                med[cntM++] = mag[jj];
            }
            float pm = median(9);
            float p = pm * pm / (pm * pm + hm * hm + 1e-12f);
            float f = k * sr / N;
            if (f > 4000f) p *= 0.6f;
            float q = magS / (magM + 1e-9f);
            float cn = 1f / (1f + (q / 0.5f) * (q / 0.5f));
            float rem = a1 * fw[k] * cn * (1f - p) + ex * 0.85f * fw[k] * (1f - p);
            if (rem > 0.97f) rem = 0.97f;
            ms[k] += (rem - ms[k]) * 0.6f;
            float keep = 1f - ms[k];
            float sk = 1f - 0.5f * a1 * fw[k] * (1f - p) - 0.45f * ex * fw[k] * (1f - p);
            float g = 1f + 0.45f * a1 + 0.25f * ex;
            float nmr = mr * keep * g;
            float nmi = mi * keep * g;
            float nsr = sr2 * sk * g;
            float nsi = si * sk * g;
            float nlr = nmr + nsr;
            float nli = nmi + nsi;
            float nrr = nmr - nsr;
            float nri = nmi - nsi;
            // Z = L' + i R'
            float zr = nlr - nri;
            float zi = nli + nrr;
            re[k] = zr;
            im[k] = zi;
            if (k != 0 && k != N / 2) {
                // Z[N-k] = conj(L') + i conj(R')
                re[N - k] = nlr + nri;
                im[N - k] = -nli + nrr;
            }
        }
        fft(true);
        float inv = 1f / N;
        for (int n = 0; n < N; n++) {
            int idx = (wp + n) & (N - 1);
            oaL[idx] += re[n] * inv * win[n];
            oaR[idx] += im[n] * inv * win[n];
        }
        histPos = (histPos + 1) % HIST;
    }

    /**
     * Procesa estéreo entrelazado en el lugar. target 0..1. Devuelve false si no hizo nada
     * (todavía frío y sin pedir quitar la voz): el audio queda intacto y sin retardo.
     */
    boolean process(float[] x, int frames, float target) {
        if (!warm && target < 0.01f) return false;
        if (!warm) {
            warm = true;
            java.util.Arrays.fill(dryL, 0f);
            java.util.Arrays.fill(dryR, 0f);
        }
        for (int i = 0; i < frames; i++) {
            amt += (target - amt) * 0.0008f;
            if (!running && target >= 0.01f) {
                running = true;
                age = 0;
                java.util.Arrays.fill(oaL, 0f);
                java.util.Arrays.fill(oaR, 0f);
                java.util.Arrays.fill(ms, 0f);
                for (float[] h : hist) java.util.Arrays.fill(h, 0f);
            } else if (running && target < 0.01f && amt < 0.003f) {
                running = false;
            }
            float l = x[2 * i];
            float r = x[2 * i + 1];
            float dl = dryL[wp];
            float dr = dryR[wp];
            dryL[wp] = l;
            dryR[wp] = r;
            inL[wp] = l;
            inR[wp] = r;
            wp = (wp + 1) & (N - 1);
            float ol = dl;
            float orr = dr;
            if (running) {
                if (++cnt >= HOP) {
                    cnt = 0;
                    frame();
                }
                float wl = oaL[wp] * 0.5f;
                float wr = oaR[wp] * 0.5f;
                oaL[wp] = 0f;
                oaR[wp] = 0f;
                float c = Math.min(1f, age / (float) N);
                age++;
                ol = dl * (1f - c) + wl * c;
                orr = dr * (1f - c) + wr * c;
            }
            x[2 * i] = ol;
            x[2 * i + 1] = orr;
        }
        return true;
    }
}
