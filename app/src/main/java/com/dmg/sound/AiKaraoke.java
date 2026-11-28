package com.dmg.sound;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;


import java.io.File;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Karaoke con inteligencia artificial: un modelo de separación de fuentes (MDX-Net, el mismo
 * tipo de red que usan los quitavoces profesionales) saca la voz y deja solo la pista.
 *
 * Funcionamiento: al activar el karaoke suena enseguida el quitavoz por DSP; en segundo plano
 * la IA procesa la canción (de 1 a 3 minutos según el teléfono) y, cuando termina, cambia a la
 * pista limpia en el mismo punto. El resultado queda guardado para la próxima vez.
 */
final class AiKaraoke {

    private static Handler mainHandler;

    private static synchronized Handler main() {
        if (mainHandler == null) mainHandler = new Handler(Looper.getMainLooper());
        return mainHandler;
    }
    private static final CopyOnWriteArraySet<Runnable> LISTENERS = new CopyOnWriteArraySet<>();

    private static volatile boolean busy;
    private static volatile String busyId = "";
    private static volatile float progress;
    private static volatile String error = "";
    /** Cancelación del trabajo actual. Cada trabajo tiene la suya: un hilo abandonado no se entera de la del siguiente. */
    private static volatile java.util.concurrent.atomic.AtomicBoolean jobCancel =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    /** Número del trabajo actual; un hilo abandonado (otro número) ya no toca el estado compartido. */
    private static volatile int jobGen;
    private static volatile long jobStartAt;
    private static volatile long lastProgressAt;
    private static volatile long cancelAt;
    /** Título de la canción en proceso (para la notificación). */
    private static volatile String busyTitle = "";
    /**
     * Última canción cancelada a mano o que falló: no se vuelve a lanzar sola hasta que el usuario lo
     * pida (apagar y encender el karaoke). Sin esto, el sync() del final de un trabajo fallido lo
     * relanzaría en bucle.
     */
    private static volatile String blockedId = "";
    /**
     * Canción que no se pudo proteger con el servicio en primer plano (Android lo rechazó o lo
     * detuvo). No se procesa sin protección: se reintenta cuando la app vuelve a estar visible.
     */
    private static volatile String deniedId = "";
    /** Mensaje del último fallo real (no cancelación) de una canción pedida por el usuario. */
    private static volatile String failure = "";
    /** Canción adelantada (siguiente de la cola) que falló: no se reintenta en bucle. */
    private static volatile String prefetchFailedId = "";
    private static final Object JOB_LOCK = new Object();

    static final String DENIED_MSG = "Android no permitió proteger la IA en segundo plano: abre DMG Sound para separar esta canción";

    /** Sin avance durante este tiempo, el trabajo se cancela (una ventana tarda segundos, no minutos). */
    static long stallMs = 5 * 60_000L;
    /** Tras pedir la cancelación, si el hilo no termina en este tiempo se abandona (no se puede matar). */
    static long graceMs = 60_000L;

    // contadores de la sesión (para el informe de diagnóstico)
    static volatile int nStarted, nOk, nFailed, nCancelled, nDenied, nAbandoned;
    static volatile String lastStats = "";

    /** Ejecuta la separación. Se puede sustituir en las pruebas de PC; en la app es siempre el real. */
    interface Runner {
        File run(Context app, Uri src, String key, File dir, AiSeparator.Callback cb) throws Exception;
    }

    static volatile Runner runner = AiKaraoke::runReal;

    /** Separador real; guarda tiempos por ventana para el informe de diagnóstico. */
    private static File runReal(Context app, Uri src, String key, File dir, AiSeparator.Callback cb) throws Exception {
        final java.util.ArrayList<Long> win = new java.util.ArrayList<>();
        final java.util.ArrayList<Long> net = new java.util.ArrayList<>();
        AiSeparator sep = new AiSeparator(cb).listen((i, total, wms, mms) -> {
            synchronized (win) {
                win.add(wms);
                net.add(mms);
            }
        });
        File out = sep.separate(app, src, key, dir);
        synchronized (win) {
            lastStats = win.size() + " ventanas · mediana " + median(win) + " ms (red " + median(net)
                    + " ms) · carga del modelo " + sep.sessionMs + " ms · " + AiSeparator.memNote;
        }
        return out;
    }

