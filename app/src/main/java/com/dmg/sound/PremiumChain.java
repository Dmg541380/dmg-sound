package com.dmg.sound;

/**
 * Cadena "Premium": compresor de 3 bandas (graves / medios / agudos) con división que suma
 * exactamente a la señal original, graves firmes con armónicos suaves, y foco de voz hecho
 * sobre el canal central (mid) para separar la voz de los instrumentos laterales.
 * Es la misma idea que usan los reproductores "fuertes": comprimir por bandas sube el volumen
 * percibido sin recortar, y los medios altos dan la inteligibilidad de la letra.
 */
final class PremiumChain {

    private static final float KNEE_DB = 6f;

    private final int fs;
    private final boolean stereo;

    // División en 3 bandas Linkwitz-Riley de 4.º orden (24 dB/oct). Antes era una resta con un
    // pasa-bajos de 2.º orden: la banda de medios recibía el bombo de 50 Hz a solo -6 dB y su
    // compresor bajaba la voz con cada golpe (pumping medido: -7 dB). Con LR4 la fuga es de -38 dB
    // y la suma de las 3 bandas sigue siendo plana en magnitud (paso-todo).
    private final AudioDsp.Biquad loA1, loA2, hiA1, hiA2;   // corte 150 Hz
    private final AudioDsp.Biquad loB1, loB2, hiB1, hiB2;   // corte 2,8 kHz
    private final AudioDsp.Biquad apB;                      // fase de la banda grave alineada con el corte de 2,8 kHz
    /** Multiplicador de los armónicos del grave según la salida (altavoz: más; audífonos: menos). */
    float harmRoute = 1f;
    private final AudioDsp.Biquad subHp;
    private final AudioDsp.Biquad harmHp;
    private final AudioDsp.Biquad harmLp;

    // foco de voz
    private AudioDsp.Biquad presence;
    private AudioDsp.Biquad mud;
    private AudioDsp.Biquad body;
    private AudioDsp.Biquad air;
    private AudioDsp.Biquad sideDip;

    // nivelación automática: mide la sonoridad (filtro tipo K) y acerca todas las canciones a un
    // mismo nivel fuerte, así un tema grabado bajito no suena menos potente que uno masterizado alto
    private final AudioDsp.Biquad kHp;
    private final AudioDsp.Biquad kShelf;
    private final float riseCoef;
    private final float fallCoef;
    private final float gUp;
    private final float gDown;
    private final float pkFall;
    private float pk;
    private float ms;
    private float agcDb;
    private float agcLin = 1f;
    private int agcTick;
    private static final float TARGET_DB = -15f;

    private final float[] env = new float[3];
    private final float[] att = new float[3];
    private final float[] rel = new float[3];
    private final int[] hold = new int[3];
    private final int[] holdLen = new int[3];
    private final float[] thr = {-26f, -24f, -32f};
    private final float[] maxRatio = {1.9f, 1.7f, 1.4f};
    private final float[] ratio = new float[3];
    private final float[] makeup = new float[3];

    private float bassDb;
    private float harmAmt;
    private float voice;
    private float width = 1f;
    private final AudioDsp.Biquad sideHp;
    private float punch;
    private final float[] rvb;
    private int rp;
    private final int r2;
    private float trim = 1f;
    private boolean active;

    // limitador propio de la banda grave: así un golpe de bombo no baja el volumen de la voz
    // (antes el limitador final bajaba toda la mezcla y la voz "se perdía" al subir los graves)
    private final LookaheadLimiter bassLim;
    private final float[] dlyL;
    private final float[] dlyR;
    private int dlyPos;
    private static final float BASS_CEIL = 0.5f;
    /**
     * Cuerpo del grave (+2,4 dB). El cruce anterior (resta con pasa-bajos de 2.º orden más el
     * pasa-altos de 26 Hz) sumaba por interferencia de fase ≈ +2,3 dB entre 50 y 125 Hz. Con el cruce
     * LR4 esa suma desaparece; se repone aquí de forma explícita y limpia para no perder grave.
     */
    private static final float LOW_BODY_DB = 2.4f;
    /**
     * Ataque del compresor de graves y liberación de su limitador, elegidos midiendo la forma de un
     * bombo (caída a 200 ms) y la THD a 60 Hz: 40/500 ms conserva mejor el golpe que 20/320 (antes)
     * sin cambiar la THD. Una liberación corta (140 ms) inflaba la cola del bombo.
     */
    static double BASS_ATTACK_MS = 40.0;
    static double BASS_LIM_RELEASE_MS = 500.0;

