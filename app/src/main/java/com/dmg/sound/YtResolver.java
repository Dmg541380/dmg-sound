package com.dmg.sound;

import android.net.Uri;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.ResolvingDataSource;

import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Convierte, justo al reproducir, la dirección "music.youtube.com/watch?v=ID" en la URL real
 * del audio y le aplica lo que YouTube exige a los clientes (mismo esquema que NewPipe para
 * descargas progresivas: parámetro rn, cuerpo POST de 2 bytes y cabeceras del cliente).
 * El resto de URIs (archivos locales) pasa sin cambios.
 */
@UnstableApi
final class YtResolver implements ResolvingDataSource.Resolver {

    private static final long TTL_MS = 3L * 60 * 60 * 1000; // las URLs caducan en ~6 h
    private static final byte[] POST_BODY = new byte[]{0x78, 0};

    private static final class Entry {
        final String url;
        final long expiresAt;

        Entry(String url, long expiresAt) {
            this.url = url;
            this.expiresAt = expiresAt;
        }
    }

    private static final Map<String, Entry> CACHE = new ConcurrentHashMap<>();
    private final AtomicInteger requestNumber = new AtomicInteger();

    static void invalidate(String videoId) {
        CACHE.remove(videoId);
    }

    /** Cambió la red: la nueva conexión puede no estar bloqueada. */
    static void clearBlock() {
        YtErrors.clearBlock();
    }

    @Override
    public DataSpec resolveDataSpec(DataSpec spec) throws IOException {
        Uri uri = spec.uri;
        String host = uri.getHost();
        if (host == null || !host.endsWith("youtube.com") || !"/watch".equals(uri.getPath())) {
            return spec;
        }
        String id = uri.getQueryParameter("v");
        if (id == null || id.isEmpty()) throw new IOException("Enlace de YouTube inválido");

        String url = lookup(id);

        String full = url;
        if (!YtProxy.isProxyUrl(url) && url.contains("/videoplayback") && !url.contains("&rn=")) {
            full += "&rn=" + requestNumber.getAndIncrement();
        }

        Map<String, String> headers = new HashMap<>(spec.httpRequestHeaders);
        headers.putAll(headersFor(url));

        if (YtFallback.isTvUrl(url) || YtProxy.isProxyUrl(url)) {
            // TV y servidores alternos: GET normal con rangos, sin el cuerpo de 2 bytes ni «rn»
            return spec.buildUpon()
                    .setUri(Uri.parse(full))
                    .setHttpRequestHeaders(headers)
                    .build();
        }

        return spec.buildUpon()
                .setUri(Uri.parse(full))
                .setHttpMethod(DataSpec.HTTP_METHOD_POST)
                .setHttpBody(POST_BODY)
                .setHttpRequestHeaders(headers)
                .build();
    }

    /** Cabeceras que YouTube espera según el cliente que generó la URL. */
    static Map<String, String> headersFor(String url) {
        Map<String, String> headers = new HashMap<>();
        if (YtProxy.isProxyUrl(url)) {
            headers.put("User-Agent", YtProxy.userAgent());
            return headers;
        }
        if (YtFallback.isTvUrl(url)) {
            headers.put("User-Agent", YtFallback.TV_USER_AGENT);
            headers.put("Origin", "https://www.youtube.com");
            headers.put("Referer", "https://www.youtube.com/");
            return headers;
        }
        headers.put("User-Agent", YoutubeParsingHelper.isVisionOsStreamingUrl(url)
                ? YoutubeParsingHelper.getVisionOsUserAgent(null)
                : NpDownloader.USER_AGENT);
        if (YoutubeParsingHelper.isWebStreamingUrl(url)) {
            headers.put("Origin", "https://www.youtube.com");
            headers.put("Referer", "https://www.youtube.com");
            headers.put("Sec-Fetch-Dest", "empty");
            headers.put("Sec-Fetch-Mode", "cors");
            headers.put("Sec-Fetch-Site", "cross-site");
        }
        return headers;
    }

    private static String lookup(String id) throws IOException {
        Entry e = CACHE.get(id);
        long now = System.currentTimeMillis();
        if (e != null && e.expiresAt > now) return e.url;
        try {
            String url = YtMusic.resolveAudioUrl(id);
            // los servidores alternos dan enlaces que duran menos: se piden de nuevo antes
            long ttl = YtProxy.isProxyUrl(url) ? 20L * 60 * 1000 : TTL_MS;
            CACHE.put(id, new Entry(url, now + ttl));
            return url;
        } catch (IOException io) {
            throw io;
        } catch (Exception ex) {
            throw new IOException(ex.getMessage() != null ? ex.getMessage() : ex.toString(), ex);
        }
    }
}
