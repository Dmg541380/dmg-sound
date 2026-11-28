package com.dmg.sound;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Collections;

/** Motor de separación de voz con red neuronal MDX-Net (sin dependencias de la interfaz). */
final class AiSeparator {

    interface Callback {
        void onProgress(float p);

        boolean cancelled();
    }

    private static final String MODEL_URL =
            "https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/"
                    + "UVR-MDX-NET-Inst_HQ_3.onnx";
    /** Tamaño y huella exactos del modelo publicado (comprobados contra la release de GitHub). */
    static final long MODEL_BYTES = 66759214L;
    static final String MODEL_SHA256 = "317554b07fe1ea5279a77f2b1520a41ea4b93432560c4ffd08792c30fddf9adc";
    private static final int NF = 6144;
    private static final int HOP = 1024;
    private static final int DIM_F = 3072;
    private static final int DIM_T = 256;
    private static final int SEG = HOP * (DIM_T - 1);
    private static final int PAD = 8192;
    private static final int STEP = SEG - 2 * PAD;
    private static final int RATE = 44100;
    /**
     * Factor de compensación de UVR para este modelo exacto (model_data.json de Ultimate Vocal Remover,
     * hash 55657dd70583b0fedfba5f67df11d711 = MD5 de los últimos 10.000 KiB de Inst_HQ_3.onnx).
     * UVR multiplica la salida instrumental por él; sin él la pista quedaba 0,19 dB baja y esa
     * diferencia se iba a la voz.
     */
    static final float COMPENSATE = 1.022f;
    /** Vueltas de 10-20 ms sin entrada ni salida del decodificador antes de darlo por bloqueado. */
    private static final int DECODE_STALL_TURNS = 1000;
    /** UVR pone a cero los 3 primeros bins (DC a ~14 Hz) del espectro antes de la red. */
    private static final int ZERO_BINS = 3;

    /** Aviso por cada ventana procesada (lo usa el benchmark; en producción es null). */
    interface WindowListener {
        void onWindow(int index, int total, long windowMs, long modelMs);
    }

    static final int WINDOW_STEP = STEP;
    static final int WINDOW_FRAMES_RATE = RATE;

    private final Callback cb;
    private WindowListener listener;
    /** Milisegundos que tardó crear la sesión de ONNX Runtime en la última ejecución. */
    volatile long sessionMs;

    AiSeparator(Callback cb) {
        this.cb = cb;
    }

    AiSeparator listen(WindowListener l) {
        this.listener = l;
        return this;
    }

    /** Hilos de inferencia: los mismos para producción y para el benchmark. */
    static int threads() {
        return Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
    }

    // ------------------------------------------------------------------ separación

    File separate(Context ctx, Uri src, String id, File outDir) throws Exception {
        File model = ensureModel(ctx);
        File pcm = new File(outDir, "tmp_" + id + ".pcm");
        File part = new File(outDir, id + ".part");
        File vpart = new File(outDir, id + ".vpart");
        try {
            long frames = decode(ctx, src, pcm);
            if (frames < RATE) throw new IOException("Audio demasiado corto");
            cb.onProgress(0.12f);
            runModel(model, pcm, frames, part, vpart);
            if (cb.cancelled()) {
                part.delete();
                throw new IOException("cancelado");
            }
            File fin = new File(outDir, id + ".wav");
            fin.delete();
            if (!part.renameTo(fin)) throw new IOException("No se pudo guardar la pista");
            File vfin = new File(outDir, id + ".v.wav");
            vfin.delete();
            vpart.renameTo(vfin);
            return fin;
        } finally {
            pcm.delete();
            part.delete();
            vpart.delete();
        }
    }

    File ensureModel(Context ctx) throws IOException {
        File d = new File(ctx.getFilesDir(), "mdx");
        return ModelDownloader.ensure(d, "Inst_HQ_3.onnx", MODEL_URL, MODEL_BYTES, MODEL_SHA256,
                new ModelDownloader.Progress() {
                    @Override
                    public void onProgress(long done, long total) {
                        cb.onProgress(0.1f * done / Math.max(1L, total));
                    }

                    @Override
                    public boolean cancelled() {
                        return cb.cancelled();
                    }
                });
    }

