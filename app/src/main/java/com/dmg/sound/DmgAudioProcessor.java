package com.dmg.sound;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;

import java.nio.ByteBuffer;

/** Conecta {@link LiveDsp} a la cadena de audio de ExoPlayer (PCM 16 bits o float). */
@UnstableApi
final class DmgAudioProcessor extends BaseAudioProcessor {

    private LiveDsp dsp;
    private float[] work = new float[0];
    private boolean isFloat;
    private int channels = 2;
    private VocalRemover remover;

    @Override
    protected AudioFormat onConfigure(AudioFormat in) throws UnhandledAudioFormatException {
        boolean supported = (in.encoding == C.ENCODING_PCM_16BIT || in.encoding == C.ENCODING_PCM_FLOAT)
                && in.channelCount >= 1 && in.channelCount <= 2 && in.sampleRate > 0;
        if (!supported) {
            // Formato no soportado: el procesador queda inactivo y el audio pasa tal cual
            return AudioFormat.NOT_SET;
        }
        SignalPath.source(in.sampleRate, in.channelCount, in.encoding);
        isFloat = in.encoding == C.ENCODING_PCM_FLOAT;
        channels = in.channelCount;
        dsp = new LiveDsp(in.sampleRate, channels, SoundSettings::effective);
        remover = new VocalRemover(in.sampleRate);
        return in;
    }

    @Override
    protected void onFlush() {
        // Reinicia filtros y compresor al buscar/cambiar de pista
        if (inputAudioFormat != AudioFormat.NOT_SET && inputAudioFormat.sampleRate > 0
                && inputAudioFormat.channelCount >= 1 && inputAudioFormat.channelCount <= 2) {
            dsp = new LiveDsp(inputAudioFormat.sampleRate, inputAudioFormat.channelCount,
                    SoundSettings::effective);
            remover = new VocalRemover(inputAudioFormat.sampleRate);
        }
    }

    // A/B: mezcla entre la señal original ("dry") y la procesada ("wet") sin clics
    private float[] dry = new float[0];
    private float mix = 1f;        // 1 = original, 0 = procesado
    private float wetGain = 1f;    // igualación de volumen (solo en "Igualado")
    private double msDry = 1e-6;
    private double msWet = 1e-6;
    private float wetPk;           // pico reciente de la señal procesada (para igualar sin recortar)
    // Cambio de cadena (PURE / HI-FI / POWER): se baja el volumen unos 8 ms, se cambia y se sube.
    // Así nunca se oye un salto, aunque las cadenas tengan retardos y filtros distintos.
    private int liveCfg;           // 0 = sin procesar, 1 = Hi-Fi, 2 = POWER
    private float gate = 1f;
    private int holdLeft;          // muestras en silencio mientras la cadena nueva llena sus retardos

    private void startChain(int cfg) {
        liveCfg = cfg;
        if (cfg != 0) {
            dsp = new LiveDsp(inputAudioFormat.sampleRate, channels, SoundSettings::effective);
            dsp.chain = cfg;
            mix = HifiSettings.ab == HifiSettings.AB_ORIGINAL ? 1f : 0f;
            wetGain = 1f;
            msDry = msWet = 1e-6;
            wetPk = 0f;
            holdLeft = (int) (inputAudioFormat.sampleRate * (cfg == 1 ? 0.012 : 0.060));
        }
    }

