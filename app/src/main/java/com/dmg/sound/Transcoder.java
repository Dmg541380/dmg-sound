package com.dmg.sound;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Decodifica el audio de un archivo (audio o video), le aplica {@link AudioDsp},
 * lo codifica a AAC y lo empaqueta en MP4/M4A. Si el archivo tiene video, la pista
 * de video se copia tal cual (sin recomprimir) junto al audio mejorado.
 *
 * Un objeto Transcoder se usa una sola vez.
 */
public final class Transcoder {

    public interface Listener {
        void onProgress(int percent);
    }

    public static final class CancelledException extends Exception {
        CancelledException() {
            super("Cancelado");
        }
    }

    public static final class Result {
        /** true si el archivo de salida incluye video. */
        public boolean hasVideo;
        /** true si el video original no se pudo copiar y solo se guardó el audio. */
        public boolean videoDropped;
    }

    private static final int MAX_FIFO_SAMPLES = 1 << 19;

    private final Context context;
    private volatile boolean cancelled;

    private AudioDsp.Params params;
    private MediaExtractor audioEx;
    private MediaExtractor videoEx;
    private MediaCodec decoder;
    private MediaCodec encoder;
    private MediaMuxer muxer;
    private AudioDsp dsp;

    private int sampleRate;
    private int srcChannels;
    private int encChannels;
    private boolean pcmFloat;

    private boolean muxerStarted;
    private int audioOutTrack = -1;
    private int videoOutTrack = -1;
    private MediaFormat videoFormat;
    private boolean videoDone = true;
    private boolean videoDropped;
    private ByteBuffer videoBuf;
    private final MediaCodec.BufferInfo videoInfo = new MediaCodec.BufferInfo();

    private long startPtsUs = -1;
    private long framesFed;
    private final Fifo fifo = new Fifo();
    private float[] work = new float[0];
    private short[] outShorts = new short[0];

    public Transcoder(Context context) {
        this.context = context.getApplicationContext();
    }

    public void cancel() {
        cancelled = true;
    }

    public Result run(Uri input, File out, AudioDsp.Params params, Listener listener) throws Exception {
        this.params = params;
        boolean ok = false;
        try {
            audioEx = new MediaExtractor();
            audioEx.setDataSource(context, input, null);
            int audioTrack = findTrack(audioEx, "audio/");
            if (audioTrack < 0) {
                throw new IOException("Este archivo no tiene pista de audio.");
            }
            audioEx.selectTrack(audioTrack);
            MediaFormat inFmt = audioEx.getTrackFormat(audioTrack);
            String mime = inFmt.getString(MediaFormat.KEY_MIME);
            long durationUs = inFmt.containsKey(MediaFormat.KEY_DURATION)
                    ? inFmt.getLong(MediaFormat.KEY_DURATION) : -1L;

            videoEx = new MediaExtractor();
            videoEx.setDataSource(context, input, null);
            int videoTrack = findTrack(videoEx, "video/");
            if (videoTrack >= 0) {
                videoEx.selectTrack(videoTrack);
                videoFormat = videoEx.getTrackFormat(videoTrack);
                videoDone = false;
            } else {
                videoEx.release();
                videoEx = null;
            }

            muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            if (videoFormat != null) applyRotation(input);

            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(inFmt, null, null, 0);
            decoder.start();

            runLoop(durationUs, listener);

            if (!muxerStarted) {
                throw new IOException("No se pudo procesar el audio de este archivo.");
            }
            copyVideo(Long.MAX_VALUE);
            muxer.stop();
            muxerStarted = false;

            Result r = new Result();
            r.hasVideo = videoOutTrack >= 0;
            r.videoDropped = videoDropped;
            if (listener != null) listener.onProgress(100);
            ok = true;
            return r;
        } finally {
            release();
            if (!ok) //noinspection ResultOfMethodCallIgnored
                out.delete();
        }
    }

    // ---------------------------------------------------------------- bucle principal

