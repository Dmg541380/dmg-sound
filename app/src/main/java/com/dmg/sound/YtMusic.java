package com.dmg.sound;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Búsqueda en YouTube Music y obtención del audio, vía NewPipe Extractor. */
final class YtMusic {

    static final String WATCH_URL = "https://music.youtube.com/watch?v=";

    /** Tope de canciones por búsqueda: cinco páginas largas. */
    private static final int MAX_BUSQUEDA = 100;

    private static final Pattern VIDEO_ID = Pattern.compile("[?&]v=([A-Za-z0-9_-]{11})");
    private static final Pattern GOOGLE_THUMB = Pattern.compile("=w\\d+-h\\d+");

    private YtMusic() {
    }

    /** Busca canciones en YouTube Music. Bloquea: llamar desde un hilo secundario. */
    static List<Track> searchSongs(String query) throws Exception {
        StreamingService yt = ServiceList.YouTube;
        SearchQueryHandler handler = yt.getSearchQHFactory().fromQuery(
                query,
                Collections.singletonList(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                "");
        SearchInfo info = SearchInfo.getInfo(yt, handler);

        List<Track> out = new ArrayList<>();
        reunir(info.getRelatedItems(), out);

        // Pide más páginas: la primera trae unas veinte y el usuario quiere lista larga.
        Page sig = info.getNextPage();
        int vueltas = 0;
        while (sig != null && out.size() < MAX_BUSQUEDA && vueltas++ < 4) {
            try {
                ListExtractor.InfoItemsPage<InfoItem> pag = SearchInfo.getMoreItems(yt, handler, sig);
                reunir(pag.getItems(), out);
                sig = pag.getNextPage();
            } catch (Exception e) {
                break;                      // si una página falla, se queda con lo que ya trajo
            }
        }
        return out;
    }

    /** Pasa los resultados de NewPipe a nuestras pistas, sin repetir. */
    private static void reunir(List<InfoItem> items, List<Track> out) {
        if (items == null) return;
        for (InfoItem item : items) {
            if (out.size() >= MAX_BUSQUEDA) return;
            if (!(item instanceof StreamInfoItem)) continue;
            StreamInfoItem s = (StreamInfoItem) item;
            Matcher m = VIDEO_ID.matcher(s.getUrl());
            if (!m.find()) continue;
            String id = m.group(1);
            boolean repe = false;
            for (Track t : out) {
                if (t.id.equals("yt:" + id)) { repe = true; break; }
            }
            if (repe) continue;
            out.add(new Track("yt:" + id, s.getName(), s.getUploaderName(),
                    bestThumbnail(s.getThumbnails()), WATCH_URL + id, Math.max(0, s.getDuration())));
        }
    }

    /**
     * Devuelve la URL directa del mejor audio. Bloquea. Prueba en orden:
     * 1) NewPipe (cliente visionOS), 2) como la app de YouTube de un televisor, 3) servidores
     * alternos de Invidious/Piped, que piden el audio desde su propia conexión. Mientras YouTube
     * tenga bloqueada la tuya, se salta directo a la 3.
     */
    static String resolveAudioUrl(String videoId) throws Exception {
        // 0) Con tu sesión de YouTube (Ajustes › Cuenta de YouTube), YouTube no pide la verificación
        Exception cuenta = null;
        if (YtAccount.signedIn()) {
            try {
                String url = YtFallback.resolveAudioUrl(videoId, true);
                Diag.event("Audio con tu cuenta de YouTube");
                return url;
            } catch (Exception e) {
                cuenta = e;
                Diag.event("Con tu cuenta falló: " + e.getMessage());
            }
        }
        try {
            return resolveWithoutAccount(videoId);
        } catch (Exception e) {
            if (cuenta != null) e.addSuppressed(cuenta);
            throw e;
        }
    }

    private static String resolveWithoutAccount(String videoId) throws Exception {
        Exception yt = null;
        if (!YtErrors.blockedNow()) {
            try {
                return resolveWithNewPipe(videoId);
            } catch (Exception e) {
                yt = e;
            }
            if (!YtErrors.isBlocked(yt)) {
                // NewPipe falló por otra cosa: la vía TV puede servir
                try {
                    String url = YtFallback.resolveAudioUrl(videoId);
                    Diag.event("Audio por la vía TV");
                    return url;
                } catch (Exception tv) {
                    yt.addSuppressed(tv);
                }
            }
            if (YtErrors.isBlocked(yt)) {
                YtErrors.markBlocked();
                Diag.event("YouTube bloqueó tu conexión: se usan servidores alternos por 10 min");
            }
        }
        try {
            String url = YtProxy.resolveAudioUrl(videoId);
            Diag.event("Audio por servidor alterno: " + new java.net.URL(url).getHost());
            return url;
        } catch (Exception px) {
            Diag.event("Servidores alternos fallaron: " + px.getMessage());
            if (yt == null) {
                yt = new java.io.IOException("YouTube bloqueó tu conexión (Sign in to confirm "
                        + "that you're not a bot) y los servidores alternos no respondieron");
            }
            yt.addSuppressed(px);
            throw yt;
        }
    }

    private static String resolveWithNewPipe(String videoId) throws Exception {
        StreamInfo info = StreamInfo.getInfo("https://www.youtube.com/watch?v=" + videoId);
        AudioStream best = null;
        long bestScore = Long.MIN_VALUE;
        for (AudioStream a : info.getAudioStreams()) {
            if (a.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP || !a.isUrl()) continue;
            boolean m4a = a.getFormat() == org.schabi.newpipe.extractor.MediaFormat.M4A;
            // Gana el de mayor bitrate (Opus suele rendir más que AAC al mismo peso); si empatan, AAC
            long score = Math.max(0, a.getAverageBitrate()) * 2L + (m4a ? 1L : 0L);
            if (score > bestScore) {
                bestScore = score;
                best = a;
            }
        }
        if (best == null) throw new Exception("YouTube no entregó un audio reproducible para este tema.");
        return best.getContent();
    }

    private static String bestThumbnail(List<Image> images) {
        if (images == null || images.isEmpty()) return "";
        Image best = images.get(0);
        for (Image im : images) {
            if (im.getHeight() >= best.getHeight()) best = im;
        }
        String url = best.getUrl();
        // Las portadas de YouTube Music permiten pedir un tamaño mayor
        if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
            url = GOOGLE_THUMB.matcher(url).replaceFirst("=w544-h544");
        }
        return url;
    }
}
