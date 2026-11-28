package com.dmg.sound;

/**
 * Cadena de mejora de audio de DMG Sound (Java puro, sin dependencias de Android).
 *
 * Orden: filtro anti-rumble -> EQ (sub, bajos, des-embarrado, presencia, aire)
 *        -> compresor enlazado con rodilla suave -> ensanchado estéreo (bajos en mono)
 *        -> limitador de picos.
 *
 * Es una cadena propia que busca el mismo carácter "con cuerpo, graves marcados y
 * brillante" de los videos de redes sociales; no es una copia del procesado interno
 * de ninguna plataforma (ese es propietario).
 */
public final class AudioDsp {

    public static final int PRESET_BOOST = 0;
    public static final int PRESET_BASS = 1;
    public static final int PRESET_VOICE = 2;
    public static final int PRESET_SOFT = 3;

    /** Parámetros de la cadena. Todos los valores de ganancia están en dB. */
    public static final class Params {
        public float subDb;        // pico a 55 Hz
        public float bassDb;       // shelf de graves a 100 Hz
        public float mudDb;        // corte/realce a 320 Hz (negativo = limpia)
        public float presenceDb;   // pico a 3.2 kHz
        public float airDb;        // shelf de agudos a 9 kHz
        public float thresholdDb;  // umbral del compresor
        public float ratio;        // razón del compresor
        public float makeupDb;     // ganancia de compensación
        public float width;        // 1.0 = sin cambio, >1 más ancho

        public static Params forPreset(int preset, float intensity) {
            float i = Math.max(0f, Math.min(1f, intensity));
            float sub, bass, mud, pres, air, thr, ratio, width;
            switch (preset) {
                case PRESET_BASS:
                    sub = 4.0f; bass = 8.0f; mud = -1.0f; pres = 1.5f; air = 2.0f;
                    thr = -18f; ratio = 3.0f; width = 1.15f;
                    break;
                case PRESET_VOICE:
                    sub = 0.0f; bass = 2.0f; mud = -3.0f; pres = 4.5f; air = 3.0f;
                    thr = -22f; ratio = 3.5f; width = 1.10f;
                    break;
                case PRESET_SOFT:
                    sub = 1.0f; bass = 3.0f; mud = -1.0f; pres = 1.5f; air = 2.0f;
                    thr = -16f; ratio = 2.0f; width = 1.10f;
                    break;
                case PRESET_BOOST:
                default:
                    sub = 2.5f; bass = 6.0f; mud = -2.0f; pres = 3.0f; air = 4.0f;
                    thr = -20f; ratio = 3.2f; width = 1.30f;
                    break;
            }
            Params p = new Params();
            p.subDb = sub * i;
            p.bassDb = bass * i;
            p.mudDb = mud * i;
            p.presenceDb = pres * i;
            p.airDb = air * i;
            p.thresholdDb = thr;
            p.ratio = 1f + (ratio - 1f) * i;
            p.width = 1f + (width - 1f) * i;
            // Compensación: recupera ~55% de la reducción que sufre una señal a 0 dBFS.
            float reductionAtFullScale = -thr * (1f - 1f / p.ratio);
            p.makeupDb = reductionAtFullScale * 0.55f;
            return p;
        }
    }

    private static final float KNEE_DB = 6f;
    private static final float CEILING = 0.891f; // -1 dBFS

    private final int channels;
    private final Biquad[] chain;
    private final Biquad sideHighPass;
    private final boolean widen;
    private final float width;
    private final float thresholdDb;
    private final float ratio;
    private final float makeupDb;
    private final float attackCoef;
    private final float releaseCoef;
    private final float limiterRelease;

    private float env = 0f;
    private float limiterGain = 1f;

    /**
     * @param sampleRate frecuencia de muestreo en Hz
     * @param channels   1 (mono) o 2 (estéreo intercalado)
     */
    public AudioDsp(int sampleRate, int channels, Params p) {
        if (channels < 1 || channels > 2) {
            throw new IllegalArgumentException("Solo mono o estéreo");
        }
        this.channels = channels;
        double fs = sampleRate;
        double nyquistLimit = fs * 0.5 * 0.9;

        Biquad[] tmp = new Biquad[6];
        int n = 0;
        tmp[n++] = Biquad.highPass(fs, 28.0, 0.707);
        if (Math.abs(p.subDb) > 0.05f)
            tmp[n++] = Biquad.peaking(fs, 55.0, 0.9, p.subDb);
        if (Math.abs(p.bassDb) > 0.05f)
            tmp[n++] = Biquad.lowShelf(fs, 100.0, 0.9, p.bassDb);
        if (Math.abs(p.mudDb) > 0.05f)
            tmp[n++] = Biquad.peaking(fs, 320.0, 1.0, p.mudDb);
        if (Math.abs(p.presenceDb) > 0.05f && 3200.0 < nyquistLimit)
            tmp[n++] = Biquad.peaking(fs, 3200.0, 0.9, p.presenceDb);
        if (Math.abs(p.airDb) > 0.05f && 9000.0 < nyquistLimit)
            tmp[n++] = Biquad.highShelf(fs, 9000.0, 0.9, p.airDb);
        chain = new Biquad[n];
        System.arraycopy(tmp, 0, chain, 0, n);

        this.widen = channels == 2 && Math.abs(p.width - 1f) > 0.01f;
        this.width = p.width;
        this.sideHighPass = Biquad.highPass(fs, 150.0, 0.707);

        this.thresholdDb = p.thresholdDb;
        this.ratio = Math.max(1f, p.ratio);
        this.makeupDb = p.makeupDb;
        this.attackCoef = (float) Math.exp(-1.0 / (fs * 0.010));
        this.releaseCoef = (float) Math.exp(-1.0 / (fs * 0.150));
        this.limiterRelease = (float) Math.exp(-1.0 / (fs * 0.060));
    }

