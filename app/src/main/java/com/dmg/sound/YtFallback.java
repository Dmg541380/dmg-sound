package com.dmg.sound;

import org.json.JSONArray;
import org.json.JSONObject;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Segunda vía para sacar el audio cuando YouTube frena a NewPipe ("confirma que no eres un bot").
 * NewPipe solo pregunta como el cliente de visionOS; aquí se pregunta como la app de YouTube de un
 * televisor Samsung (TVHTML5), que es lo mismo que hace yt-dlp por defecto junto con visionOS.
 * Las firmas de las URLs se descifran con el reproductor JavaScript de YouTube que ya trae NewPipe.
 */
final class YtFallback {

    static final String TV_CLIENT_NAME = "TVHTML5";
    static final String TV_CLIENT_ID = "7";
    static final String TV_CLIENT_VERSION = "5.20260707";
    static final String TV_USER_AGENT = "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) "
            + "AppleWebKit/538.1 (KHTML, like Gecko) Version/2.4.0 TV Safari/538.1";

    private static final String API = "https://www.youtube.com/youtubei/v1/";

    private static volatile String visitorData;

    private YtFallback() {
    }

    /** ¿La URL salió de este cliente de TV? Así el reproductor le pone el user-agent correcto. */
    static boolean isTvUrl(String url) {
        return url.contains("c=TVHTML5&") || url.endsWith("c=TVHTML5");
    }

    /** Devuelve la URL directa del mejor audio. Bloquea: llamar desde un hilo secundario. */
    static String resolveAudioUrl(String videoId) throws Exception {
        return resolveAudioUrl(videoId, false);
    }

