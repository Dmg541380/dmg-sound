package com.dmg.sound;

import android.net.Uri;
import android.os.Bundle;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;

import org.json.JSONException;
import org.json.JSONObject;

/** Una canción: de YouTube Music ("yt:ID") o del dispositivo ("local:ID"). */
final class Track {

    final String id;
    final String title;
    final String artist;
    final String thumb;
    final String uri;
    final long durationSec;

    Track(String id, String title, String artist, String thumb, String uri, long durationSec) {
        this.id = id;
        this.title = title == null ? "" : title;
        this.artist = artist == null ? "" : artist;
        this.thumb = thumb == null ? "" : thumb;
        this.uri = uri == null ? "" : uri;
        this.durationSec = durationSec;
    }

    boolean isLocal() {
        return id.startsWith("local:");
    }

    boolean isYoutube() {
        return id.startsWith("yt:");
    }

    /** Dirección canónica para guardar (las canciones de YouTube no guardan URLs temporales). */
    String storedUri() {
        return isYoutube() ? YtMusic.WATCH_URL + id.substring(3) : uri;
    }

    /** Lo que se reproduce: el archivo descargado si existe, o si no la fuente normal. */
    private String playUri() {
        if (isYoutube() && Downloads.has(id)) {
            return Uri.fromFile(Downloads.file(id)).toString();
        }
        return storedUri();
    }

    MediaItem toMediaItem() {
        Bundle extras = new Bundle();
        extras.putLong("dur", durationSec);
        extras.putString("thumb", thumb);
        MediaMetadata md = new MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(thumb.isEmpty() ? null : Uri.parse(thumb))
                .setExtras(extras)
                .build();
        Uri u = Uri.parse(playUri());
        return new MediaItem.Builder()
                .setMediaId(id)
                .setUri(u)
                .setRequestMetadata(new MediaItem.RequestMetadata.Builder().setMediaUri(u).build())
                .setMediaMetadata(md)
                .build();
    }

    static Track fromMediaItem(MediaItem m) {
        long dur = 0;
        String thumb = "";
        Bundle ex = m.mediaMetadata.extras;
        if (ex != null) {
            dur = ex.getLong("dur", 0);
            String t = ex.getString("thumb");
            if (t != null) thumb = t;
        }
        String uri = m.localConfiguration != null ? m.localConfiguration.uri.toString() : "";
        // Si suena la pista separada por la IA, se guarda la dirección original de la canción
        Bundle rm = m.requestMetadata.extras;
        if (rm != null && rm.getString("orig") != null) uri = rm.getString("orig");
        return new Track(m.mediaId,
                m.mediaMetadata.title == null ? "" : m.mediaMetadata.title.toString(),
                m.mediaMetadata.artist == null ? "" : m.mediaMetadata.artist.toString(),
                thumb, uri, dur);
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("title", title);
        o.put("artist", artist);
        o.put("thumb", thumb);
        o.put("uri", storedUri());
        o.put("dur", durationSec);
        return o;
    }

    static Track fromJson(JSONObject o) {
        return new Track(o.optString("id"), o.optString("title"), o.optString("artist"),
                o.optString("thumb"), o.optString("uri"), o.optLong("dur"));
    }
}
