package com.dmg.sound;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Benchmark del motor de separación: ejecuta la ruta real (STFT + ONNX Runtime + ISTFT + escritura)
 * sobre una señal sintética de 5 ventanas y mide el tiempo de cada una. La primera es de
 * calentamiento y se informa aparte. El resto del informe (canción de 3:30, etc.) es una
 * EXTRAPOLACIÓN lineal de esas mediciones y así se rotula.
 */
final class AiBenchmark {

    /** Lo que depende de Android (memoria, temperatura, batería). Se sustituye en las pruebas de PC. */
    interface Probe {
        long pssKb();

        /** Texto del estado térmico o "no disponible". */
        String thermal();

        /** Descripción del dispositivo en varias líneas. */
        String device();

        boolean cancelled();

        void status(String s);
    }

    static final int WINDOWS = 5;
    static volatile boolean running;

    static final class Result {
        String device = "";
        long sessionMs;
        long[] windowMs = new long[0];
        long[] modelMs = new long[0];
        long peakPssKb;
        long startPssKb;
        String thermalStart = "";
        String thermalEnd = "";
        int threads;
        String memNote = "";
        boolean cancelled;
    }

    private AiBenchmark() {
    }

    /** Ejecuta el benchmark. Bloquea: llamar desde un hilo de fondo. */
    static Result run(File model, File work, final Probe probe) throws Exception {
        final Result r = new Result();
        r.device = probe.device();
        r.threads = AiSeparator.threads();
        r.thermalStart = probe.thermal();
        File pcm = new File(work, "bench.pcm");
        File o1 = new File(work, "bench_i.wav");
        File o2 = new File(work, "bench_v.wav");
        final List<Long> wt = new ArrayList<>();
        final List<Long> mt = new ArrayList<>();
        try {
            long frames = (long) AiSeparator.WINDOW_STEP * WINDOWS;
            writeSynthetic(pcm, frames);
            r.startPssKb = probe.pssKb();
            r.peakPssKb = r.startPssKb;
            AiSeparator sep = new AiSeparator(new AiSeparator.Callback() {
                @Override
                public void onProgress(float p) {
                }

                @Override
                public boolean cancelled() {
                    return probe.cancelled();
                }
            }).listen(new AiSeparator.WindowListener() {
                @Override
                public void onWindow(int index, int total, long windowMs, long modelMs) {
                    wt.add(windowMs);
                    mt.add(modelMs);
                    long p = probe.pssKb();
                    if (p > r.peakPssKb) r.peakPssKb = p;
                    probe.status("Ventana " + (index + 1) + " de " + total + ": " + windowMs + " ms");
                }
            });
            probe.status("Cargando el modelo…");
            sep.runModel(model, pcm, frames, o1, o2);
            r.sessionMs = sep.sessionMs;
            r.memNote = AiSeparator.memNote;
            r.cancelled = probe.cancelled();
        } finally {
            pcm.delete();
            o1.delete();
            o2.delete();
        }
        r.thermalEnd = probe.thermal();
        r.windowMs = toArray(wt);
        r.modelMs = toArray(mt);
        return r;
    }