    private static long median(java.util.List<Long> l) {
        if (l.isEmpty()) return 0;
        java.util.ArrayList<Long> c = new java.util.ArrayList<>(l);
        java.util.Collections.sort(c);
        return c.get(c.size() / 2);
    }

    /** true mientras suena una pista ya separada (el quitavoz por DSP se apaga). */
    static volatile boolean stemActive;

    private AiKaraoke() {
    }

    static void addListener(Runnable r) {
        LISTENERS.add(r);
    }

    static void removeListener(Runnable r) {
        LISTENERS.remove(r);
    }

    private static void notifyUi() {
        try {
            main().post(() -> {
                for (Runnable r : LISTENERS) r.run();
            });
        } catch (Throwable ignored) {
            // sin hilo principal (pruebas): no hay interfaz que avisar
        }
    }

    static boolean busy() {
        return busy;
    }

    static int percent() {
        return Math.round(progress * 100f);
    }

    static String error() {
        return error;
    }

    static float progressValue() {
        return progress;
    }

    static CharSequence title() {
        return busyTitle;
    }

    /** Devuelve el último fallo real y lo borra, para que se avise una sola vez. */
    static String takeFailure() {
        String f = failure;
        failure = "";
        return f;
    }

    /**
     * Cancelación pedida por el usuario (botón de la notificación o de la app). Hace efecto al
     * terminar la ventana en curso; los temporales se borran al salir del separador.
     */
    static void cancelJob() {
        cancelJob("Procesamiento cancelado");
    }

    /** Igual que {@link #cancelJob()} con un motivo propio (p. ej. límite de tiempo de Android). */
    static void cancelJob(String reason) {
        if (!busy) return;
        blockedId = busyId;
        error = reason;
        requestCancel();
        Diag.event("Karaoke: cancelado (" + reason + ")");
        notifyUi();
    }

    /**
     * El servicio en primer plano se perdió a mitad de trabajo (Android lo rechazó o lo detuvo).
     * No se sigue sin protección: se cancela y se reintenta cuando la app vuelva a estar visible.
     */
    static void abortUnprotected(String reason) {
        if (!busy || jobCancel.get()) return;
        deniedId = busyId;
        error = reason;
        requestCancel();
        nDenied++;
        Diag.event("Karaoke: sin protección, se detiene (" + reason + ")");
        notifyUi();
    }

    /** Comprobación diferida: el trabajo gen debe estar protegido por el servicio en primer plano. */
    static void verifyProtection(int gen) {
        if (busy && jobGen == gen && KaraokeService.state != KaraokeService.FOREGROUND) {
            abortUnprotected(DENIED_MSG);
        }
    }

    private static void requestCancel() {
        jobCancel.set(true);
        if (cancelAt == 0) cancelAt = System.currentTimeMillis();
    }

    /** La app volvió a primer plano: lo rechazado por falta de servicio se puede intentar otra vez. */
    static void onAppVisible(Context ctx, Player p) {
        if (deniedId.isEmpty()) return;
        deniedId = "";
        if (DENIED_MSG.equals(error)) error = "";
        sync(ctx, p);
    }

    static final int HEALTH_OK = 0;
    static final int HEALTH_CANCELLED = 1;
    static final int HEALTH_ABANDONED = 2;

    /**
     * Perro guardián (lo llama el servicio cada pocos segundos). Sin avance durante stallMs se cancela;
     * si tras graceMs el hilo sigue sin terminar (bloqueado en el decodificador o en la red), se
     * abandona: el estado queda libre y el hilo viejo ya no puede tocarlo.
     */
    static int checkHealth(long now) {
        if (!busy) return HEALTH_OK;
        if (cancelAt == 0 && now - lastProgressAt > stallMs) {
            cancelJob("La IA dejó de avanzar y se canceló");
            return HEALTH_CANCELLED;
        }
        if (cancelAt != 0 && now - cancelAt > graceMs) {
            String id;
            synchronized (JOB_LOCK) {
                if (!busy) return HEALTH_OK;
                id = busyId;
                jobGen++;
                busy = false;
                busyId = "";
                busyTitle = "";
                cancelAt = 0;
            }
            blockedId = id;
            error = "La IA no respondió y se detuvo";
            nAbandoned++;
            Diag.event("Karaoke: hilo abandonado tras no responder a la cancelación (" + id + ")");
            notifyUi();
            return HEALTH_ABANDONED;
        }
        return HEALTH_OK;
    }