    /**
     * @param withAccount pedirlo con tu sesión de YouTube (si la iniciaste en Ajustes). Es lo que
     *                    usa yt-dlp cuando hay sesión: el cliente de TV con las cookies.
     */
    static String resolveAudioUrl(String videoId, boolean withAccount) throws Exception {
        String via = withAccount ? "Con tu cuenta" : "Vía TV";
        Integer sts = null;
        try {
            sts = YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId);
        } catch (Exception ignored) {
            // sin sts pueden salir URLs que no se dejan descifrar; se intenta igual
        }
        JSONObject player = player(videoId, sts, withAccount);
        JSONObject status = player.optJSONObject("playabilityStatus");
        String st = status != null ? status.optString("status", "") : "";
        if (!"OK".equalsIgnoreCase(st)) {
            String reason = status != null ? status.optString("reason", st) : "sin respuesta";
            visitorData = null;   // la próxima vez, identidad nueva
            throw new Exception(via + ": " + reason);
        }
        JSONObject data = player.optJSONObject("streamingData");
        JSONArray formats = data != null ? data.optJSONArray("adaptiveFormats") : null;
        JSONObject best = pickAudio(formats);
        if (best == null) throw new Exception(via + ": YouTube no entregó audio");
        String url = urlOf(videoId, best);
        return YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, url);
    }

    /** El audio de mayor bitrate; si empatan, AAC (m4a). */
    static JSONObject pickAudio(JSONArray formats) {
        if (formats == null) return null;
        JSONObject best = null;
        long bestScore = Long.MIN_VALUE;
        for (int i = 0; i < formats.length(); i++) {
            JSONObject f = formats.optJSONObject(i);
            if (f == null) continue;
            String mime = f.optString("mimeType", "");
            if (!mime.startsWith("audio/")) continue;
            if (!f.has("url") && !f.has("signatureCipher") && !f.has("cipher")) continue;
            // pistas dobladas o descriptivas no: solo la original
            JSONObject track = f.optJSONObject("audioTrack");
            if (track != null && !track.optBoolean("audioIsDefault", true)) continue;
            // «drc» es la versión con el volumen comprimido: suena peor
            if (f.optBoolean("isDrc", false) || mime.contains("drc")) continue;
            long rate = f.optLong("averageBitrate", f.optLong("bitrate", 0));
            long score = rate * 2L + (mime.startsWith("audio/mp4") ? 1L : 0L);
            if (score > bestScore) {
                bestScore = score;
                best = f;
            }
        }
        return best;
    }

    /** URL del formato, descifrando la firma si viene en «signatureCipher». */
    static String urlOf(String videoId, JSONObject format) throws Exception {
        String direct = format.optString("url", "");
        if (!direct.isEmpty()) return direct;
        String cipher = format.optString("signatureCipher", format.optString("cipher", ""));
        Map<String, String> q = parseQuery(cipher);
        String base = q.get("url");
        String s = q.get("s");
        if (base == null || s == null) throw new Exception("Vía TV: firma incompleta");
        String sp = q.containsKey("sp") ? q.get("sp") : "signature";
        String sig = YoutubeJavaScriptPlayerManager.deobfuscateSignature(videoId, s);
        return base + "&" + sp + "=" + sig;   // igual que NewPipe y yt-dlp: sin codificar
    }

    static Map<String, String> parseQuery(String query) throws Exception {
        Map<String, String> out = new HashMap<>();
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            out.put(part.substring(0, eq), URLDecoder.decode(part.substring(eq + 1), "UTF-8"));
        }
        return out;
    }

    private static JSONObject client() throws Exception {
        Locale loc = Locale.getDefault();
        JSONObject c = new JSONObject()
                .put("clientName", TV_CLIENT_NAME)
                .put("clientVersion", TV_CLIENT_VERSION)
                .put("deviceMake", "Samsung")
                .put("deviceModel", "UKS9800")
                .put("userAgent", TV_USER_AGENT)
                .put("osName", "Tizen")
                .put("osVersion", "2.4.0")
                .put("hl", loc.getLanguage().isEmpty() ? "es" : loc.getLanguage())
                .put("gl", loc.getCountry().isEmpty() ? "CO" : loc.getCountry());
        String vd = visitorData;
        if (vd != null) c.put("visitorData", vd);
        return new JSONObject().put("client", c);
    }

    private static Map<String, List<String>> headers() {
        return headers(false);
    }

    private static Map<String, List<String>> headers(boolean withAccount) {
        Map<String, List<String>> h = new HashMap<>();
        h.put("User-Agent", one(TV_USER_AGENT));
        h.put("X-YouTube-Client-Name", one(TV_CLIENT_ID));
        h.put("X-YouTube-Client-Version", one(TV_CLIENT_VERSION));
        h.put("Origin", one("https://www.youtube.com"));
        h.put("Referer", one("https://www.youtube.com/tv"));
        h.put("Content-Type", one("application/json"));
        String vd = visitorData;
        if (vd != null) h.put("X-Goog-Visitor-Id", one(vd));
        if (withAccount) {
            for (Map.Entry<String, String> e : YtAccount.authHeaders().entrySet()) {
                h.put(e.getKey(), one(e.getValue()));
            }
        }
        return h;
    }

    private static List<String> one(String v) {
        List<String> l = new ArrayList<>(1);
        l.add(v);
        return l;
    }

    /** Pide una identidad de visitante nueva para el cliente de TV (como hace la app real). */
    private static void ensureVisitor() {
        if (visitorData != null) return;
        try {
            byte[] body = new JSONObject().put("context", client()).toString()
                    .getBytes(StandardCharsets.UTF_8);
            Response r = downloader().post(API + "visitor_id?prettyPrint=false", headers(), body);
            if (r.responseCode() == 200) {
                String vd = new JSONObject(r.responseBody()).optJSONObject("responseContext")
                        .optString("visitorData", "");
                if (!vd.isEmpty()) visitorData = vd;
            }
        } catch (Exception ignored) {
            // sin visitorData también suele responder
        }
    }

    private static JSONObject player(String videoId, Integer sts, boolean withAccount)
            throws Exception {
        if (!withAccount) ensureVisitor();
        JSONObject playback = new JSONObject().put("html5Preference", "HTML5_PREF_WANTS");
        if (sts != null) playback.put("signatureTimestamp", sts.intValue());
        JSONObject req = new JSONObject()
                .put("context", client())
                .put("videoId", videoId)
                .put("playbackContext", new JSONObject().put("contentPlaybackContext", playback))
                .put("contentCheckOk", true)
                .put("racyCheckOk", true);
        Response r = downloader().post(API + "player?prettyPrint=false", headers(withAccount),
                req.toString().getBytes(StandardCharsets.UTF_8));
        if (r.responseCode() != 200) {
            throw new Exception((withAccount ? "Con tu cuenta" : "Vía TV") + ": HTTP " + r.responseCode());
        }
        return new JSONObject(r.responseBody());
    }

    private static Downloader downloader() {
        return NewPipe.getDownloader();
    }
}