    float outL;
    float outR;

    PremiumChain(int sampleRate, boolean stereo) {
        this.fs = sampleRate;
        this.stereo = stereo;
        kHp = AudioDsp.Biquad.highPass(sampleRate, 35.0, 0.707);
        kShelf = AudioDsp.Biquad.highShelf(sampleRate, 2200.0, 0.8, 2.0);
        pkFall = (float) Math.exp(-1.0 / (sampleRate * 6.0));
        riseCoef = (float) Math.exp(-1.0 / (sampleRate * 0.4));
        fallCoef = (float) Math.exp(-1.0 / (sampleRate * 2.5));
        gUp = (float) Math.exp(-64.0 / (sampleRate * 1.5));
        gDown = (float) Math.exp(-64.0 / (sampleRate * 1.2));
        loA1 = AudioDsp.Biquad.lowPass(sampleRate, 150.0, 0.7071);
        loA2 = AudioDsp.Biquad.lowPass(sampleRate, 150.0, 0.7071);
        hiA1 = AudioDsp.Biquad.highPass(sampleRate, 150.0, 0.7071);
        hiA2 = AudioDsp.Biquad.highPass(sampleRate, 150.0, 0.7071);
        loB1 = AudioDsp.Biquad.lowPass(sampleRate, 2800.0, 0.7071);
        loB2 = AudioDsp.Biquad.lowPass(sampleRate, 2800.0, 0.7071);
        hiB1 = AudioDsp.Biquad.highPass(sampleRate, 2800.0, 0.7071);
        hiB2 = AudioDsp.Biquad.highPass(sampleRate, 2800.0, 0.7071);
        apB = AudioDsp.Biquad.allPass(sampleRate, 2800.0, 0.7071);
        subHp = AudioDsp.Biquad.highPass(sampleRate, 26.0, 0.707);
        harmHp = AudioDsp.Biquad.highPass(sampleRate, 130.0, 0.707);
        harmLp = AudioDsp.Biquad.lowPass(sampleRate, 420.0, 0.707);
        // ataque del grave 30 ms (antes 20): deja pasar el golpe del bombo antes de comprimir
        double[] a = {BASS_ATTACK_MS, 4.0, 1.5};
        double[] r = {220.0, 90.0, 60.0};
        for (int i = 0; i < 3; i++) {
            att[i] = (float) Math.exp(-1.0 / (sampleRate * a[i] / 1000.0));
            rel[i] = (float) Math.exp(-1.0 / (sampleRate * r[i] / 1000.0));
        }
        double[] h = {25.0, 5.0, 1.0};   // graves desde 26 Hz, medios desde 150 Hz, agudos desde 2,8 kHz
        for (int i = 0; i < 3; i++) holdLen[i] = Math.max(1, (int) (sampleRate * h[i] / 1000.0));
        sideHp = AudioDsp.Biquad.highPass(sampleRate, 180.0, 0.707);
        rvb = new float[(int) (sampleRate * 0.0173) + 1];
        r2 = (int) (sampleRate * 0.0097);
        // liberación 140 ms (antes 320): tras un golpe la ganancia vuelve antes y la cola no se infla
        // (la ventana de 26 ms sigue cubriendo un ciclo de 40 Hz: sin deformar la onda)
        bassLim = new LookaheadLimiter(sampleRate, 26.0, BASS_LIM_RELEASE_MS);
        int dn = Math.max(8, (int) Math.round(sampleRate * 26.0 / 1000.0));
        dlyL = new float[dn];
        dlyR = new float[dn];
        configure(0f, 0f, 0f, 0f);
    }