    private static long[] toArray(List<Long> l) {
        long[] a = new long[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    /** Señal determinista parecida a música: armónicos con envolvente + golpes de ruido. Estéreo 16 bits. */
    static void writeSynthetic(File f, long frames) throws IOException {
        long seed = 12345;
        try (OutputStream os = new java.io.BufferedOutputStream(new FileOutputStream(f), 1 << 16)) {
            byte[] b = new byte[4];
            double[] f0 = {110, 165, 220, 330, 440};
            for (long i = 0; i < frames; i++) {
                double t = i / 44100.0;
                double beat = t % 0.5;
                double env = Math.exp(-beat * 6);
                double v = 0;
                for (int h = 0; h < f0.length; h++) v += Math.sin(2 * Math.PI * f0[h] * t) / (h + 2);
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                double noise = ((seed >>> 40) / (double) (1L << 24)) - 0.5;
                double sL = 0.25 * v * (0.4 + 0.6 * env) + 0.15 * noise * env;
                double sR = 0.25 * v * (0.4 + 0.6 * env) * 0.9 + 0.15 * noise * env * 0.8;
                int a = (int) Math.round(Math.max(-1, Math.min(1, sL)) * 32767);
                int c = (int) Math.round(Math.max(-1, Math.min(1, sR)) * 32767);
                b[0] = (byte) a;
                b[1] = (byte) (a >> 8);
                b[2] = (byte) c;
                b[3] = (byte) (c >> 8);
                os.write(b);
            }
        }
    }

    static long median(long[] a, int from) {
        if (a.length <= from) return 0;
        long[] c = Arrays.copyOfRange(a, from, a.length);
        Arrays.sort(c);
        return c[c.length / 2];
    }

    static long max(long[] a, int from) {
        long m = 0;
        for (int i = from; i < a.length; i++) m = Math.max(m, a[i]);
        return m;
    }

    /** Informe en texto. Lo medido y lo extrapolado van en secciones separadas. */
    static String report(Result r) {
        StringBuilder sb = new StringBuilder();
        sb.append("DMG Sound · benchmark Karaoke IA\n");
        sb.append("Modelo: MDX-Net Inst_HQ_3 (sin cambios)\n\n");
        sb.append(r.device).append('\n');
        sb.append("Hilos de inferencia: ").append(r.threads).append('\n');
        sb.append("Memoria de ORT: ").append(r.memNote).append("\n\n");
        sb.append("── MEDIDO EN ESTE DISPOSITIVO ──\n");
        sb.append("Carga de la sesión: ").append(r.sessionMs).append(" ms\n");
        int n = r.windowMs.length;
        sb.append("Ventanas ejecutadas: ").append(n).append(" de ").append(WINDOWS)
                .append(r.cancelled ? " (cancelado)" : "").append('\n');
        if (n > 0) sb.append("Ventana 1 (calentamiento): ").append(r.windowMs[0]).append(" ms\n");
        if (n > 1) {
            sb.append("Ventanas 2 a ").append(n).append(": mediana ").append(median(r.windowMs, 1))
                    .append(" ms, máxima ").append(max(r.windowMs, 1)).append(" ms\n");
            sb.append("   de ellas, red neuronal: mediana ").append(median(r.modelMs, 1)).append(" ms\n");
            long other = median(r.windowMs, 1) - median(r.modelMs, 1);
            sb.append("   de ellas, STFT/ISTFT/escritura: ≈ ").append(other).append(" ms\n");
        }
        sb.append("Memoria del proceso (PSS): inicio ").append(r.startPssKb / 1024).append(" MB, pico ")
                .append(r.peakPssKb / 1024).append(" MB\n");
        sb.append("Estado térmico: ").append(r.thermalStart).append(" → ").append(r.thermalEnd).append("\n\n");
        if (n > 1) {
            long med = median(r.windowMs, 1);
            double winSec = AiSeparator.WINDOW_STEP / 44100.0;
            sb.append("── EXTRAPOLACIÓN LINEAL (no medida) ──\n");
            sb.append(String.format(Locale.US, "Cada ventana cubre %.2f s de audio.%n", winSec));
            double x = med / 1000.0 / winSec;
            sb.append(String.format(Locale.US, "Velocidad: %.2f s de proceso por cada s de música%n", x));
            sb.append(String.format(Locale.US, "Canción de 3:30 (38 ventanas): ≈ %s%n", fmt(38 * med)));
            sb.append(String.format(Locale.US, "Canción de 5:00 (55 ventanas): ≈ %s%n", fmt(55 * med)));
            sb.append("Supone el mismo ritmo durante toda la canción. Con calor o poca batería\n");
            sb.append("el teléfono puede bajar la velocidad; compara con el estado térmico.\n");
        }
        return sb.toString();
    }

    private static String fmt(long ms) {
        long s = Math.round(ms / 1000.0);
        return (s / 60) + " min " + (s % 60) + " s";
    }

    // ------------------------------------------------------------------ Android

    interface Listener {
        void onStatus(String s);

        void onDone(String report);

        void onError(String msg);
    }

    static volatile boolean cancel;

    /** Lanza el benchmark en un hilo. Las respuestas llegan en ese hilo, no en el principal. */
    static void start(final Context app, final Listener l) {
        if (running) return;
        running = true;
        cancel = false;
        Thread t = new Thread(() -> {
            try {
                if (AiKaraoke.busy()) throw new IOException("Hay una separación en curso: espera a que termine");
                File work = new File(app.getFilesDir(), "bench");
                work.mkdirs();
                if (work.getUsableSpace() < 80L * 1024 * 1024) throw new IOException("Hace falta 80 MB libres");
                l.onStatus("Comprobando el modelo…");
                File model = new AiSeparator(new AiSeparator.Callback() {
                    @Override
                    public void onProgress(float p) {
                        l.onStatus("Descargando el modelo: " + Math.round(p * 1000f) + " %");
                    }

                    @Override
                    public boolean cancelled() {
                        return cancel;
                    }
                }).ensureModel(app);
                Result r = run(model, work, new AndroidProbe(app, l));
                String rep = report(r);
                Diag.put("bench", rep);
                Diag.event("Benchmark: " + r.windowMs.length + " ventanas, mediana "
                        + median(r.windowMs, 1) + " ms, PSS pico " + (r.peakPssKb >> 10) + " MB");
                l.onDone(rep);
            } catch (Throwable e) {
                l.onError(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            } finally {
                running = false;
            }
        }, "dmg-ai-bench");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    /** Descripción del dispositivo (la misma del benchmark), para el informe de diagnóstico. */
    static String deviceInfo(Context c) {
        return new AndroidProbe(c, null).device();
    }

    private static final class AndroidProbe implements Probe {
        private final Context c;
        private final Listener l;

        AndroidProbe(Context c, Listener l) {
            this.c = c;
            this.l = l;
        }

        @Override
        public long pssKb() {
            try {
                return android.os.Debug.getPss();
            } catch (Throwable e) {
                return 0;
            }
        }

        @Override
        public String thermal() {
            try {
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
                    int s = pm.getCurrentThermalStatus();
                    String[] n = {"normal", "leve", "moderado", "severo", "crítico", "emergencia", "apagado"};
                    return s >= 0 && s < n.length ? n[s] : "código " + s;
                }
            } catch (Throwable ignored) {
            }
            return "no disponible";
        }

        @Override
        public String device() {
            StringBuilder sb = new StringBuilder();
            sb.append("Dispositivo: ").append(android.os.Build.MANUFACTURER).append(' ')
                    .append(android.os.Build.MODEL).append(" (Android ").append(android.os.Build.VERSION.RELEASE)
                    .append(", API ").append(android.os.Build.VERSION.SDK_INT).append(")\n");
            try {
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    sb.append("Procesador: ").append(android.os.Build.SOC_MANUFACTURER).append(' ')
                            .append(android.os.Build.SOC_MODEL).append('\n');
                } else {
                    sb.append("Procesador: ").append(android.os.Build.HARDWARE).append('\n');
                }
            } catch (Throwable ignored) {
            }
            sb.append("Núcleos: ").append(Runtime.getRuntime().availableProcessors()).append('\n');
            try {
                android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                sb.append("RAM total: ").append(mi.totalMem >> 20).append(" MB · libre ahora: ")
                        .append(mi.availMem >> 20).append(" MB · baja RAM: ")
                        .append(am.isLowRamDevice() ? "sí" : "no").append('\n');
            } catch (Throwable ignored) {
            }
            try {
                android.content.Intent b = c.registerReceiver(null,
                        new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
                if (b != null) {
                    int lv = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                    int sc = b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                    int pl = b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0);
                    sb.append("Batería: ").append(lv * 100 / Math.max(1, sc)).append(" % · ")
                            .append(pl != 0 ? "cargando" : "sin cargar").append('\n');
                }
            } catch (Throwable ignored) {
            }
            sb.append("App: DMG Sound ").append(versionName());
            return sb.toString();
        }

        private String versionName() {
            try {
                return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            } catch (Throwable e) {
                return "?";
            }
        }

        @Override
        public boolean cancelled() {
            return cancel;
        }

        @Override
        public void status(String s) {
            l.onStatus(s);
        }
    }
}