    private void runLoop(long durationUs, Listener listener) throws Exception {
        MediaCodec.BufferInfo dInfo = new MediaCodec.BufferInfo();
        MediaCodec.BufferInfo eInfo = new MediaCodec.BufferInfo();
        boolean inputDone = false;
        boolean decoderDone = false;
        boolean encInputEos = false;
        boolean encoderDone = false;
        int lastPct = -1;

        while (!encoderDone) {
            if (cancelled) throw new CancelledException();
            boolean progress = false;

            // 1) Alimentar al decodificador
            if (!inputDone) {
                int ii = decoder.dequeueInputBuffer(0);
                if (ii >= 0) {
                    ByteBuffer ib = decoder.getInputBuffer(ii);
                    int sz = audioEx.readSampleData(ib, 0);
                    if (sz < 0) {
                        decoder.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputDone = true;
                    } else {
                        decoder.queueInputBuffer(ii, 0, sz, Math.max(0L, audioEx.getSampleTime()), 0);
                        audioEx.advance();
                    }
                    progress = true;
                }
            }

            // 2) Leer PCM del decodificador y procesarlo
            if (!decoderDone && fifo.size() < MAX_FIFO_SAMPLES) {
                int di = decoder.dequeueOutputBuffer(dInfo, 0);
                if (di == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    setupEncoder(decoder.getOutputFormat());
                    progress = true;
                } else if (di >= 0) {
                    if (encoder == null) setupEncoder(decoder.getOutputFormat());
                    if (dInfo.size > 0) {
                        if (startPtsUs < 0) startPtsUs = Math.max(0L, dInfo.presentationTimeUs);
                        ByteBuffer db = decoder.getOutputBuffer(di);
                        db.position(dInfo.offset);
                        db.limit(dInfo.offset + dInfo.size);
                        processPcm(db);
                        if (listener != null && durationUs > 0) {
                            int pct = (int) Math.min(99L, dInfo.presentationTimeUs * 100L / durationUs);
                            if (pct != lastPct && pct >= 0) {
                                lastPct = pct;
                                listener.onProgress(pct);
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(di, false);
                    if ((dInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) decoderDone = true;
                    progress = true;
                }
            }
            if (decoderDone && encoder == null) {
                throw new IOException("No se pudo decodificar el audio de este archivo.");
            }

            // 3) Alimentar al codificador AAC
            if (encoder != null && !encInputEos) {
                boolean canFeed = fifo.size() >= encChannels;
                boolean needEos = decoderDone && !canFeed;
                if (canFeed || needEos) {
                    int ei = encoder.dequeueInputBuffer(0);
                    if (ei >= 0) {
                        long base = startPtsUs < 0 ? 0L : startPtsUs;
                        long pts = base + framesFed * 1_000_000L / sampleRate;
                        if (canFeed) {
                            ByteBuffer eb = encoder.getInputBuffer(ei);
                            eb.clear();
                            int n = Math.min(eb.capacity() / 2, fifo.size());
                            n -= n % encChannels;
                            eb.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                    .put(fifo.data(), fifo.readPos(), n);
                            fifo.consume(n);
                            framesFed += n / encChannels;
                            encoder.queueInputBuffer(ei, 0, n * 2, pts, 0);
                        } else {
                            encoder.queueInputBuffer(ei, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            encInputEos = true;
                        }
                        progress = true;
                    }
                }
            }

            // 4) Sacar AAC y escribirlo en el contenedor
            if (encoder != null) {
                while (true) {
                    int eo = encoder.dequeueOutputBuffer(eInfo, progress ? 0 : 3000);
                    if (eo == MediaCodec.INFO_TRY_AGAIN_LATER) break;
                    progress = true;
                    if (eo == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        startMuxer(encoder.getOutputFormat());
                    } else if (eo >= 0) {
                        ByteBuffer ob = encoder.getOutputBuffer(eo);
                        if ((eInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) eInfo.size = 0;
                        if (eInfo.size > 0 && muxerStarted) {
                            ob.position(eInfo.offset);
                            ob.limit(eInfo.offset + eInfo.size);
                            muxer.writeSampleData(audioOutTrack, ob, eInfo);
                            copyVideo(eInfo.presentationTimeUs + 1_000_000L);
                        }
                        encoder.releaseOutputBuffer(eo, false);
                        if ((eInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encoderDone = true;
                            break;
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- codificador / muxer

    private void setupEncoder(MediaFormat fmt) throws IOException {
        if (encoder != null) return;
        sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        srcChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        pcmFloat = fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
                && fmt.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT;
        encChannels = srcChannels >= 2 ? 2 : 1;
        dsp = new AudioDsp(sampleRate, encChannels, params);

        MediaFormat ef = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, encChannels);
        ef.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        ef.setInteger(MediaFormat.KEY_BIT_RATE, encChannels == 2 ? 192_000 : 128_000);
        ef.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 << 16);
        encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        encoder.configure(ef, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        encoder.start();
    }

    private void startMuxer(MediaFormat audioFmt) {
        if (muxerStarted) return;
        if (videoFormat != null) {
            try {
                videoOutTrack = muxer.addTrack(videoFormat);
            } catch (Exception e) {
                // El contenedor MP4 no admite este códec de video: se guarda solo el audio.
                videoOutTrack = -1;
                videoDropped = true;
                videoDone = true;
            }
        }
        audioOutTrack = muxer.addTrack(audioFmt);
        muxer.start();
        muxerStarted = true;
    }

    private void applyRotation(Uri input) {
        int rot = 0;
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(context, input);
            String s = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if (s != null) rot = Integer.parseInt(s);
        } catch (Exception ignored) {
        } finally {
            try {
                mmr.release();
            } catch (Exception ignored) {
            }
        }
        if (rot == 90 || rot == 180 || rot == 270) {
            try {
                muxer.setOrientationHint(rot);
            } catch (Exception ignored) {
            }
        }
    }

    /** Copia muestras de video (sin recodificar) hasta la marca de tiempo indicada. */
    private void copyVideo(long untilUs) {
        if (videoDone || videoEx == null || videoOutTrack < 0 || !muxerStarted) return;
        if (videoBuf == null) {
            int max = videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)
                    ? Math.max(videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE), 1 << 20)
                    : 8 << 20;
            videoBuf = ByteBuffer.allocateDirect(max);
        }
        while (true) {
            long t = videoEx.getSampleTime();
            if (t < 0) {
                videoDone = true;
                return;
            }
            if (t > untilUs) return;
            videoBuf.clear();
            int size = videoEx.readSampleData(videoBuf, 0);
            if (size < 0) {
                videoDone = true;
                return;
            }
            int flags = (videoEx.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                    ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
            videoInfo.set(0, size, t, flags);
            muxer.writeSampleData(videoOutTrack, videoBuf, videoInfo);
            videoEx.advance();
        }
    }

    // ---------------------------------------------------------------- PCM

    private void processPcm(ByteBuffer db) {
        db.order(ByteOrder.LITTLE_ENDIAN);
        ShortBuffer sb = pcmFloat ? null : db.asShortBuffer();
        FloatBuffer fb = pcmFloat ? db.asFloatBuffer() : null;
        int total = pcmFloat ? fb.remaining() : sb.remaining();
        int frames = total / srcChannels;
        if (frames <= 0) return;

        int need = frames * encChannels;
        if (work.length < need) work = new float[need];
        if (outShorts.length < need) outShorts = new short[need];

        for (int f = 0; f < frames; f++) {
            int base = f * srcChannels;
            float l = sample(sb, fb, base);
            float r = srcChannels > 1 ? sample(sb, fb, base + 1) : l;
            if (srcChannels >= 6) {
                // 5.1 -> estéreo (orden Android: FL, FR, FC, LFE, BL, BR)
                float c = sample(sb, fb, base + 2) * 0.707f;
                l = (l + c + sample(sb, fb, base + 4) * 0.707f) / 2.414f;
                r = (r + c + sample(sb, fb, base + 5) * 0.707f) / 2.414f;
            }
            if (encChannels == 2) {
                work[2 * f] = l;
                work[2 * f + 1] = r;
            } else {
                work[f] = l;
            }
        }

        dsp.process(work, frames);

        for (int i = 0; i < need; i++) {
            float v = work[i] * 32767f;
            if (v > 32767f) v = 32767f;
            else if (v < -32768f) v = -32768f;
            outShorts[i] = (short) Math.round(v);
        }
        fifo.append(outShorts, need);
    }

    private static float sample(ShortBuffer sb, FloatBuffer fb, int idx) {
        return fb != null ? fb.get(idx) : sb.get(idx) / 32768f;
    }

    // ---------------------------------------------------------------- utilidades

    private static int findTrack(MediaExtractor ex, String prefix) {
        for (int i = 0; i < ex.getTrackCount(); i++) {
            String m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith(prefix)) return i;
        }
        return -1;
    }

    private void release() {
        if (decoder != null) {
            try {
                decoder.stop();
            } catch (Exception ignored) {
            }
            try {
                decoder.release();
            } catch (Exception ignored) {
            }
            decoder = null;
        }
        if (encoder != null) {
            try {
                encoder.stop();
            } catch (Exception ignored) {
            }
            try {
                encoder.release();
            } catch (Exception ignored) {
            }
            encoder = null;
        }
        if (muxer != null) {
            if (muxerStarted) {
                try {
                    muxer.stop();
                } catch (Exception ignored) {
                }
            }
            try {
                muxer.release();
            } catch (Exception ignored) {
            }
            muxer = null;
        }
        if (audioEx != null) {
            try {
                audioEx.release();
            } catch (Exception ignored) {
            }
            audioEx = null;
        }
        if (videoEx != null) {
            try {
                videoEx.release();
            } catch (Exception ignored) {
            }
            videoEx = null;
        }
    }

    /** Cola FIFO de muestras PCM de 16 bits. */
    private static final class Fifo {
        private short[] buf = new short[1 << 16];
        private int read;
        private int write;

        int size() {
            return write - read;
        }

        short[] data() {
            return buf;
        }

        int readPos() {
            return read;
        }

        void consume(int n) {
            read += n;
            if (read == write) {
                read = 0;
                write = 0;
            }
        }

        void append(short[] src, int n) {
            if (write + n > buf.length) {
                int sz = write - read;
                short[] dst = (sz + n > buf.length)
                        ? new short[Math.max(buf.length * 2, sz + n)]
                        : buf;
                System.arraycopy(buf, read, dst, 0, sz);
                buf = dst;
                read = 0;
                write = sz;
            }
            System.arraycopy(src, 0, buf, write, n);
            write += n;
        }
    }
}
