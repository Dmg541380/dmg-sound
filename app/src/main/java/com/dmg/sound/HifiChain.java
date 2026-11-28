package com.dmg.sound;

/**
 * Cadena Hi-Fi modular (sin efectos "de marketing"):
 * entrada → preamp con headroom → corrección AutoEq → EQ paramétrico → realce de graves →
 * compresor → limitador true-peak → salida. Cada etapa se puede apagar y todo se reconfigura
 * sin reservar memoria en el callback de audio.
 */
final class HifiChain {

    private final int fs;
    private final boolean stereo;
    private final DynComp comp;
    private final BassEnhancer bass;
    private final LookaheadLimiter lim;

    private HeadphoneEq.Profile hpApplied;
    private HeadphoneEq.Profile peqApplied;
    private int versionApplied = -1;
    private AudioDsp.Biquad[] hp = new AudioDsp.Biquad[0];
    private AudioDsp.Biquad[] peq = new AudioDsp.Biquad[0];
    private float preGain = 1f;
    private float ceiling = 0.89f;
    private boolean doPeq;
    private boolean doComp;
    private boolean doBass;
    private final AudioDsp.Biquad scHp;
    private final AudioDsp.Biquad spk1;
    private final AudioDsp.Biquad spk2;

    HifiChain(int sampleRate, int channels) {
        fs = sampleRate;
        stereo = channels == 2;
        comp = new DynComp(sampleRate);
        bass = new BassEnhancer(sampleRate);
        lim = new LookaheadLimiter(sampleRate, 5.0, 150.0);
        lim.truePeak = true;
        scHp = AudioDsp.Biquad.highPass(sampleRate, 120.0, 0.7071);
        spk1 = AudioDsp.Biquad.highPass(sampleRate, OutputRoute.SPEAKER_HP_HZ, 0.7071);
        spk2 = AudioDsp.Biquad.highPass(sampleRate, OutputRoute.SPEAKER_HP_HZ, 0.7071);
    }

    void reset() {
        comp.reset();
        bass.reset();
        lim.reset();
    }

    private void refresh() {
        HeadphoneEq.Profile h = HeadphoneEq.active();
        HeadphoneEq.Profile p = HifiSettings.peq();
        int v = HifiSettings.version;
        boolean changed = h != hpApplied || p != peqApplied || v != versionApplied;
        if (!changed) return;
        if (h != hpApplied) {
            AudioDsp.Biquad[] nb = h == null ? new AudioDsp.Biquad[0] : HeadphoneEq.build(h, fs);
            for (int k = 0; k < nb.length && k < hp.length; k++) nb[k].copyStateFrom(hp[k]);
            hp = nb;
            hpApplied = h;
        }
        if (p != peqApplied) {
            AudioDsp.Biquad[] nb = HeadphoneEq.build(p, fs);
            for (int k = 0; k < nb.length && k < peq.length; k++) nb[k].copyStateFrom(peq[k]);
            peq = nb;
            peqApplied = p;
        }
        versionApplied = v;
        doPeq = HifiSettings.peqOn;
        doComp = HifiSettings.compOn;
        doBass = HifiSettings.bassOn;
        // preamp total = preamp del perfil de audífonos + preamp del EQ propio
        float pre = (h != null ? h.preampDb : 0f) + (doPeq ? p.preampDb : 0f);
        preGain = (float) Math.pow(10.0, Math.max(-24f, Math.min(12f, pre)) / 20.0);
        comp.configure(HifiSettings.compThresholdDb, HifiSettings.compRatio, HifiSettings.compAttackMs,
                HifiSettings.compReleaseMs, HifiSettings.compKneeDb, HifiSettings.compMakeupDb);
        bass.configure(HifiSettings.bassFreq, HifiSettings.bassAmount);
        ceiling = (float) Math.pow(10.0, Math.max(-12f, Math.min(-0.1f, HifiSettings.ceilingDb)) / 20.0);
    }

    /** Procesa un bloque intercalado en el lugar. */
    void process(float[] buf, int frames) {
        refresh();
        comp.blockMinGr = 0f;
        lim.minGain = 1f;
        final int ch = stereo ? 2 : 1;
        final boolean speaker = OutputRoute.route == OutputRoute.SPEAKER;
        for (int f = 0; f < frames; f++) {
            int o = f * ch;
            float l = buf[o] * preGain;
            float r = stereo ? buf[o + 1] * preGain : 0f;
            for (int k = 0; k < hp.length; k++) {
                AudioDsp.Biquad b = hp[k];
                l = b.process(0, l);
                if (stereo) r = b.process(1, r);
            }
            if (doPeq) {
                for (int k = 0; k < peq.length; k++) {
                    AudioDsp.Biquad b = peq[k];
                    l = b.process(0, l);
                    if (stereo) r = b.process(1, r);
                }
            }
            if (doBass) {
                float h = bass.harmonics(stereo ? 0.5f * (l + r) : l);
                l += h;
                if (stereo) r += h;
            }
            if (speaker) {
                l = spk2.process(0, spk1.process(0, l));
                if (stereo) r = spk2.process(1, spk1.process(1, r));
            }
            if (doComp) {
                // detector con pasa-altos de 120 Hz (estándar en compresores de bus): menos pumping
                float pk = Math.abs(scHp.process(0, l));
                if (stereo) pk = Math.max(pk, Math.abs(scHp.process(1, r)));
                float g = comp.gain(pk);
                l *= g;
                r *= g;
            }
            lim.process(l, r, ceiling);
            buf[o] = lim.outL;
            if (stereo) buf[o + 1] = lim.outR;
        }
        Meters.compGrDb = doComp ? comp.blockMinGr : 0f;
        Meters.limGrDb = Meters.db(lim.minGain) > -0.05f ? 0f : Meters.db(lim.minGain);
    }

    String describe() {
        StringBuilder sb = new StringBuilder("Preamp");
        if (hpApplied != null) sb.append(" → AutoEQ");
        if (doPeq) sb.append(" → EQ ").append(peqApplied == null ? 0 : peqApplied.count());
        if (doBass) sb.append(" → Graves");
        if (OutputRoute.route == OutputRoute.SPEAKER) sb.append(" → Protección de altavoz");
        if (doComp) sb.append(" → Compresor");
        sb.append(" → Limitador");
        return sb.toString();
    }
}
