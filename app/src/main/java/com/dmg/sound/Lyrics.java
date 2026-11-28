package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Letras para el modo karaoke. Se buscan en LRCLIB (servicio abierto y gratuito de letras
 * sincronizadas) y se guardan en el teléfono para volver a verlas sin internet.
 */
final class Lyrics {

    static final class Line {
        /** Momento en que empieza la línea (ms), o -1 si la letra no está sincronizada. */
        final long ms;
        final String text;

        Line(long ms, String text) {
            this.ms = ms;
            this.text = text;
        }
    }

    static final class Result {
        final List<Line> lines;
        final boolean synced;
        /** Mensaje para mostrar cuando no hay letra; vacío si hay. */
        final String message;

        Result(List<Line> lines, boolean synced, String message) {
            this.lines = lines;
            this.synced = synced;
            this.message = message;
        }
    }

    interface Callback {
        void onResult(Result r);
    }

    private static final Pattern STAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
    private static final String BASE = "https://lrclib.net/api/";
    private static final ExecutorService exec = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static File cacheDir;
    private static SharedPreferences tune;

    private Lyrics() {
    }

    static void init(Context c) {
        tune = c.getApplicationContext().getSharedPreferences("dmg_lyrics", Context.MODE_PRIVATE);
        cacheDir = new File(c.getApplicationContext().getCacheDir(), "lyrics");
        //noinspection ResultOfMethodCallIgnored
        cacheDir.mkdirs();
    }

    /** Ajuste de sincronía de esta canción en ms (positivo = la letra sale antes). */
    static long offset(String id) {
        return tune == null ? 0L : tune.getLong("off_" + id, 0L);
    }

    static void setOffset(String id, long ms) {
        if (tune != null) tune.edit().putLong("off_" + id, ms).apply();
    }

    static void load(final Track t, final Callback cb) {
        load(t, 0, cb);
    }

    /** Busca la letra en segundo plano y responde en el hilo principal. rank>0 = otra letra. */
    static void load(final Track t, final int rank, final Callback cb) {
        exec.execute(() -> {
            Result r;
            try {
                r = fetch(t, rank);
            } catch (Exception e) {
                r = new Result(new ArrayList<Line>(), false,
                        "No pude buscar la letra. Revisa tu conexión a internet.");
            }
            final Result out = r;
            main.post(() -> cb.onResult(out));
        });
    }

    private static Result fetch(Track t, int rank) throws Exception {
        String[] raw = rank == 0 ? readCache(t.id) : null;
        boolean cached = raw != null;
        if (!cached) {
            raw = query(t, rank);
            if (raw != null) writeCache(t.id, raw);
        }
        if (raw == null) {
            return new Result(new ArrayList<Line>(), false,
                    "No encontré la letra de esta canción.");
        }
        if (raw[0] != null && !raw[0].trim().isEmpty()) {
            List<Line> lines = parseLrc(raw[0]);
            if (!lines.isEmpty()) return new Result(lines, true, "");
        }
        if (raw[1] != null && !raw[1].trim().isEmpty()) {
            List<Line> lines = new ArrayList<>();
            for (String s : raw[1].split("\\r?\\n")) lines.add(new Line(-1, s.trim()));
            return new Result(lines, false, "");
        }
        return new Result(new ArrayList<Line>(), false, "No encontré la letra de esta canción.");
    }

    // ------------------------------------------------------------ red