    /** Procesa en el lugar un bloque intercalado de {@code frames} cuadros. */
    public void process(float[] buf, int frames) {
        final boolean stereo = channels == 2;
        for (int f = 0; f < frames; f++) {
            int o = f * channels;
            float l = buf[o];
            float r = stereo ? buf[o + 1] : 0f;

            // 1) EQ
            for (int k = 0; k < chain.length; k++) {
                Biquad b = chain[k];
                l = b.process(0, l);
                if (stereo) r = b.process(1, r);
            }

            // 2) Compresor enlazado
            float peak = Math.abs(l);
            if (stereo) peak = Math.max(peak, Math.abs(r));
            float coef = peak > env ? attackCoef : releaseCoef;
            env = coef * env + (1f - coef) * peak;
            if (env < 1e-9f) env = 0f;
            float g = compressorGain(env);
            l *= g;
            r *= g;

            // 3) Ensanchado estéreo (graves siempre en mono)
            if (widen) {
                float m = (l + r) * 0.5f;
                float s = (l - r) * 0.5f;
                s = sideHighPass.process(0, s) * width;
                l = m + s;
                r = m - s;
            }

            // 4) Limitador (ataque instantáneo, liberación suave)
            float pk = Math.abs(l);
            if (stereo) pk = Math.max(pk, Math.abs(r));
            float target = pk > CEILING ? CEILING / pk : 1f;
            if (target < limiterGain) {
                limiterGain = target;
            } else {
                limiterGain = target + (limiterGain - target) * limiterRelease;
            }
            l *= limiterGain;
            r *= limiterGain;

            // Seguro final contra cualquier desborde
            buf[o] = clamp(l);
            if (stereo) buf[o + 1] = clamp(r);
        }
    }

    private float compressorGain(float level) {
        float lvlDb = 20f * (float) Math.log10(Math.max(level, 1e-6f));
        float over = lvlDb - thresholdDb;
        float slope = 1f / ratio - 1f;
        float gr;
        if (2f * over < -KNEE_DB) {
            gr = 0f;
        } else if (2f * Math.abs(over) <= KNEE_DB) {
            float x = over + KNEE_DB / 2f;
            gr = slope * x * x / (2f * KNEE_DB);
        } else {
            gr = slope * over;
        }
        return (float) Math.pow(10.0, (gr + makeupDb) / 20.0);
    }

    private static float clamp(float v) {
        return v > 1f ? 1f : (v < -1f ? -1f : v);
    }

    /** Filtro bicuadrático (fórmulas RBJ), estado independiente por canal. */
    static final class Biquad {
        private double b0 = 1, b1 = 0, b2 = 0, a1 = 0, a2 = 0;
        private final double[] z1 = new double[2];
        private final double[] z2 = new double[2];

        /** Copia el estado interno para cambiar coeficientes en vivo sin chasquidos. */
        void copyStateFrom(Biquad o) {
            z1[0] = o.z1[0];
            z1[1] = o.z1[1];
            z2[0] = o.z2[0];
            z2[1] = o.z2[1];
        }

        private void set(double nb0, double nb1, double nb2, double a0, double na1, double na2) {
            b0 = nb0 / a0;
            b1 = nb1 / a0;
            b2 = nb2 / a0;
            a1 = na1 / a0;
            a2 = na2 / a0;
        }

        /** Respuesta en frecuencia (dB) de este filtro a la frecuencia f. */
        double magnitudeDb(double fs, double f) {
            double w = 2 * Math.PI * f / fs;
            double c1 = Math.cos(w);
            double s1 = Math.sin(w);
            double c2 = Math.cos(2 * w);
            double s2 = Math.sin(2 * w);
            double nr = b0 + b1 * c1 + b2 * c2;
            double ni = -(b1 * s1 + b2 * s2);
            double dr = 1 + a1 * c1 + a2 * c2;
            double di = -(a1 * s1 + a2 * s2);
            double num = nr * nr + ni * ni;
            double den = dr * dr + di * di;
            return 10 * Math.log10(Math.max(1e-20, num / Math.max(1e-20, den)));
        }