    // ---- decodificación a PCM 16 bits estéreo 44,1 kHz en un archivo temporal

    long decode(Context ctx, Uri src, File outFile) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        long written = 0;
        try (OutputStream os = new BufferedOutputStream(new FileOutputStream(outFile), 1 << 16)) {
            ex.setDataSource(ctx, src, null);
            int track = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    break;
                }
            }
            if (track < 0) throw new IOException("Sin pista de audio");
            ex.selectTrack(track);
            MediaFormat f = ex.getTrackFormat(track);
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            codec.configure(f, null, null, 0);
            codec.start();

            int rate = f.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? f.getInteger(MediaFormat.KEY_SAMPLE_RATE) : RATE;
            int ch = f.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
            boolean flt = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false;
            boolean outDone = false;
            Resampler rs = null;
            float[] il = new float[8192];
            float[] ir = new float[8192];
            // vueltas seguidas sin entrada ni salida: algunos decodificadores nunca entregan el fin de
            // flujo con archivos dañados y el bucle quedaría girando para siempre (CPU y wake lock)
            int idle = 0;
            while (!outDone) {
                if (cb.cancelled()) throw new IOException("cancelado");
                boolean moved = false;
                if (!inDone) {
                    int ii = codec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        moved = true;
                        ByteBuffer b = codec.getInputBuffer(ii);
                        int n = ex.readSampleData(b, 0);
                        if (n < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 10000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    flt = of.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            && of.getInteger(MediaFormat.KEY_PCM_ENCODING) == 4; // ENCODING_PCM_FLOAT
                } else if (oi >= 0) {
                    moved = true;
                    ByteBuffer b = codec.getOutputBuffer(oi);
                    if (b != null && info.size > 0) {
                        b.position(info.offset);
                        b.limit(info.offset + info.size);
                        b.order(ByteOrder.LITTLE_ENDIAN);
                        int bps = flt ? 4 : 2;
                        int frames = info.size / bps / Math.max(1, ch);
                        if (il.length < frames) {
                            il = new float[frames];
                            ir = new float[frames];
                        }
                        for (int k = 0; k < frames; k++) {
                            float l;
                            float r;
                            if (flt) {
                                l = b.getFloat();
                                r = ch > 1 ? b.getFloat() : l;
                                for (int z = 2; z < ch; z++) b.getFloat();
                            } else {
                                l = b.getShort() / 32768f;
                                r = ch > 1 ? b.getShort() / 32768f : l;
                                for (int z = 2; z < ch; z++) b.getShort();
                            }
                            il[k] = l;
                            ir[k] = r;
                        }
                        if (rs == null || rs.inRate != rate) {
                            if (rs != null) written += writeFrames(os, rs.outL, rs.outR, rs.finish());
                            rs = new Resampler(rate, RATE);
                        }
                        int n = rs.push(il, ir, frames);
                        written += writeFrames(os, rs.outL, rs.outR, n);
                    }
                    codec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
                idle = moved ? 0 : idle + 1;
                if (idle > DECODE_STALL_TURNS) {
                    // ≈ 10-20 s sin movimiento: con lo ya decodificado se sigue; si no hay nada, error claro
                    if (inDone && written > RATE) break;
                    throw new IOException("El decodificador dejó de responder con este archivo");
                }
            }
            if (rs != null) written += writeFrames(os, rs.outL, rs.outR, rs.finish());
        } finally {
            try {
                if (codec != null) {
                    codec.stop();
                    codec.release();
                }
            } catch (Exception ignored) {
            }
            ex.release();
        }
        return written;
    }

    /** Búfer de escritura reutilizado (decode corre en un solo hilo por separador). */
    private final byte[] ob = new byte[1 << 15];

    /** Convierte k muestras float estéreo a PCM 16 bits y las escribe. Devuelve k. */
    private long writeFrames(OutputStream os, float[] l, float[] r, int k) throws IOException {
        int op = 0;
        for (int i = 0; i < k; i++) {
            int sl = pcm16(l[i]);
            int sr = pcm16(r[i]);
            ob[op++] = (byte) sl;
            ob[op++] = (byte) (sl >> 8);
            ob[op++] = (byte) sr;
            ob[op++] = (byte) (sr >> 8);
            if (op >= ob.length) {
                os.write(ob, 0, op);
                op = 0;
            }
        }
        if (op > 0) os.write(ob, 0, op);
        return k;
    }

    // ---- red neuronal

    /** Qué ajustes de memoria se aplicaron en la última sesión (para el informe del benchmark). */
    static volatile String memNote = "sin crear";

    private static String call(OrtSession.SessionOptions so, String method) {
        try {
            so.getClass().getMethod(method, boolean.class).invoke(so, false);
            return "desactivado";
        } catch (Throwable e) {
            return "NO aplicado (" + e.getClass().getSimpleName() + ")";
        }
    }

    /** Opciones de la sesión (comunes a producción y benchmark). */
    static OrtSession.SessionOptions newOptions() throws Exception {
        OrtSession.SessionOptions so = new OrtSession.SessionOptions();
        so.setIntraOpNumThreads(threads());
        // Memoria (medido en servidor, ORT 1.29 x86): con el arena por defecto el pico fue 2.598 MB;
        // sin arena 1.520 MB (-41 %) y sin arena ni memory pattern 1.388 MB (-47 %), a cambio de
        // un +8 a +12 % de tiempo. En Android el sistema mata procesos por RAM, así que se prefiere
        // menos memoria. Si el ajuste no existe en esta versión, se sigue con la configuración normal.
        // Se llama por reflexión: así, si esta versión de ORT no tuviera el método, la app compila y
        // sigue con la configuración normal en vez de romperse. memNote dice qué se aplicó de verdad.
        String a = call(so, "setCPUArenaAllocator");
        String m = call(so, "setMemoryPatternOptimization");
        memNote = "arena " + a + ", memory pattern " + m;
        return so;
    }

    void runModel(File model, File pcm, long frames, File wavOut, File voiceOut) throws Exception {
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions so = newOptions();
        long tS = System.nanoTime();
        OrtSession sess = env.createSession(model.getAbsolutePath(), so);
        sessionMs = (System.nanoTime() - tS) / 1000000L;
        try (RandomAccessFile in = new RandomAccessFile(pcm, "r");
             RandomAccessFile out = new RandomAccessFile(wavOut, "rw");
             RandomAccessFile vout = new RandomAccessFile(voiceOut, "rw")) {
            String inName = sess.getInputNames().iterator().next();
            out.setLength(0);
            writeWavHeader(out, frames);
            vout.setLength(0);
            writeWavHeader(vout, frames);

            final MixedFft fft = new MixedFft(NF);
            final float[] win = new float[NF];
            for (int i = 0; i < NF; i++) win[i] = (float) (0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / NF));
            final float[] wsum = windowSum(win);

            FloatBuffer inBuf = ByteBuffer.allocateDirect(4 * DIM_F * DIM_T * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            float[] sl = new float[SEG];
            float[] sr = new float[SEG];
            float[] re = new float[NF];
            float[] im = new float[NF];
            float[] ol = new float[SEG];
            float[] orr = new float[SEG];
            float[] ml = new float[SEG];
            float[] mr = new float[SEG];
            float[] fl = new float[4 * DIM_F * DIM_T];
            float[] flIn = new float[4 * DIM_F * DIM_T];
            byte[] raw = new byte[SEG * 4];
            byte[] wb = new byte[STEP * 4];
            byte[] vb = new byte[STEP * 4];
            int total = (int) ((frames + STEP - 1) / STEP);

            for (int w = 0; w < total; w++) {
                if (cb.cancelled()) return;
                long tW = System.nanoTime();
                long start = (long) w * STEP - PAD;
                readSegment(in, start, frames, raw, sl, sr);
                // STFT de las dos canales con una sola FFT compleja (L real, R imaginario)
                for (int t = 0; t < DIM_T; t++) {
                    int base = t * HOP - NF / 2;
                    for (int i = 0; i < NF; i++) {
                        int p = reflect(base + i, SEG);
                        re[i] = sl[p] * win[i];
                        im[i] = sr[p] * win[i];
                    }
                    fft.forward(re, im);
                    for (int k = 0; k < DIM_F; k++) {
                        int m = k == 0 ? 0 : NF - k;
                        float lr = 0.5f * (re[k] + re[m]);
                        float li = 0.5f * (im[k] - im[m]);
                        float rr = 0.5f * (im[k] + im[m]);
                        float ri = -0.5f * (re[k] - re[m]);
                        if (k < ZERO_BINS) {
                            lr = 0f;
                            li = 0f;
                            rr = 0f;
                            ri = 0f;
                        }
                        fl[(0 * DIM_F + k) * DIM_T + t] = lr;
                        fl[(1 * DIM_F + k) * DIM_T + t] = li;
                        fl[(2 * DIM_F + k) * DIM_T + t] = rr;
                        fl[(3 * DIM_F + k) * DIM_T + t] = ri;
                    }
                }
                // la mezcla de referencia para la voz es la misma entrada (sin DC/subgraves, banda limitada)
                System.arraycopy(fl, 0, flIn, 0, fl.length);
                inBuf.clear();
                inBuf.put(fl);
                inBuf.rewind();
                OnnxTensor tin = OnnxTensor.createTensor(env, inBuf, new long[]{1, 4, DIM_F, DIM_T});
                long tM = System.nanoTime();
                OrtSession.Result res = sess.run(Collections.singletonMap(inName, tin));
                FloatBuffer fo = ((OnnxTensor) res.get(0)).getFloatBuffer();
                fo.rewind();
                fo.get(fl);
                res.close();
                tin.close();
                long modelMs = (System.nanoTime() - tM) / 1000000L;
                if (cb.cancelled()) return;   // no hace falta seguir con la ISTFT si ya se canceló

                // ISTFT con solapamiento: pista (salida de la red) y mezcla de referencia (entrada)
                istft(fl, ol, orr, fft, win, re, im);
                istft(flIn, ml, mr, fft, win, re, im);
                // parte central → archivo
                int outFrames = (int) Math.min(STEP, frames - (long) w * STEP);
                int bp = 0;
                int vp = 0;
                for (int i = 0; i < outFrames; i++) {
                    int p = PAD + i;
                    float a = COMPENSATE * ol[p] / wsum[p];
                    float b = COMPENSATE * orr[p] / wsum[p];
                    int ia = pcm16(a);
                    int ib = pcm16(b);
                    // voz = mezcla de referencia − pista (igual que UVR; sirve para la voz guía)
                    int va = pcm16(ml[p] / wsum[p] - a);
                    int vbb = pcm16(mr[p] / wsum[p] - b);
                    vb[vp++] = (byte) va;
                    vb[vp++] = (byte) (va >> 8);
                    vb[vp++] = (byte) vbb;
                    vb[vp++] = (byte) (vbb >> 8);
                    wb[bp++] = (byte) ia;
                    wb[bp++] = (byte) (ia >> 8);
                    wb[bp++] = (byte) ib;
                    wb[bp++] = (byte) (ib >> 8);
                }
                out.write(wb, 0, bp);
                vout.write(vb, 0, vp);
                cb.onProgress(0.12f + 0.88f * (w + 1) / total);
                if (listener != null) listener.onWindow(w, total, (System.nanoTime() - tW) / 1000000L, modelMs);
            }
        } finally {
            sess.close();
            try {
                so.close();
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * float → PCM 16 bits. Hasta ±0,97 es exactamente lo de antes (redondeo); por encima se acerca a
     * fondo de escala con una rodilla suave en vez de recortar en seco. La compensación de UVR (+0,19 dB)
     * puede llevar los picos de un máster muy alto por encima de 0 dBFS.
     */
    static int pcm16(float x) {
        float a = Math.abs(x);
        if (a > 0.97f) {
            if (Float.isNaN(x)) return 0;
            float y = 0.97f + 0.03f * (float) Math.tanh((a - 0.97f) / 0.03f);
            x = x < 0f ? -y : y;
        }
        return Math.max(-32768, Math.min(32767, Math.round(x * 32767f)));
    }

    /** ISTFT de un espectro empaquetado [4][DIM_F][DIM_T] (L re, L im, R re, R im) con una sola FFT compleja. */
    private static void istft(float[] spec, float[] outL, float[] outR, MixedFft fft, float[] win,
                              float[] re, float[] im) {
        java.util.Arrays.fill(outL, 0f);
        java.util.Arrays.fill(outR, 0f);
        for (int t = 0; t < DIM_T; t++) {
            java.util.Arrays.fill(re, 0f);
            java.util.Arrays.fill(im, 0f);
            for (int k = 0; k < DIM_F; k++) {
                float lr = spec[(0 * DIM_F + k) * DIM_T + t];
                float li = spec[(1 * DIM_F + k) * DIM_T + t];
                float rr = spec[(2 * DIM_F + k) * DIM_T + t];
                float ri = spec[(3 * DIM_F + k) * DIM_T + t];
                // W = L + jR con espectros hermíticos
                re[k] += lr - ri;
                im[k] += li + rr;
                if (k > 0) {
                    int m = NF - k;
                    re[m] += lr + ri;
                    im[m] += -li + rr;
                }
            }
            fft.inverse(re, im);
            int base = t * HOP - NF / 2;
            for (int i = 0; i < NF; i++) {
                int p = base + i;
                if (p < 0 || p >= SEG) continue;
                outL[p] += re[i] * win[i];
                outR[p] += im[i] * win[i];
            }
        }
    }

    private static float[] windowSum(float[] win) {
        float[] ws = new float[SEG];
        for (int t = 0; t < DIM_T; t++) {
            int base = t * HOP - NF / 2;
            for (int i = 0; i < NF; i++) {
                int p = base + i;
                if (p >= 0 && p < SEG) ws[p] += win[i] * win[i];
            }
        }
        for (int i = 0; i < SEG; i++) if (ws[i] < 1e-4f) ws[i] = 1e-4f;
        return ws;
    }

    private static int reflect(int p, int len) {
        if (p < 0) p = -p;
        if (p >= len) p = 2 * (len - 1) - p;
        return p < 0 ? 0 : (p >= len ? len - 1 : p);
    }

    private static void readSegment(RandomAccessFile in, long start, long frames, byte[] raw,
                                    float[] l, float[] r) throws IOException {
        java.util.Arrays.fill(l, 0f);
        java.util.Arrays.fill(r, 0f);
        long from = Math.max(0, start);
        long to = Math.min(frames, start + SEG);
        if (to <= from) return;
        int n = (int) (to - from);
        in.seek(from * 4);
        in.readFully(raw, 0, n * 4);
        int off = (int) (from - start);
        for (int i = 0; i < n; i++) {
            int a = (short) ((raw[4 * i] & 0xFF) | (raw[4 * i + 1] << 8));
            int b = (short) ((raw[4 * i + 2] & 0xFF) | (raw[4 * i + 3] << 8));
            l[off + i] = a / 32768f;
            r[off + i] = b / 32768f;
        }
    }

    private static void writeWavHeader(RandomAccessFile f, long frames) throws IOException {
        long data = frames * 4;
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes()).putInt((int) (36 + data)).put("WAVE".getBytes());
        h.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2)
                .putInt(RATE).putInt(RATE * 4).putShort((short) 4).putShort((short) 16);
        h.put("data".getBytes()).putInt((int) data);
        f.write(h.array());
    }
}
