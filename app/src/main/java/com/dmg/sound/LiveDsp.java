package com.dmg.sound;

import java.util.Arrays;

/**
 * Cadena de audio en tiempo real del reproductor (Java puro).
 *
 * preamp -> ecualizador de 10 bandas (+ curvas "boost" y "graves") -> compresor
 * -> ensanchado estéreo 3D (graves en mono) -> limitador a -1 dBFS.
 *
 * Los ajustes se leen en cada bloque desde una fuente compartida, así que mover un
 * control en la interfaz se oye al instante.
 */
final class LiveDsp {

    interface Source {
        Settings get();
    }

    /** Ecualizador de 15 bandas (dos tercios de octava, de 25 Hz a 16 kHz). */
    static final int BANDS = 15;
    static final double[] FREQS = {25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000};
    private static final double[] OLD_FREQS = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};

    /** Pasa una curva de 10 bandas a las 15 nuevas (interpolando en frecuencia logarítmica). */
    static float[] from10(float[] g) {
        float[] o = new float[BANDS];
        for (int i = 0; i < BANDS; i++) {
            double f = FREQS[i];
            if (f <= OLD_FREQS[0]) {
                o[i] = g[0];
                continue;
            }
            if (f >= OLD_FREQS[9]) {
                o[i] = g[9];
                continue;
            }
            int k = 0;
            while (k < 8 && OLD_FREQS[k + 1] < f) k++;
            double t = Math.log(f / OLD_FREQS[k]) / Math.log(OLD_FREQS[k + 1] / OLD_FREQS[k]);
            o[i] = (float) (g[k] + (g[k + 1] - g[k]) * t);
        }
        return o;
    }

    /** Curva del "boost estilo TikTok" a intensidad 1 (dB por banda). */
    static final float[] BOOST_CURVE = from10(new float[]{2.5f, 4f, 5f, -1f, -2f, -0.5f, 1f, 3f, 3.5f, 4f});
    /** Curva de "graves extra" a intensidad 1 (dB por banda). */
    static final float[] BASS_CURVE = from10(new float[]{5f, 6f, 4f, 1f, 0f, 0f, 0f, 0f, 0f, 0f});

    /** Techo de salida por defecto (dBFS). */
    static final float DEFAULT_CEILING_DB = -1.5f;

    /** Ajustes inmutables: cada cambio crea un objeto nuevo. */
    static final class Settings {
        final boolean enabled;
        final float[] eq;
        final float preampDb;
        final float boost;
        final float bass;
        final float spatial;
        /** Techo del limitador final en dBFS (más bajo = más margen para efectos del sistema). */
        final float ceilingDb;
        /** Volumen turbo: 0 = normal, 1 = +9 dB sobre el 100 % (≈ 180 % de amplitud). */
        final float power;
        /** Bajos profundos: refuerzo de subgraves protegido + armónicos que se oyen en cualquier bocina. */
        final float deep;
        /** Espacial inmersivo para audífonos (altavoces virtuales + sala). */
        final float immersive;

        Settings(boolean enabled, float[] eq, float preampDb, float boost, float bass, float spatial) {
            this(enabled, eq, preampDb, boost, bass, spatial, DEFAULT_CEILING_DB, 0f, 0f, 0f);
        }

        Settings(boolean enabled, float[] eq, float preampDb, float boost, float bass,
                 float spatial, float ceilingDb) {
            this(enabled, eq, preampDb, boost, bass, spatial, ceilingDb, 0f, 0f, 0f);
        }

        Settings(boolean enabled, float[] eq, float preampDb, float boost, float bass,
                 float spatial, float ceilingDb, float power, float deep, float immersive) {
            this.enabled = enabled;
            this.eq = Arrays.copyOf(eq, BANDS);
            this.preampDb = preampDb;
            this.boost = boost;
            this.bass = bass;
            this.spatial = spatial;
            this.ceilingDb = ceilingDb;
            this.power = power;
            this.deep = deep;
            this.immersive = immersive;
        }

        Settings withEnabled(boolean v) {
            return new Settings(v, eq, preampDb, boost, bass, spatial, ceilingDb, power, deep, immersive);
        }

        Settings withEq(int band, float db) {
            float[] e = Arrays.copyOf(eq, BANDS);
            e[band] = db;
            return new Settings(enabled, e, preampDb, boost, bass, spatial, ceilingDb, power, deep, immersive);
        }

        Settings withEqAll(float[] e) {
            return new Settings(enabled, e, preampDb, boost, bass, spatial, ceilingDb, power, deep, immersive);
        }

        Settings withPreamp(float db) {
            return new Settings(enabled, eq, db, boost, bass, spatial, ceilingDb, power, deep, immersive);
        }

        Settings withBoost(float v) {
            return new Settings(enabled, eq, preampDb, v, bass, spatial, ceilingDb, power, deep, immersive);
        }

        Settings withBass(float v) {
            return new Settings(enabled, eq, preampDb, boost, v, spatial, ceilingDb, power, deep, immersive);
        }

        Settings withSpatial(float v) {
            return new Settings(enabled, eq, preampDb, boost, bass, v, ceilingDb, power, deep, immersive);
        }

        Settings withCeiling(float db) {
            return new Settings(enabled, eq, preampDb, boost, bass, spatial, db, power, deep, immersive);
        }

        Settings withPower(float v) {
            return new Settings(enabled, eq, preampDb, boost, bass, spatial, ceilingDb, v, deep, immersive);
        }

        Settings withDeep(float v) {
            return new Settings(enabled, eq, preampDb, boost, bass, spatial, ceilingDb, power, v, immersive);
        }

        Settings withImmersive(float v) {
            return new Settings(enabled, eq, preampDb, boost, bass, spatial, ceilingDb, power, deep, v);
        }

        /** Respuesta total aproximada (dB) en cada banda: EQ + curvas de boost y graves. */
        float[] totalResponse() {
            float[] t = new float[BANDS];
            for (int i = 0; i < BANDS; i++) {
                t[i] = eq[i] + BOOST_CURVE[i] * boost + BASS_CURVE[i] * bass;
            }
            return t;
        }
    }

    private static final float KNEE_DB = 6f;

    private final Source source;
    private final int fs;
    private final int channels;
    private final AudioDsp.Biquad[] bands = new AudioDsp.Biquad[BANDS];
    private final AudioDsp.Biquad sideHighPass;
    private final float attackCoef;
    private final float releaseCoef;
    /** Retención de pico del compresor: 25 ms cubren medio ciclo de un grave de 20 Hz. */
    private final int holdLen;
    private int holdLeft;
    private final AudioDsp.Biquad subHp1;
    private final AudioDsp.Biquad subHp2;
    private final AudioDsp.Biquad lowA;
    private final AudioDsp.Biquad harmHp;
    private final AudioDsp.Biquad harmHp2;
    private final AudioDsp.Biquad harmLp;
    private final PremiumChain premium;
    // Limitador en 2 bandas: el grave necesita una ventana más larga que su ciclo (40 Hz = 25 ms);
    // si el limitador cambia la ganancia dentro de un ciclo, deforma la onda ("burrrr").
    private final LookaheadLimiter limLo;
    private final LookaheadLimiter limHi;
    private final LookaheadLimiter limSafe;
    private final AudioDsp.Biquad splitLp;
    private final float[] dlyL;
    private final float[] dlyR;
    private int dlyPos;
    private float pushGain = 1f;
    /** Pasa-altos de 4.º orden (150 Hz) del detector del compresor «boost»: el bombo ya no baja la voz. */
    private final AudioDsp.Biquad scHp;
    private final AudioDsp.Biquad scHp2;
    /** Protección del altavoz del teléfono: pasa-altos de 4.º orden en 110 Hz antes del limitador. */
    private final AudioDsp.Biquad spk1;
    private final AudioDsp.Biquad spk2;
    private int routeApplied = -1;
    private boolean speaker;

    /** Cadena a usar: 1 = Hi-Fi, 2 = POWER, -1 = la que marque HifiSettings.mode. */
    int chain = -1;
    private HifiChain hifi;
    private HeadphoneEq.Profile hpApplied;
    private AudioDsp.Biquad[] hpBands = new AudioDsp.Biquad[0];
    private float hpGain = 1f;

    private Settings applied;
    private boolean enabled;
    private float preGain = 1f;
    private boolean comp;
    private float thresholdDb = -20f;
    private float ratio = 1f;
    private float makeupDb;
    private float ceiling = 0.891f;
    private boolean widen;
    private float width = 1f;

    private boolean deepOn;
    private float lowMul = 1f;
    private float harmAmt;
    private boolean immersiveOn;
    private float powerGain = 1f;
    private boolean wasEnabled;

    private float env;

    LiveDsp(int sampleRate, int channels, Source source) {
        if (channels < 1 || channels > 2) throw new IllegalArgumentException("Solo mono o estéreo");
        this.fs = sampleRate;
        this.channels = channels;
        this.source = source;
        this.sideHighPass = AudioDsp.Biquad.highPass(sampleRate, 150.0, 0.707);
        this.attackCoef = (float) Math.exp(-1.0 / (sampleRate * 0.010));
        this.releaseCoef = (float) Math.exp(-1.0 / (sampleRate * 0.150));
        this.holdLen = Math.max(1, (int) (sampleRate * 0.025));
        // Filtros del bajo profundo: corte de subsónicos (4.º orden a 22 Hz), banda de graves < 120 Hz
        // (se le suma refuerzo, sin tocar el resto) y banda de armónicos 125-420 Hz
        this.subHp1 = AudioDsp.Biquad.highPass(sampleRate, 22.0, 0.5412);
        this.subHp2 = AudioDsp.Biquad.highPass(sampleRate, 22.0, 1.3066);
        this.lowA = AudioDsp.Biquad.lowPass(sampleRate, 120.0, 0.707);
        this.harmHp = AudioDsp.Biquad.highPass(sampleRate, 125.0, 0.5412);
        this.harmHp2 = AudioDsp.Biquad.highPass(sampleRate, 125.0, 1.3066);
        this.harmLp = AudioDsp.Biquad.lowPass(sampleRate, 420.0, 0.707);
        this.premium = new PremiumChain(sampleRate, channels == 2);
        this.limLo = new LookaheadLimiter(sampleRate, 30.0, 350.0);
        this.limHi = new LookaheadLimiter(sampleRate, 5.0, 120.0);
        this.limSafe = new LookaheadLimiter(sampleRate, 24.0, 220.0);
        this.limSafe.truePeak = true;
        this.hifi = new HifiChain(sampleRate, channels);
        this.splitLp = AudioDsp.Biquad.lowPass(sampleRate, 160.0, 0.707);
        this.scHp = AudioDsp.Biquad.highPass(sampleRate, 150.0, 0.7071);
        this.scHp2 = AudioDsp.Biquad.highPass(sampleRate, 150.0, 0.7071);
        this.spk1 = AudioDsp.Biquad.highPass(sampleRate, OutputRoute.SPEAKER_HP_HZ, 0.7071);
        this.spk2 = AudioDsp.Biquad.highPass(sampleRate, OutputRoute.SPEAKER_HP_HZ, 0.7071);
        int dn = Math.max(1, (int) Math.round(sampleRate * 0.025));
        this.dlyL = new float[dn];
        this.dlyR = new float[dn];
    }

    private void apply(Settings s) {
        applied = s;
        enabled = s.enabled;

        double nyquist = fs * 0.45;
        float maxGain = 0f;
        for (int i = 0; i < BANDS; i++) {
            float g = s.eq[i] + BOOST_CURVE[i] * s.boost + BASS_CURVE[i] * s.bass;
            if (g > maxGain) maxGain = g;
            double f = i == 0 ? 45.0 : (i == BANDS - 1 ? 12000.0 : FREQS[i]);
            AudioDsp.Biquad nb = null;
            if (Math.abs(g) > 0.05f && f < nyquist) {
                if (i == 0) nb = AudioDsp.Biquad.lowShelf(fs, f, 0.9, g);
                else if (i == BANDS - 1) nb = AudioDsp.Biquad.highShelf(fs, f, 0.9, g);
                else nb = AudioDsp.Biquad.peaking(fs, f, 1.7, g);
                if (bands[i] != null) nb.copyStateFrom(bands[i]);
            }
            bands[i] = nb;
        }

        // Margen suave: el limitador final es quien evita saturar, así que subir
        // graves o EQ nunca debe sentirse como bajar el volumen general.
        float preDb = s.preampDb - maxGain * 0.2f;
        preGain = (float) Math.pow(10.0, preDb / 20.0);

        comp = s.boost > 0.01f;
        ratio = 1f + 2.2f * s.boost;
        float reduction = -thresholdDb * (1f - 1f / ratio);
        makeupDb = comp ? reduction * 0.55f : 0f;

        ceiling = (float) Math.pow(10.0, Math.max(-12f, Math.min(0f, s.ceilingDb)) / 20.0);
        widen = channels == 2 && s.spatial > 0.01f;
        width = 1f + 0.7f * s.spatial;

        premium.configure(s.power, s.deep, s.immersive, s.spatial);
        // De 70 % a 100 % se empuja más el limitador (+3 dB): más fuerte, algo más denso
        pushGain = 1f;
        if (s.enabled && !wasEnabled) { limLo.reset(); limHi.reset(); limSafe.reset(); };
        wasEnabled = s.enabled;
    }

    /** Procesa en el lugar un bloque intercalado de {@code frames} cuadros. */
    void process(float[] buf, int frames) {
        process(buf, frames, false);
    }

    /** force = procesa aunque el motor esté apagado (para el fundido de salida al pasar a PURE). */
    void process(float[] buf, int frames, boolean force) {
        Settings s = source.get();
        if (s != applied) apply(s);
        HeadphoneEq.Profile hp = HeadphoneEq.active();
        if (hp != hpApplied) {
            hpApplied = hp;
            AudioDsp.Biquad[] nb = hp == null ? new AudioDsp.Biquad[0] : HeadphoneEq.build(hp, fs);
            // se conserva el estado de los filtros al editar en vivo (sin chasquidos)
            for (int k = 0; k < nb.length && k < hpBands.length; k++) nb[k].copyStateFrom(hpBands[k]);
            hpBands = nb;
            hpGain = hp == null ? 1f : (float) Math.pow(10.0, Math.max(-20f, Math.min(10f, hp.preampDb)) / 20.0);
        }
        int route = OutputRoute.route;
        if (route != routeApplied) {
            routeApplied = route;
            speaker = route == OutputRoute.SPEAKER;
            premium.harmRoute = OutputRoute.harmonicsFactor(route);
        }
        if (!enabled && !force) return;
        if ((chain >= 0 ? chain == 1 : HifiSettings.mode == HifiSettings.HIFI)) {
            hifi.process(buf, frames);
            return;
        }
        float blockComp = 1f;
        limSafe.minGain = 1f;

        final boolean stereo = channels == 2;
        for (int f = 0; f < frames; f++) {
            int o = f * channels;
            float l = buf[o] * preGain * hpGain;
            float r = stereo ? buf[o + 1] * preGain * hpGain : 0f;

            // Corrección AutoEq del audífono (exacta, antes de todo lo demás)
            for (int k = 0; k < hpBands.length; k++) {
                AudioDsp.Biquad b = hpBands[k];
                l = b.process(0, l);
                if (stereo) r = b.process(1, r);
            }

            for (int k = 0; k < BANDS; k++) {
                AudioDsp.Biquad b = bands[k];
                if (b == null) continue;
                l = b.process(0, l);
                if (stereo) r = b.process(1, r);
            }

            if (comp) {
                // el detector no escucha el grave (< 150 Hz): un bombo no debe bajar la voz
                float peak = Math.abs(scHp2.process(0, scHp.process(0, l)));
                if (stereo) peak = Math.max(peak, Math.abs(scHp2.process(1, scHp.process(1, r))));
                // retención de pico: sin ella la envolvente cae entre crestas de un grave y la
                // ganancia ondula al ritmo de la onda (distorsión armónica medida en el arnés)
                if (peak > env) {
                    env = attackCoef * env + (1f - attackCoef) * peak;
                    holdLeft = holdLen;
                } else if (holdLeft > 0) {
                    holdLeft--;
                } else {
                    env = releaseCoef * env + (1f - releaseCoef) * peak;
                }
                if (env < 1e-9f) env = 0f;
                float g = compressorGain(env);
                if (g < blockComp) blockComp = g;
                l *= g;
                r *= g;
            }

            if (premium.active()) {
                premium.process(l, r);
                l = premium.outL;
                r = stereo ? premium.outR : 0f;
            }

            // (v9.0) Sin recortador suave: medido con música sintética, daba +0,1 dB de sonoridad a
            // cambio de THD de -17 a -23 dB en voces y platillos fuertes. El limitador true-peak con
            // anticipación hace el mismo trabajo sin distorsión.
            // Altavoz del teléfono: lo que está por debajo de ~110 Hz no suena, pero gastaría margen del
            // limitador (que entonces baja todo lo demás). El grave sigue presente por sus armónicos.
            if (speaker) {
                l = spk2.process(0, spk1.process(0, l));
                if (stereo) r = spk2.process(1, spk1.process(1, r));
            }
            // Limitador de una sola banda con ventana de 24 ms (casi un ciclo de un grave de 40 Hz):
            // la ganancia cambia suave, no deforma el bajo y no recorta nada de los medios
            limSafe.process(l, r, ceiling);
            buf[o] = clamp(limSafe.outL);
            if (stereo) buf[o + 1] = clamp(limSafe.outR);
        }
        Meters.compGrDb = comp ? Math.min(0f, Meters.db(blockComp) - makeupDb) : 0f;
        float lg = Meters.db(limSafe.minGain);
        Meters.limGrDb = lg > -0.05f ? 0f : lg;
    }

    /** Tope suave del grave: se redondea en vez de recortarse (tanh). */
    private static float softLimit(float x) {
        final float t = 0.7f;
        return t * (float) Math.tanh(x / t);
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
}