    @Override
    public void queueInput(ByteBuffer in) {
        int remaining = in.remaining();
        if (remaining == 0) return;

        Spectrum.analyze(in, isFloat, channels, inputAudioFormat.sampleRate);

        ByteBuffer out = replaceOutputBuffer(remaining);

        float cut = AiKaraoke.stemActive ? 0f : SoundSettings.vocalCut() * Math.max(0f, 1f - 2f * SoundSettings.guide());
        boolean dspOn = SoundSettings.effective().enabled;
        int want = !dspOn ? 0 : (HifiSettings.mode == HifiSettings.HIFI ? 1 : 2);
        // Motor propio apagado (PURE o modo "Sistema"): el audio sale idéntico, sin conversiones,
        // para que los efectos del sistema reciban la señal limpia.
        if (liveCfg == 0 && want == 0 && gate >= 0.9999f && cut < 0.01f && (remover == null || !remover.warm())) {
            out.put(in);
            out.flip();
            Meters.updated = 0;
            return;
        }

        int bytesPerSample = isFloat ? 4 : 2;
        int frames = remaining / bytesPerSample / channels;
        int samples = frames * channels;

        if (work.length < samples) work = new float[samples];
        if (isFloat) {
            // un NaN o infinito suelto (decodificador defectuoso) contaminaría los filtros para siempre
            for (int i = 0; i < samples; i++) {
                float v = in.getFloat();
                work[i] = (v - v == 0f) ? (v > 8f ? 8f : (v < -8f ? -8f : v)) : 0f;
            }
        } else {
            for (int i = 0; i < samples; i++) work[i] = in.getShort() / 32768f;
        }

        if (channels == 2 && remover != null) remover.process(work, frames, cut);

        float inPeak = Meters.peak(work, samples);

        // ¿hay que cambiar de cadena? Primero se apaga el volumen; con la compuerta en 0 se cambia.
        if (want != liveCfg && gate <= 0f) startChain(want);
        float gateTarget = want != liveCfg ? 0f : 1f;

        if (liveCfg != 0) {
            boolean needDry = mix > 0f || HifiSettings.ab == HifiSettings.AB_ORIGINAL;
            if (needDry) {
                if (dry.length < samples) dry = new float[samples];
                System.arraycopy(work, 0, dry, 0, samples);
            }
            double sd = 0;
            for (int i = 0; i < samples; i++) sd += work[i] * work[i];
            dsp.process(work, frames, true);

            int ab = HifiSettings.ab;
            float targetMix = ab == HifiSettings.AB_ORIGINAL ? 1f : 0f;
            // volumen medio (≈1,5 s) de cada señal para igualarlas al comparar
            double alpha = 1.0 - Math.exp(-frames / (inputAudioFormat.sampleRate * 1.5));
            wetPk = Math.max(Meters.peak(work, samples), wetPk * (float) Math.exp(-frames / (inputAudioFormat.sampleRate * 3.0)));
            double sw = 0;
            for (int i = 0; i < samples; i++) sw += work[i] * work[i];
            if (sw - sw != 0.0) {
                // seguro final: si algún filtro llegara a dar NaN/infinito, se reinicia la cadena
                // en vez de dejar el audio en silencio hasta cambiar de pista
                java.util.Arrays.fill(work, 0, samples, 0f);
                startChain(liveCfg);
                sw = 0;
            }
            msDry += (sd / samples - msDry) * alpha;
            msWet += (sw / samples - msWet) * alpha;
            float wgTarget = 1f;
            if (ab == HifiSettings.AB_MATCHED && msWet > 1e-9) {
                wgTarget = (float) Math.sqrt(msDry / msWet);
                // se puede subir el procesado solo hasta donde sus picos lo permitan (nunca recorta)
                float room = wetPk > 1e-4f ? Math.max(1f, 0.97f / wetPk) : 1f;
                wgTarget = wgTarget < 0.1f ? 0.1f : (wgTarget > room ? room : wgTarget);
            }
            float mixStep = 1f / (0.04f * inputAudioFormat.sampleRate);      // 40 ms
            float wgStep = 1f / (0.4f * inputAudioFormat.sampleRate);        // 400 ms
            if (!needDry && Math.abs(wetGain - wgTarget) < 1e-6f && mix <= 0f) {
                // solo señal procesada: sin mezcla
            } else {
                if (dry.length < samples) dry = new float[samples];
                for (int f = 0; f < frames; f++) {
                    if (mix < targetMix) mix = Math.min(targetMix, mix + mixStep);
                    else if (mix > targetMix) mix = Math.max(targetMix, mix - mixStep);
                    if (wetGain < wgTarget) wetGain = Math.min(wgTarget, wetGain + wgStep);
                    else if (wetGain > wgTarget) wetGain = Math.max(wgTarget, wetGain - wgStep);
                    int o = f * channels;
                    for (int c = 0; c < channels; c++) {
                        work[o + c] = work[o + c] * wetGain * (1f - mix) + dry[o + c] * mix;
                    }
                }
            }
        }

        if (gate < 0.9999f || gateTarget < 1f || holdLeft > 0) {
            float gStep = 1f / (0.008f * inputAudioFormat.sampleRate);        // 8 ms
            for (int f = 0; f < frames; f++) {
                if (holdLeft > 0) {
                    holdLeft--;
                    gate = 0f;
                } else if (gate < gateTarget) gate = Math.min(gateTarget, gate + gStep);
                else if (gate > gateTarget) gate = Math.max(gateTarget, gate - gStep);
                int o = f * channels;
                for (int c = 0; c < channels; c++) work[o + c] *= gate;
            }
        }

        Meters.inPeakDb = Meters.db(inPeak);
        Meters.outPeakDb = Meters.db(Meters.peak(work, samples));
        Meters.outRmsDb = Meters.db(Meters.rms(work, samples));
        Meters.clipped(work, samples);
        Meters.updated = System.currentTimeMillis();

        if (isFloat) {
            for (int i = 0; i < samples; i++) out.putFloat(work[i]);
        } else {
            for (int i = 0; i < samples; i++) {
                float v = work[i] * 32767f;
                if (v > 32767f) v = 32767f;
                else if (v < -32768f) v = -32768f;
                out.putShort((short) Math.round(v));
            }
        }
        // Bytes sobrantes (no deberían existir): se copian sin tocar
        while (in.hasRemaining()) out.put(in.get());
        out.flip();
    }
}
