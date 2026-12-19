package com.dmg.sound;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Tercera vía: cuando YouTube bloquea las peticiones que salen de tu conexión, el audio se pide a
 * servidores públicos de Invidious y Piped (programas libres que hablan con YouTube desde SU propia
 * conexión y te pasan el audio). Así tu IP bloqueada no toca YouTube. La lista de servidores se
 * baja de los directorios oficiales de cada proyecto y se prueban varios hasta que uno responda.
 */
final class YtProxy {

    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0";

    private static final String INVIDIOUS_DIR = "https://api.invidious.io/instances.json?sort_by=health";
    private static final String PIPED_DIR = "https://piped-instances.kavin.rocks/";

    /** Respaldo por si los directorios no responden. */
    private static final String[] INVIDIOUS_BACKUP = {"https://inv.nadeko.net", "https://yewtu.be"};
    private static final String[] PIPED_BACKUP = {"https://pipedapi.kavin.rocks"};

    private static final int MAX_TRIES = 8;
    private static final long LIST_TTL_MS = 6L * 60 * 60 * 1000;

    private static List<String> invidious;
    private static List<String> piped;
    private static long listsAt;
    /** El último servidor que funcionó: se prueba primero. */
    private static volatile String lastGood;

    private YtProxy() {
    }

    /** ¿La URL es de uno de estos servidores (no de googlevideo)? Se pide con GET normal. */
    static boolean isProxyUrl(String url) {
        try {
            String host = new URL(url).getHost();
            return host != null && !host.endsWith("googlevideo.com") && !host.endsWith("youtube.com");
        } catch (Exception e) {
            return false;
        }
    }

    /** Devuelve una URL de audio servida por Invidious o Piped. Bloquea. */
    static String resolveAudioUrl(String videoId) throws Exception {
        List<String> order = candidates();
        StringBuilder fallos = new StringBuilder();
        int tries = 0;
        long deadline = System.currentTimeMillis() + 45_000;   // no dejarte esperando para siempre
        for (String c : order) {
            if (tries++ >= MAX_TRIES || System.currentTimeMillis() > deadline) break;
            try {
                String url = c.startsWith("piped:") ? piped(c.substring(6), videoId)
                        : invidious(c.substring(4), videoId);
                if (url != null && reachable(url)) {
                    lastGood = c;
                    return url;
                }
                note(fallos, c, "sin audio");
            } catch (Exception e) {
                note(fallos, c, e.getClass().getSimpleName());
            }
        }
        lastGood = null;
        throw new IOException("Servidores alternos sin respuesta (" + fallos + ")");
    }

    private static void note(StringBuilder sb, String c, String why) {
        if (sb.length() > 0) sb.append(", ");
        String host = c.substring(c.indexOf(':') + 1).replace("https://", "");
        sb.append(host).append(": ").append(why);
    }

    /** Orden: el último que sirvió, luego Invidious y Piped intercalados (los más sanos primero). */
    private static synchronized List<String> candidates() {
        long now = System.currentTimeMillis();
        if (invidious == null || now - listsAt > LIST_TTL_MS) {
            invidious = loadInvidious();
            piped = loadPiped();
            listsAt = now;
        }
        List<String> out = new ArrayList<>();
        String lg = lastGood;
        if (lg != null) out.add(lg);
        int n = Math.max(invidious.size(), piped.size());
        for (int i = 0; i < n; i++) {
            if (i < invidious.size()) add(out, "inv:" + invidious.get(i));
            if (i < piped.size()) add(out, "piped:" + piped.get(i));
        }
        return out;
    }

    private static void add(List<String> out, String s) {
        if (!out.contains(s)) out.add(s);
    }

