package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Guarda la cola y el punto exacto de la canción para seguir donde la dejaste. */
final class Resume {

    private static final int MAX = 100;
    private static SharedPreferences prefs;

    private Resume() {
    }

    static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("dmg_resume", Context.MODE_PRIVATE);
    }

    static void save(Player p) {
        if (prefs == null || p == null || p.getMediaItemCount() == 0) return;
        try {
            int count = p.getMediaItemCount();
            int cur = p.getCurrentMediaItemIndex();
            int from = Math.max(0, Math.min(cur - 20, count - MAX));
            int to = Math.min(count, from + MAX);
            JSONArray arr = new JSONArray();
            for (int i = from; i < to; i++) arr.put(Track.fromMediaItem(p.getMediaItemAt(i)).toJson());
            prefs.edit()
                    .putString("queue", arr.toString())
                    .putInt("index", cur - from)
                    .putLong("pos", Math.max(0L, p.getCurrentPosition()))
                    .apply();
        } catch (Exception ignored) {
            // guardar es un extra: nunca debe afectar la música
        }
    }

    /** Si el reproductor está vacío, recupera la última cola (en pausa). */
    static void restore(Player p) {
        if (prefs == null || p == null || p.getMediaItemCount() > 0) return;
        try {
            String q = prefs.getString("queue", null);
            if (q == null) return;
            JSONArray arr = new JSONArray(q);
            List<MediaItem> items = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                items.add(Track.fromJson(o).toMediaItem());
            }
            if (items.isEmpty()) return;
            int idx = Math.max(0, Math.min(items.size() - 1, prefs.getInt("index", 0)));
            p.setMediaItems(items, idx, prefs.getLong("pos", 0L));
            p.prepare();
            p.setPlayWhenReady(false);
        } catch (Exception ignored) {
            // datos viejos o dañados: se ignoran
        }
    }
}