    /** punch: fuerza y volumen; bass: graves firmes; voice: foco de voz (todo 0..1). */
    void configure(float punch, float bass, float voice, float width) {
        // curva de respuesta: el último tramo de cada control suma menos, así el 100 % no se vuelve áspero
        punch *= 1f - 0.2f * punch;
        bass *= 1f - 0.2f * bass;
        voice *= 1f - 0.2f * voice;
        width *= 1f - 0.2f * width;
        this.width = 1f + 0.8f * width;
        this.punch = punch;
        this.voice = voice;
        this.bassDb = 3.8f * bass;
        this.harmAmt = 0.11f * bass;
        active = punch > 0.01f || bass > 0.01f || voice > 0.01f || this.width > 1.01f;
        for (int i = 0; i < 3; i++) {
            ratio[i] = 1f + (maxRatio[i] - 1f) * punch;
            float red = -thr[i] * (1f - 1f / ratio[i]);
            makeup[i] = red * (i == 0 ? 0.35f : 0.7f);
        }
        // Voz adelante de verdad: sube el cuerpo y la inteligibilidad (0,8-4 kHz) y limpia el barro
        // de 250-400 Hz donde el grave tapa la voz; el brillo del aire se suma poco
        presence = AudioDsp.Biquad.peaking(fs, 2600.0, 0.7, 4.0 * voice);
        body = AudioDsp.Biquad.peaking(fs, 900.0, 0.8, 1.6 * voice);
        mud = AudioDsp.Biquad.peaking(fs, 320.0, 1.0, -2.2 * voice - 0.8 * bass);
        air = AudioDsp.Biquad.highShelf(fs, 9000.0, 0.8, 0.8 * voice + 0.8 * punch);
        sideDip = AudioDsp.Biquad.peaking(fs, 1600.0, 0.7, -1.5 * voice);
    }

    boolean active() {
        return active;
    }

    private float gain(int band, float level) {
        float lvlDb = 20f * (float) Math.log10(Math.max(level, 1e-6f));
        float over = lvlDb - thr[band];
        float slope = 1f / ratio[band] - 1f;
        float gr;
        if (2f * over < -KNEE_DB) gr = 0f;
        else if (2f * Math.abs(over) <= KNEE_DB) {
            float x = over + KNEE_DB / 2f;
            gr = slope * x * x / (2f * KNEE_DB);
        } else gr = slope * over;
        return (float) Math.pow(10.0, (gr + makeup[band]) / 20.0);
    }

    private float follow(int b, float peak) {
        // retención de pico de medio ciclo de la frecuencia más baja de cada banda: en régimen
        // estable la envolvente queda plana y la ganancia no ondula con la forma de onda
        if (peak > env[b]) {
            env[b] = att[b] * env[b] + (1f - att[b]) * peak;
            hold[b] = holdLen[b];
        } else if (hold[b] > 0) {
            hold[b]--;
        } else {
            env[b] = rel[b] * env[b] + (1f - rel[b]) * peak;
        }
        if (env[b] < 1e-9f) env[b] = 0f;
        return env[b];
    }