    /** Estado en texto para el informe de diagnóstico. */
    static String stateText() {
        long now = System.currentTimeMillis();
        StringBuilder sb = new StringBuilder();
        sb.append("Ocupada: ").append(busy ? "sí (" + busyTitle + ", " + percent() + " %, "
                + (now - jobStartAt) / 1000 + " s, último avance hace " + (now - lastProgressAt) / 1000 + " s)" : "no").append('\n');
        sb.append("Cancelación pedida: ").append(busy && jobCancel.get() ? "sí" : "no").append('\n');
        sb.append("Pista separada sonando: ").append(stemActive ? "sí" : "no").append('\n');
        sb.append("Mensaje: ").append(error.isEmpty() ? "—" : error).append('\n');
        sb.append("Bloqueada hasta reintento manual: ").append(blockedId.isEmpty() ? "—" : blockedId).append('\n');
        sb.append("Esperando a la app (sin servicio): ").append(deniedId.isEmpty() ? "—" : deniedId).append('\n');
        sb.append("Trabajos en esta sesión: iniciados ").append(nStarted).append(", completos ").append(nOk)
                .append(", fallidos ").append(nFailed).append(", cancelados ").append(nCancelled)
                .append(", sin servicio ").append(nDenied).append(", abandonados ").append(nAbandoned).append('\n');
        sb.append("Último trabajo: ").append(lastStats.isEmpty() ? "—" : lastStats);
        return sb.toString();
    }