    /** Devuelve {sincronizada, simple} o null si no hay nada. */
    private static String[] query(Track t, int rank) throws Exception {
        String title = cleanTitle(t.title);
        String artist = cleanArtist(t.artist);
        int dur = (int) t.durationSec;

        if (rank == 0) {
            // Coincidencia exacta de nombre y artista; solo se acepta si la duración cuadra
            String url = BASE + "get?track_name=" + enc(title) + "&artist_name=" + enc(artist)
                    + (dur > 0 ? "&duration=" + dur : "");
            String body = http(url);
            if (body != null) {
                JSONObject o = new JSONObject(body);
                double d = o.optDouble("duration", 0);
                boolean durOk = dur <= 0 || d <= 0 || Math.abs(d - dur) <= 5;
                String[] r = {o.optString("syncedLyrics", ""), o.optString("plainLyrics", "")};
                if (durOk && (!r[0].isEmpty() || !r[1].isEmpty())) return r;
            }
        }

        // Búsqueda tolerante: cada candidato recibe puntos por nombre, artista y duración
        String body = http(BASE + "search?q=" + enc(title + " " + artist));
        if (body == null) return null;
        JSONArray arr = new JSONArray(body);
        final List<JSONObject> cands = new ArrayList<>();
        final List<Integer> scores = new ArrayList<>();
        String nt = norm(title);
        String na = norm(artist);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            boolean synced = !o.optString("syncedLyrics", "").isEmpty();
            if (!synced && o.optString("plainLyrics", "").isEmpty()) continue;
            int score = synced ? 4 : 0;
            String ct = norm(o.optString("trackName", ""));
            if (ct.equals(nt)) score += 8;
            else if (!nt.isEmpty() && (ct.contains(nt) || nt.contains(ct))) score += 3;
            else score -= 10;
            String ca = norm(o.optString("artistName", ""));
            if (!na.isEmpty() && (ca.contains(na) || na.contains(ca))) score += 5;
            else score -= 3;
            // Versiones en vivo, remix o instrumentales casi nunca coinciden con el audio
            String raw = (ct + " " + norm(o.optString("albumName", ""))).trim();
            for (String bad : new String[]{"live", "en vivo", "remix", "karaoke", "instrumental",
                    "acoustic", "acustic", "sped up", "slowed"}) {
                if (raw.contains(bad) && !nt.contains(bad)) score -= 6;
            }
            double d = o.optDouble("duration", 0);
            if (dur > 0 && d > 0) {
                double diff = Math.abs(d - dur);
                if (diff <= 2) score += 9;
                else if (diff <= 5) score += 4;
                else if (diff <= 10) score -= 2;
                else score -= 12;
            }
            if (score < 3) continue;
            // inserción ordenada de mayor a menor puntaje
            int pos = 0;
            while (pos < scores.size() && scores.get(pos) >= score) pos++;
            cands.add(pos, o);
            scores.add(pos, score);
        }
        if (cands.isEmpty()) return null;
        JSONObject pick = cands.get(rank % cands.size());
        return new String[]{pick.optString("syncedLyrics", ""), pick.optString("plainLyrics", "")};
    }

    /** Minúsculas, sin acentos ni signos, para comparar nombres. */
    private static String norm(String s) {
        if (s == null) return "";
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ")
                .trim();
    }

    /** GET que devuelve el texto, o null si el servicio responde "no existe" (404). */
    private static String http(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(15_000);
        c.setRequestProperty("User-Agent", "DMGSound/2.8 (Android)");
        try {
            int code = c.getResponseCode();
            if (code == 404) return null;
            if (code / 100 != 2) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream();
                 BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                char[] buf = new char[4096];
                int n;
                while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
                return sb.toString();
            }
        } finally {
            c.disconnect();
        }
    }

    private static String enc(String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8");
    }

    // ------------------------------------------------------------ limpieza de nombres

    static String cleanTitle(String s) {
        String t = s == null ? "" : s;
        t = t.replaceAll("(?i)[(\\[][^)\\]]*(official|video|audio|lyric|letra|visuali[sz]er|hd|4k|remaster|"
                + "en vivo|live|clip|oficial)[^)\\]]*[)\\]]", " ");
        t = t.replaceAll("(?i)[(\\[]\\s*(ft|feat)\\b[^)\\]]*[)\\]]", " ");
        t = t.replaceAll("(?i)\\s*[-–|]\\s*(official|video|audio|lyrics?|letra|remaster).*$", " ");
        t = t.replaceAll("(?i)\\s+(ft\\.?|feat\\.?)\\s+.*$", " ");
        return t.replaceAll("\\s+", " ").trim();
    }

    static String cleanArtist(String s) {
        String a = s == null ? "" : s;
        a = a.replaceAll("(?i)\\s*-\\s*topic$", "").replaceAll("(?i)vevo$", "");
        a = a.split("(?i)\\s*(,|&|\\bx\\b|\\bft\\.?\\b|\\bfeat\\.?\\b|•)\\s*")[0];
        return a.trim();
    }

    // ------------------------------------------------------------ LRC

    static List<Line> parseLrc(String lrc) {
        List<Line> out = new ArrayList<>();
        for (String raw : lrc.split("\\r?\\n")) {
            Matcher m = STAMP.matcher(raw);
            List<Long> stamps = new ArrayList<>();
            int end = 0;
            while (m.find() && m.start() == end) {
                long min = Long.parseLong(m.group(1));
                long sec = Long.parseLong(m.group(2));
                long ms = 0;
                String f = m.group(3);
                if (f != null) {
                    ms = Long.parseLong(f);
                    if (f.length() == 1) ms *= 100;
                    else if (f.length() == 2) ms *= 10;
                }
                stamps.add(min * 60_000 + sec * 1000 + ms);
                end = m.end();
            }
            if (stamps.isEmpty()) continue;
            String text = raw.substring(end).trim();
            for (long ms : stamps) out.add(new Line(ms, text));
        }
        Collections.sort(out, (a, b) -> Long.compare(a.ms, b.ms));
        return out;
    }

    // ------------------------------------------------------------ caché en el teléfono

    private static File cacheFile(String id) {
        return new File(cacheDir, id.replaceAll("[^A-Za-z0-9_-]", "_") + "_v2.json");
    }

    private static String[] readCache(String id) {
        if (cacheDir == null) return null;
        File f = cacheFile(id);
        if (!f.exists()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            while (n < b.length) {
                int r = in.read(b, n, b.length - n);
                if (r < 0) break;
                n += r;
            }
            JSONObject o = new JSONObject(new String(b, 0, n, StandardCharsets.UTF_8));
            return new String[]{o.optString("s", ""), o.optString("p", "")};
        } catch (Exception e) {
            return null;
        }
    }

    private static void writeCache(String id, String[] v) {
        if (cacheDir == null) return;
        try (FileOutputStream out = new FileOutputStream(cacheFile(id))) {
            JSONObject o = new JSONObject();
            o.put("s", v[0]);
            o.put("p", v[1]);
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }
}
