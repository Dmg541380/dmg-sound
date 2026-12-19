package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONArray;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Canciones descargadas para escuchar sin internet. Se guardan en la carpeta privada de la
 * app (no necesita permisos) y se reproducen desde el archivo.
 */
final class Downloads {

    interface Listener {
        void onDownloadsChanged();
    }

    private static final long CHUNK = 2L * 1024 * 1024;
    private static final byte[] POST_BODY = new byte[]{0x78, 0};

    private static final List<Track> done = new ArrayList<>();
    private static final Map<String, Float> active = new ConcurrentHashMap<>();
    private static final CopyOnWriteArraySet<Listener> listeners = new CopyOnWriteArraySet<>();
    private static final ExecutorService exec = Executors.newFixedThreadPool(2);
    private static final Handler main = new Handler(Looper.getMainLooper());

    private static Context app;
    private static File dir;
    private static SharedPreferences prefs;

    private Downloads() {
    }

    static synchronized void init(Context c) {
        app = c.getApplicationContext();
        File base = app.getExternalFilesDir("music");
        dir = base != null ? base : new File(app.getFilesDir(), "music");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        prefs = app.getSharedPreferences("dmg_downloads", Context.MODE_PRIVATE);
        done.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("items", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                Track t = Track.fromJson(arr.getJSONObject(i));
                if (!t.id.isEmpty() && file(t.id).exists()) done.add(t);
            }
        } catch (Exception ignored) {
            done.clear();
        }
    }

    static void addListener(Listener l) {
        listeners.add(l);
    }

    static void removeListener(Listener l) {
        listeners.remove(l);
    }

    static File file(String id) {
        return new File(dir, id.replaceAll("[^A-Za-z0-9_-]", "_") + ".audio");
    }

    static synchronized boolean has(String id) {
        if (dir == null) return false;
        for (Track t : done) {
            if (t.id.equals(id)) return file(id).exists();
        }
        return false;
    }

    /** Progreso 0..1 si se está descargando; -1 si no. */
    static float progress(String id) {
        Float f = active.get(id);
        return f == null ? -1f : f;
    }

    static synchronized List<Track> tracks() {
        return new ArrayList<>(done);
    }

    /** Empieza a descargar una canción de YouTube Music. */
    static void start(final Track t) {
        enqueue(t, true, null);
    }

    /** Cuántas canciones de la lista todavía se pueden descargar. */
    static int pending(List<Track> tracks) {
        int n = 0;
        for (Track t : tracks) {
            if (t.isYoutube() && !has(t.id) && !active.containsKey(t.id)) n++;
        }
        return n;
    }

    /** Descarga una lista completa (playlist, favoritos…) de a 2 canciones a la vez. */
    static int startAll(List<Track> tracks, final String label) {
        final List<Track> todo = new ArrayList<>();
        for (Track t : tracks) {
            if (t.isYoutube() && !has(t.id) && !active.containsKey(t.id)) todo.add(t);
        }
        if (todo.isEmpty()) {
            toast("Todo «" + label + "» ya está descargado");
            return 0;
        }
        final java.util.concurrent.atomic.AtomicInteger left =
                new java.util.concurrent.atomic.AtomicInteger(todo.size());
        final java.util.concurrent.atomic.AtomicInteger failed =
                new java.util.concurrent.atomic.AtomicInteger();
        toast("Descargando " + todo.size() + (todo.size() == 1 ? " canción" : " canciones")
                + " de «" + label + "»…");
        for (Track t : todo) {
            enqueue(t, false, ok -> {
                if (!ok) failed.incrementAndGet();
                if (left.decrementAndGet() == 0) {
                    int bad = failed.get();
                    toast(bad == 0 ? "«" + label + "» lista sin internet"
                            : "«" + label + "»: " + (todo.size() - bad) + " descargadas, "
                            + bad + " con error");
                }
            });
        }
        return todo.size();
    }

    private interface Done {
        void finished(boolean ok);
    }

    private static void enqueue(final Track t, final boolean loud, final Done cb) {
        if (!t.isYoutube() || has(t.id) || active.containsKey(t.id)) {
            if (cb != null) cb.finished(true);
            return;
        }
        active.put(t.id, 0f);
        notifyChanged();
        if (loud) toast("Descargando «" + t.title + "»…");
        exec.execute(() -> {
            boolean ok = false;
            try {
                download(t);
                synchronized (Downloads.class) {
                    done.add(0, t);
                    save();
                }
                ok = true;
                if (loud) toast("Lista para escuchar sin internet: «" + t.title + "»");
            } catch (Exception e) {
                Diag.playbackError("descarga " + t.id, e);
                if (loud) toast("No se pudo descargar: " + (e.getMessage() != null
                        ? e.getMessage() : e.getClass().getSimpleName()));
            } finally {
                active.remove(t.id);
                notifyChanged();
                if (cb != null) cb.finished(ok);
            }
        });
    }

    static synchronized void remove(Track t) {
        //noinspection ResultOfMethodCallIgnored
        file(t.id).delete();
        for (int i = 0; i < done.size(); i++) {
            if (done.get(i).id.equals(t.id)) {
                done.remove(i);
                break;
            }
        }
        save();
        notifyChanged();
    }

    private static void save() {
        try {
            JSONArray arr = new JSONArray();
            for (Track t : done) arr.put(t.toJson());
            prefs.edit().putString("items", arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------ descarga

    private static void download(Track t) throws Exception {
        String url = YtMusic.resolveAudioUrl(t.id.substring(3));
        long total = contentLength(url);
        File target = file(t.id);
        File part = new File(target.getPath() + ".part");
        long pos = 0;
        int rn = 0;
        // los servidores alternos no entienden el parámetro «range»: van con la cabecera Range
        boolean useParam = !YtProxy.isProxyUrl(url);
        long lastNotify = 0;
        try (OutputStream os = new FileOutputStream(part)) {
            while (total <= 0 || pos < total) {
                long end = (total > 0 ? Math.min(pos + CHUNK, total) : pos + CHUNK) - 1;
                HttpURLConnection c;
                int code;
                try {
                    c = open(url, pos, end, rn++, useParam);
                    code = c.getResponseCode();
                } catch (IOException io) {
                    if (pos == 0 && useParam) {
                        useParam = false; // segunda forma de pedir rangos
                        continue;
                    }
                    throw io;
                }
                if (code / 100 != 2) {
                    c.disconnect();
                    if (pos == 0 && useParam) {
                        useParam = false;
                        continue;
                    }
                    throw new IOException("YouTube respondió " + code);
                }
                long got = 0;
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[32 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        os.write(buf, 0, n);
                        got += n;
                    }
                } finally {
                    c.disconnect();
                }
                pos += got;
                if (got == 0) break;
                active.put(t.id, total > 0 ? Math.min(1f, pos / (float) total) : 0.5f);
                long now = System.currentTimeMillis();
                if (now - lastNotify > 200) {
                    lastNotify = now;
                    notifyChanged();
                }
                if (total <= 0 && got < CHUNK) break;
            }
        }
        if (pos < 10_000 || (total > 0 && pos < total)) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw new IOException("la descarga quedó incompleta");
        }
        //noinspection ResultOfMethodCallIgnored
        target.delete();
        if (!part.renameTo(target)) throw new IOException("no se pudo guardar el archivo");
    }

    private static long contentLength(String url) {
        int i = url.indexOf("clen=");
        if (i < 0) return -1;
        int j = i + 5;
        int k = j;
        while (k < url.length() && Character.isDigit(url.charAt(k))) k++;
        try {
            return Long.parseLong(url.substring(j, k));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static HttpURLConnection open(String url, long from, long to, int rn, boolean param)
            throws IOException {
        String full = url;
        boolean proxy = YtProxy.isProxyUrl(url);
        if (!proxy && !full.contains("&rn=")) full += "&rn=" + rn;
        if (param) full += "&range=" + from + "-" + to;
        HttpURLConnection c = (HttpURLConnection) new URL(full).openConnection();
        c.setConnectTimeout(20_000);
        c.setReadTimeout(30_000);
        for (Map.Entry<String, String> h : YtResolver.headersFor(url).entrySet()) {
            c.setRequestProperty(h.getKey(), h.getValue());
        }
        if (!param) c.setRequestProperty("Range", "bytes=" + from + "-" + to);
        if (proxy || YtFallback.isTvUrl(url)) return c;   // GET normal con rango
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(POST_BODY.length);
        try (OutputStream os = c.getOutputStream()) {
            os.write(POST_BODY);
        }
        return c;
    }

    // ------------------------------------------------------------ avisos

    private static void notifyChanged() {
        main.post(() -> {
            for (Listener l : listeners) l.onDownloadsChanged();
        });
    }

    private static void toast(final String msg) {
        main.post(() -> Toast.makeText(app, msg, Toast.LENGTH_SHORT).show());
    }
}