    private static List<String> loadInvidious() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(get(INVIDIOUS_DIR, 8000));
            for (int i = 0; i < arr.length() && out.size() < 6; i++) {
                JSONArray row = arr.optJSONArray(i);
                JSONObject info = row != null ? row.optJSONObject(1) : null;
                if (info == null) continue;
                if (!"https".equals(info.optString("type"))) continue;
                if (!info.optBoolean("api", false)) continue;
                String uri = info.optString("uri", "");
                if (uri.startsWith("https://")) out.add(trim(uri));
            }
        } catch (Exception ignored) {
        }
        for (String b : INVIDIOUS_BACKUP) if (!out.contains(b)) out.add(b);
        return out;
    }

    private static List<String> loadPiped() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(get(PIPED_DIR, 8000));
            List<JSONObject> rows = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && o.optString("api_url", "").startsWith("https://")) rows.add(o);
            }
            // los que más usuarios tienen suelen estar mejor cuidados
            Collections.sort(rows, (a, b) -> Integer.compare(b.optInt("users", 0), a.optInt("users", 0)));
            for (JSONObject o : rows) {
                if (out.size() >= 5) break;
                out.add(trim(o.optString("api_url")));
            }
        } catch (Exception ignored) {
        }
        for (String b : PIPED_BACKUP) if (!out.contains(b)) out.add(b);
        return out;
    }

    private static String trim(String u) {
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    /** Invidious: elige el audio y lo pide a través del propio servidor (local=true). */
    static String invidious(String base, String videoId) throws Exception {
        JSONObject v = new JSONObject(get(base + "/api/v1/videos/" + videoId
                + "?local=true&fields=adaptiveFormats", 9000));
        JSONObject best = pick(v.optJSONArray("adaptiveFormats"), "type");
        if (best == null) return null;
        String itag = best.optString("itag", "");
        if (itag.isEmpty()) return null;
        return base + "/latest_version?id=" + videoId + "&itag=" + itag + "&local=true";
    }

    /** Piped: su respuesta ya trae el audio pasado por su servidor proxy. */
    static String piped(String api, String videoId) throws Exception {
        JSONObject v = new JSONObject(get(api + "/streams/" + videoId, 9000));
        JSONObject best = pick(v.optJSONArray("audioStreams"), "mimeType");
        if (best == null) return null;
        String url = best.optString("url", "");
        return url.isEmpty() || !isProxyUrl(url) ? null : url;
    }

    /** El audio de más calidad (sin la versión «drc» comprimida); si empatan, AAC. */
    static JSONObject pick(JSONArray formats, String typeKey) {
        if (formats == null) return null;
        JSONObject best = null;
        long bestScore = Long.MIN_VALUE;
        for (int i = 0; i < formats.length(); i++) {
            JSONObject f = formats.optJSONObject(i);
            if (f == null) continue;
            String type = f.optString(typeKey, "");
            if (!type.startsWith("audio/")) continue;
            if (type.contains("drc") || f.optString("audioTrackId", "").contains("drc")) continue;
            // solo la pista original (no dobladas ni descriptivas)
            String track = f.isNull("audioTrackType") ? "" : f.optString("audioTrackType", "");
            if (!track.isEmpty() && !track.equalsIgnoreCase("original")) continue;
            long rate = parseLong(f.opt("bitrate"));
            long score = rate * 2L + (type.startsWith("audio/mp4") ? 1L : 0L);
            if (score > bestScore) {
                bestScore = score;
                best = f;
            }
        }
        return best;
    }

    private static long parseLong(Object o) {
        if (o instanceof Number) return ((Number) o).longValue();
        try {
            return o == null ? 0 : Long.parseLong(o.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Pide los dos primeros bytes: si responde, el audio de verdad está ahí. */
    private static boolean reachable(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(7000);
            c.setReadTimeout(7000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Range", "bytes=0-1");
            int code = c.getResponseCode();
            return code == 200 || code == 206;
        } catch (IOException e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String get(String url, int timeoutMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bos.write(buf, 0, n);
                    if (bos.size() > 4 * 1024 * 1024) throw new IOException("respuesta muy grande");
                }
                return new String(bos.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    static String userAgent() {
        return UA;
    }
}