    // ------------------------------------------------------------------ cola y cambio de pista

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "ai");
        if (!d.exists()) {
            d.mkdirs();
            // versión anterior: guardaba en la caché, que Android puede vaciar sola
            File old = new File(c.getCacheDir(), "ai");
            File[] fs = old.listFiles();
            if (fs != null) for (File x : fs) x.delete();
            old.delete();
        }
        return d;
    }

    private static String key(String id) {
        return id.replaceAll("[^A-Za-z0-9]", "_");
    }

    private static File stemFile(Context c, String id) {
        return new File(dir(c), key(id) + ".wav");
    }

    private static File voiceFile(Context c, String id) {
        return new File(dir(c), key(id) + ".v.wav");
    }

    private static File mixFile(Context c, String id, float g) {
        return new File(dir(c), key(id) + ".m" + Math.round(g * 100) + ".wav");
    }

    /** Archivo que debe sonar ahora: la pista sola o la pista con un poco de voz guía. */
    private static File desired(Context c, String id) {
        float g = SoundSettings.guide();
        if (g < 0.01f || !voiceFile(c, id).exists()) return stemFile(c, id);
        return mixFile(c, id, g);
    }

    private static boolean isStemUri(Context c, Uri u) {
        if (u == null || !"file".equals(u.getScheme()) || u.getPath() == null) return false;
        return u.getPath().startsWith(dir(c).getPath());
    }

    /** Mira el estado deseado (voz quitada o no) y lo aplica a la canción actual. Hilo principal. */
    static void sync(Context ctx, Player p) {
        if (p == null) return;
        final Context app = ctx.getApplicationContext();
        MediaItem item = p.getCurrentMediaItem();
        if (item == null || item.localConfiguration == null) {
            stemActive = false;
            return;
        }
        Uri uri = item.localConfiguration.uri;
        boolean swapped = isStemUri(app, uri);
        boolean want = SoundSettings.vocalCut() > 0.01f;
        stemActive = swapped && want;

        if (!want) {
            blockedId = "";
            prefetchFailedId = "";
            if (busy) requestCancel();
            if (swapped) swapBack(p, item);
            stemActive = false;
            return;
        }
        final String id = item.mediaId;
        if (!id.equals(blockedId)) blockedId = "";
        File ready = stemFile(app, id);
        if (ready.exists() && ready.length() > 1000 && SoundSettings.guide() >= 0.01f
                && !voiceFile(app, id).exists() && !busy && sourceFor(id, uri != null && swapped ? origUri(item, uri) : uri) != null) {
            // pista creada con una versión anterior: no tiene la voz guardada. Se vuelve a procesar una vez.
            if (swapped) swapBack(p, item);
            final File old = ready;
            error = "";
            main().postDelayed(() -> {
                old.delete();
                sync(app, p);
            }, 700);
            return;
        }
        if (ready.exists() && ready.length() > 1000) {
            final File want2 = desired(app, id);
            if (swapped && uri.getPath() != null && uri.getPath().equals(want2.getPath())) {
                prefetchNext(app, p);
                return;
            }
            if (!want2.exists()) {
                // falta la mezcla con este nivel de voz guía: se crea en segundo plano (1-3 s)
                if (!mixing) {
                    mixing = true;
                    final Player pm = p;
                    final float g = SoundSettings.guide();
                    new Thread(() -> {
                        try {
                            mix(stemFile(app, id), voiceFile(app, id), g, want2);
                        } catch (Throwable e) {
                            want2.delete();
                        }
                        mixing = false;
                        main().post(() -> sync(app, pm));
                    }, "dmg-ai-mix").start();
                }
                return;
            }
            swapTo(p, item, want2);
            stemActive = true;
            notifyUi();
            prefetchNext(app, p);
            return;
        }
        if (swapped) return;
        if (busy) {
            // si la IA está con otra canción (adelantada), se cancela para atender esta ya
            if (!busyId.equals(id)) requestCancel();
            return;
        }
        final Uri src = sourceFor(id, uri);
        if (src == null) {
            error = "Descarga la canción para usar la IA";
            notifyUi();
            return;
        }
        if (id.equals(blockedId)) return;   // el usuario la canceló: no se reinicia sola
        if (id.equals(deniedId)) {           // sin servicio en primer plano no se procesa
            error = DENIED_MSG;
            notifyUi();
            return;
        }
        if (AiBenchmark.running) {
            error = "Espera a que termine la medición de rendimiento";
            notifyUi();
            return;
        }
        error = "";
        startJob(app, p, id, titleOf(item), src, true);
    }

    private static String titleOf(MediaItem item) {
        try {
            CharSequence t = item.mediaMetadata.title;
            return t == null ? "" : t.toString();
        } catch (Throwable e) {
            return "";
        }
    }

    /** Procesa en segundo plano. current=false: se adelanta la siguiente canción de la cola. */
    private static void startJob(final Context app, final Player pl, final String id, final String title,
                                 final Uri src, final boolean current) {
        final int gen;
        final java.util.concurrent.atomic.AtomicBoolean myCancel = new java.util.concurrent.atomic.AtomicBoolean(false);
        synchronized (JOB_LOCK) {
            if (busy) return;   // un solo trabajo a la vez, aunque lleguen dos peticiones seguidas
            busy = true;
            busyId = id;
            busyTitle = title == null ? "" : title;
            progress = 0f;
            jobCancel = myCancel;
            gen = ++jobGen;
            jobStartAt = System.currentTimeMillis();
            lastProgressAt = jobStartAt;
            cancelAt = 0;
            if (current) failure = "";
        }
        // Sin servicio en primer plano no se procesa: Android podría matar el proceso a mitad y
        // dejar la CPU trabajando sin aviso. Se informa y se reintenta cuando la app esté visible.
        if (!KaraokeService.start(app)) {
            synchronized (JOB_LOCK) {
                if (jobGen == gen) {
                    busy = false;
                    busyId = "";
                    busyTitle = "";
                }
            }
            deniedId = id;
            nDenied++;
            if (current) error = DENIED_MSG;
            Diag.event("Karaoke: Android rechazó el servicio en primer plano (" + KaraokeService.lastStartError + ")");
            notifyUi();
            return;
        }
        nStarted++;
        Diag.event("Karaoke: inicia " + (current ? "" : "(adelantada) ") + "«" + busyTitle + "»");
        notifyUi();
        // si en 10 s el servicio no llegó a primer plano (Android no lo arrancó), se detiene el trabajo
        try {
            main().postDelayed(() -> verifyProtection(gen), 10_000L);
        } catch (Throwable ignored) {
            // sin hilo principal (pruebas)
        }
        final long t0 = jobStartAt;
        Thread t = new Thread(() -> {
            File out = null;
            String result = "ok";
            try {
                cleanOrphans(dir(app));
                out = runner.run(app, src, key(id), dir(app), new AiSeparator.Callback() {
                    private int lastPct = -1;

                    @Override
                    public void onProgress(float p) {
                        if (jobGen != gen) return;   // trabajo abandonado
                        progress = p;
                        lastProgressAt = System.currentTimeMillis();
                        // la descarga del modelo avisa cada 64 KB (≈ 1.000 veces): a la interfaz y a la
                        // notificación solo les importa el cambio de porcentaje
                        int pct = Math.round(p * 100f);
                        if (pct != lastPct) {
                            lastPct = pct;
                            notifyUi();
                        }
                    }

                    @Override
                    public boolean cancelled() {
                        return myCancel.get();
                    }
                });
                if (myCancel.get()) throw new java.io.IOException("cancelado");
                if (out == null || !out.exists() || out.length() < 1000) {
                    throw new java.io.IOException("la IA no generó la pista");
                }
                trimCache(app, out);
            } catch (Throwable e) {
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                result = myCancel.get() ? "cancelado" : "fallo: " + msg;
                if (!myCancel.get() && jobGen == gen) {
                    if (current) {
                        error = "La IA no pudo procesar: " + msg;
                        failure = error;
                        blockedId = id;   // no reintentar sola en bucle
                    } else {
                        prefetchFailedId = id;
                    }
                }
            } finally {
                boolean mine;
                synchronized (JOB_LOCK) {
                    mine = jobGen == gen;
                    if (mine) {
                        busy = false;
                        busyId = "";
                        busyTitle = "";
                        cancelAt = 0;
                    }
                }
                if (mine) {
                    if (result.equals("ok")) nOk++;
                    else if (result.equals("cancelado")) nCancelled++;
                    else nFailed++;
                }
                Diag.event("Karaoke: " + (mine ? "" : "(hilo abandonado) ") + "termina en "
                        + (System.currentTimeMillis() - t0) / 1000 + " s · " + result);
            }
            if (jobGen == gen || !busy) {
                main().post(() -> {
                    sync(app, pl);
                    notifyUi();
                });
            }
        }, "dmg-ai-karaoke");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    /**
     * Si el proceso murió a mitad de una separación quedan temporales (PCM, .part) que ocupan
     * decenas de MB. Se borran los de más de una hora; los de un trabajo activo son recientes.
     */
    private static void cleanOrphans(File d) {
        try {
            File[] fs = d.listFiles();
            if (fs == null) return;
            long old = System.currentTimeMillis() - 3600_000L;
            for (File f : fs) {
                String n = f.getName();
                boolean tmp = (n.startsWith("tmp_") && n.endsWith(".pcm")) || n.endsWith(".part")
                        || n.endsWith(".vpart") || n.endsWith(".tmp");
                if (tmp && f.lastModified() < old) f.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    /** Con el karaoke activo, la IA va preparando la siguiente canción mientras suena esta. */
    private static void prefetchNext(Context app, Player p) {
        try {
            if (busy || mixing || AiBenchmark.running || SoundSettings.vocalCut() <= 0.01f) return;
            int n = p.getNextMediaItemIndex();
            if (n < 0 || n == p.getCurrentMediaItemIndex()) return;
            MediaItem nx = p.getMediaItemAt(n);
            if (nx.localConfiguration == null) return;
            String id = nx.mediaId;
            if (isStemUri(app, nx.localConfiguration.uri)) return;
            File st = stemFile(app, id);
            if (st.exists() && st.length() > 1000 && voiceFile(app, id).exists()) return;
            Uri src = sourceFor(id, nx.localConfiguration.uri);
            if (src == null) return;
            if (id.equals(blockedId) || id.equals(prefetchFailedId) || id.equals(deniedId)) return;
            startJob(app, p, id, titleOf(nx), src, false);
        } catch (Throwable ignored) {
        }
    }

    private static volatile boolean mixing;

    /** pista + g · voz → archivo (lee y escribe en flujo, sin cargar todo en memoria). */
    private static void mix(File inst, File voice, float g, File out) throws java.io.IOException {
        File tmp = new File(out.getPath() + ".tmp");
        try (java.io.RandomAccessFile a = new java.io.RandomAccessFile(inst, "r");
             java.io.RandomAccessFile b = new java.io.RandomAccessFile(voice, "r");
             java.io.RandomAccessFile o = new java.io.RandomAccessFile(tmp, "rw")) {
            long len = Math.min(a.length(), b.length()) - 44;
            byte[] h = new byte[44];
            a.readFully(h);
            b.seek(44);
            o.setLength(0);
            o.write(h);
            byte[] ba = new byte[1 << 16];
            byte[] bb = new byte[1 << 16];
            long left = len - (len % 4);
            while (left > 0) {
                int n = (int) Math.min(ba.length, left);
                a.readFully(ba, 0, n);
                b.readFully(bb, 0, n);
                for (int i = 0; i + 1 < n; i += 2) {
                    int x = (short) ((ba[i] & 0xFF) | (ba[i + 1] << 8));
                    int v = (short) ((bb[i] & 0xFF) | (bb[i + 1] << 8));
                    int y = AiSeparator.pcm16((x + g * v) / 32767f);
                    ba[i] = (byte) y;
                    ba[i + 1] = (byte) (y >> 8);
                }
                o.write(ba, 0, n);
                left -= n;
            }
        }
        out.delete();
        if (!tmp.renameTo(out)) throw new java.io.IOException("No se pudo guardar la mezcla");
    }

    private static Uri origUri(MediaItem item, Uri uri) {
        Bundle ex = item.requestMetadata.extras;
        String o = ex == null ? null : ex.getString("orig");
        return o == null ? uri : Uri.parse(o);
    }

    private static Uri sourceFor(String id, Uri uri) {
        if (id.startsWith("yt:")) {
            return Downloads.has(id) ? Uri.fromFile(Downloads.file(id)) : null;
        }
        String s = uri.getScheme();
        if ("file".equals(s) || "content".equals(s)) return uri;
        return null;
    }

    private static void swapTo(Player p, MediaItem item, File wav) {
        long pos = p.getCurrentPosition();
        int idx = p.getCurrentMediaItemIndex();
        Bundle b = new Bundle();
        Bundle old = item.requestMetadata.extras;
        String orig = old != null && old.getString("orig") != null ? old.getString("orig")
                : item.localConfiguration.uri.toString();
        b.putString("orig", orig);
        Uri u = Uri.fromFile(wav);
        MediaItem n = item.buildUpon()
                .setUri(u)
                .setRequestMetadata(new MediaItem.RequestMetadata.Builder()
                        .setMediaUri(u).setExtras(b).build())
                .build();
        p.replaceMediaItem(idx, n);
        p.seekTo(idx, pos);
    }

    private static void swapBack(Player p, MediaItem item) {
        Bundle ex = item.requestMetadata.extras;
        String orig = ex == null ? null : ex.getString("orig");
        if (orig == null) return;
        long pos = p.getCurrentPosition();
        int idx = p.getCurrentMediaItemIndex();
        Uri u = Uri.parse(orig);
        MediaItem n = item.buildUpon()
                .setUri(u)
                .setRequestMetadata(new MediaItem.RequestMetadata.Builder().setMediaUri(u).build())
                .build();
        p.replaceMediaItem(idx, n);
        p.seekTo(idx, pos);
    }

    private static void trimCache(Context ctx, File keep) {
        File[] fs = dir(ctx).listFiles();
        if (fs == null) return;
        String base = keep.getName().replace(".wav", "");
        java.util.Arrays.sort(fs, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        long total = 0;
        long free = ctx.getFilesDir().getUsableSpace();
        long used = 0;
        for (File f : fs) used += f.length();
        // todo lo que se pueda: 40 % del espacio libre más lo ya usado, entre 450 MB y 8 GB
        long limit = Math.max(450L << 20, Math.min(8L << 30, (long) ((free + used) * 0.4)));
        for (File f : fs) {
            boolean current = f.getName().startsWith(base);
            total += f.length();
            if (!current && total > limit) f.delete();
        }
    }
}