    void process(float l, float r) {
        if (!active) {
            outL = l;
            outR = r;
            return;
        }
        // --- nivelación automática (ganancia lenta; el limitador final protege los picos)
        float ip = Math.max(Math.abs(l), stereo ? Math.abs(r) : 0f);
        pk = ip > pk ? pk + (ip - pk) * 0.00002f * (44100f / fs) : pkFall * pk + (1f - pkFall) * ip;
        float kx = kShelf.process(0, kHp.process(0, stereo ? (l + r) * 0.5f : l));
        float k2 = kx * kx;
        ms = (k2 > ms ? riseCoef : fallCoef) * ms + (1f - (k2 > ms ? riseCoef : fallCoef)) * k2;
        if (++agcTick >= 64) {
            agcTick = 0;
            float lev = 10f * (float) Math.log10(ms + 1e-12f);
            if (lev > -55f) {
                float pkDb = 20f * (float) Math.log10(pk + 1e-9f);
                // sin margen no se sube: un grave que ya llega al tope no debe empujarse al limitador
                float cap = Math.min(6f, 6f - pkDb);
                float want = Math.max(0f, Math.min(cap, TARGET_DB - lev)) * punch;
                float c = want > agcDb ? gUp : gDown;
                agcDb = want + (agcDb - want) * c;
                agcLin = (float) Math.pow(10.0, agcDb / 20.0);
            }
        }
        l *= agcLin;
        r *= agcLin;

        // --- división LR4: grave = LP(150); resto = HP(150) → medios = LP(2,8k), agudos = HP(2,8k);
        //     el grave pasa por el paso-todo de 2,8 kHz para que la suma quede plana
        float loL = apB.process(0, subHp.process(0, loA2.process(0, loA1.process(0, l))));
        float loR = stereo ? apB.process(1, subHp.process(1, loA2.process(1, loA1.process(1, r)))) : 0f;
        float restL = hiA2.process(0, hiA1.process(0, l));
        float restR = stereo ? hiA2.process(1, hiA1.process(1, r)) : 0f;
        float midL = loB2.process(0, loB1.process(0, restL));
        float midR = stereo ? loB2.process(1, loB1.process(1, restR)) : 0f;
        float hiL = hiB2.process(0, hiB1.process(0, restL));
        float hiR = stereo ? hiB2.process(1, hiB1.process(1, restR)) : 0f;

        // --- compresión por bandas (detector enlazado en estéreo)
        float pl = Math.abs(loL);
        float pm = Math.abs(midL);
        float ph = Math.abs(hiL);
        if (stereo) {
            pl = Math.max(pl, Math.abs(loR));
            pm = Math.max(pm, Math.abs(midR));
            ph = Math.max(ph, Math.abs(hiR));
        }
        float gl = gain(0, follow(0, pl));
        float gm = gain(1, follow(1, pm));
        float gh = gain(2, follow(2, ph));

        float bassMul = (float) Math.pow(10.0, (bassDb + LOW_BODY_DB) / 20.0);
        loL *= gl * bassMul;
        midL *= gm;
        hiL *= gh;
        if (stereo) {
            loR *= gl * bassMul;
            midR *= gm;
            hiR *= gh;
        }

        // --- armónicos suaves del grave (se oyen en bocinas chicas)
        if (harmAmt * harmRoute > 0.001f) {
            float mono = stereo ? (loL + loR) * 0.5f : loL;
            // bajo virtual (fundamental ausente): tanh da armónicos impares y el rectificador, pares;
            // el pasa-altos de 130 Hz quita el nivel continuo y deja solo lo que el oído lee como grave
            float h = 0.7f * (float) Math.tanh(1.5 * mono) + 0.45f * Math.abs(mono);
            h = harmLp.process(0, harmHp.process(0, h)) * harmAmt * harmRoute;
            loL += h;
            if (stereo) loR += h;
        }

        // grave con su propio limitador; medios y agudos se retrasan lo mismo (alineados)
        float ml = midL + hiL;
        float mr = stereo ? midR + hiR : 0f;
        bassLim.process(loL, loR, BASS_CEIL);
        float dl = dlyL[dlyPos];
        float dr = dlyR[dlyPos];
        dlyL[dlyPos] = ml;
        dlyR[dlyPos] = mr;
        dlyPos = (dlyPos + 1) % dlyL.length;
        float yl = bassLim.outL + dl;
        float yr = stereo ? bassLim.outR + dr : 0f;

        // --- foco de voz sobre el canal central (suave: la voz adelante, sin quitar medios)
        if (voice > 0.01f || punch > 0.01f || width > 1.01f) {
            if (stereo) {
                float m = (yl + yr) * 0.5f;
                float s = (yl - yr) * 0.5f;
                m = air.process(0, mud.process(0, body.process(0, presence.process(0, m))));
                s = sideDip.process(0, s);
                // espacio: se abre el lateral solo por encima de 180 Hz (el grave sigue centrado)
                float sh = sideHp.process(0, s);
                s += sh * (width - 1f);
                // reflexiones tempranas solo en el lateral (sala virtual, la voz central no se toca):
                // dan sensación de espacio "fuera de la cabeza" sin ensuciar el mono
                float refl = 0.3f * (width - 1f);
                if (refl > 0.001f) {
                    float d1 = rvb[rp];
                    float d2 = rvb[(rp + rvb.length - r2) % rvb.length];
                    rvb[rp] = sh;
                    rp = (rp + 1) % rvb.length;
                    s += refl * (0.7f * d1 - 0.5f * d2);
                }
                yl = m + s;
                yr = m - s;
            } else {
                yl = air.process(0, mud.process(0, body.process(0, presence.process(0, yl))));
            }
        }
        outL = yl * trim;
        outR = stereo ? yr * trim : 0f;
    }
}