        float process(int ch, float x) {
            double y = b0 * x + z1[ch];
            double nz1 = b1 * x - a1 * y + z2[ch];
            double nz2 = b2 * x - a2 * y;
            // Evita números denormales en silencios largos
            z1[ch] = (nz1 < 1e-25 && nz1 > -1e-25) ? 0.0 : nz1;
            z2[ch] = (nz2 < 1e-25 && nz2 > -1e-25) ? 0.0 : nz2;
            return (float) y;
        }

        static Biquad highPass(double fs, double f0, double q) {
            f0 = Math.min(f0, fs * 0.45);   // por encima de Nyquist el filtro sería inválido (NaN)
            double w0 = 2 * Math.PI * f0 / fs;
            double cos = Math.cos(w0);
            double alpha = Math.sin(w0) / (2 * q);
            Biquad b = new Biquad();
            b.set((1 + cos) / 2, -(1 + cos), (1 + cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
            return b;
        }

        static Biquad lowPass(double fs, double f0, double q) {
            f0 = Math.min(f0, fs * 0.45);   // por encima de Nyquist el filtro sería inválido (NaN)
            double w0 = 2 * Math.PI * f0 / fs;
            double cos = Math.cos(w0);
            double alpha = Math.sin(w0) / (2 * q);
            Biquad b = new Biquad();
            b.set((1 - cos) / 2, 1 - cos, (1 - cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
            return b;
        }

        /** Paso-todo de 2.º orden (RBJ). Con Q = 0,707 es la suma LP+HP de un cruce Linkwitz-Riley de 4.º orden. */
        static Biquad allPass(double fs, double f0, double q) {
            f0 = Math.min(f0, fs * 0.45);
            double w0 = 2 * Math.PI * f0 / fs;
            double cos = Math.cos(w0);
            double alpha = Math.sin(w0) / (2 * q);
            Biquad b = new Biquad();
            b.set(1 - alpha, -2 * cos, 1 + alpha, 1 + alpha, -2 * cos, 1 - alpha);
            return b;
        }

        static Biquad peaking(double fs, double f0, double q, double gainDb) {
            f0 = Math.min(f0, fs * 0.45);   // por encima de Nyquist el filtro sería inválido (NaN)
            double a = Math.pow(10, gainDb / 40);
            double w0 = 2 * Math.PI * f0 / fs;
            double cos = Math.cos(w0);
            double alpha = Math.sin(w0) / (2 * q);
            Biquad b = new Biquad();
            b.set(1 + alpha * a, -2 * cos, 1 - alpha * a, 1 + alpha / a, -2 * cos, 1 - alpha / a);
            return b;
        }

        static Biquad lowShelf(double fs, double f0, double slope, double gainDb) {
            f0 = Math.min(f0, fs * 0.45);   // por encima de Nyquist el filtro sería inválido (NaN)
            double a = Math.pow(10, gainDb / 40);
            double w0 = 2 * Math.PI * f0 / fs;
            double cos = Math.cos(w0);
            double sin = Math.sin(w0);
            double alpha = sin / 2 * Math.sqrt((a + 1 / a) * (1 / slope - 1) + 2);
            double t = 2 * Math.sqrt(a) * alpha;
            Biquad b = new Biquad();
            b.set(a * ((a + 1) - (a - 1) * cos + t),
                  2 * a * ((a - 1) - (a + 1) * cos),
                  a * ((a + 1) - (a - 1) * cos - t),
                  (a + 1) + (a - 1) * cos + t,
                  -2 * ((a - 1) + (a + 1) * cos),
                  (a + 1) + (a - 1) * cos - t);
            return b;
        }

        static Biquad highShelf(double fs, double f0, double slope, double gainDb) {
            f0 = Math.min(f0, fs * 0.45);   // por encima de Nyquist el filtro sería inválido (NaN)
            double a = Math.pow(10, gainDb / 40);
            double w0 = 2 * Math.PI * f0 / fs;
            double cos = Math.cos(w0);
            double sin = Math.sin(w0);
            double alpha = sin / 2 * Math.sqrt((a + 1 / a) * (1 / slope - 1) + 2);
            double t = 2 * Math.sqrt(a) * alpha;
            Biquad b = new Biquad();
            b.set(a * ((a + 1) + (a - 1) * cos + t),
                  -2 * a * ((a - 1) + (a + 1) * cos),
                  a * ((a + 1) + (a - 1) * cos - t),
                  (a + 1) - (a - 1) * cos + t,
                  2 * ((a - 1) - (a + 1) * cos),
                  (a + 1) - (a - 1) * cos - t);
            return b;
        }
    }
}
