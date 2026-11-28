package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Favoritos y reproducidos recientemente (se guardan en el teléfono). */
final class LibraryStore {

    private static final int MAX_RECENTS = 40;

    private static SharedPreferences prefs;
    private static final List<Track> favs = new ArrayList<>();
    private static final List<Track> recents = new ArrayList<>();
    private static final Map<String, List<Track>> playlists = new LinkedHashMap<>();

    private LibraryStore() {
    }

    static synchronized void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("dmg_library", Context.MODE_PRIVATE);
        load("favs", favs);
        load("recents", recents);
        loadPlaylists();
    }

    // ------------------------------------------------------------ playlists

    static synchronized List<String> playlistNames() {
        return new ArrayList<>(playlists.keySet());
    }

    static synchronized List<Track> playlist(String name) {
        List<Track> l = playlists.get(name);
        return l == null ? new ArrayList<Track>() : new ArrayList<>(l);
    }

    /** Crea la playlist si no existe y devuelve el nombre final (sin espacios sobrantes). */
    static synchronized String createPlaylist(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) return "";
        if (!playlists.containsKey(name)) {
            playlists.put(name, new ArrayList<Track>());
            savePlaylists();
        }
        return name;
    }

    /** Agrega la canción; devuelve false si ya estaba. */
    static synchronized boolean addToPlaylist(String name, Track t) {
        List<Track> l = playlists.get(name);
        if (l == null) return false;
        for (Track x : l) if (x.id.equals(t.id)) return false;
        l.add(t);
        savePlaylists();
        return true;
    }

    static synchronized void removeFromPlaylist(String name, String trackId) {
        List<Track> l = playlists.get(name);
        if (l == null) return;
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id.equals(trackId)) {
                l.remove(i);
                break;
            }
        }
        savePlaylists();
    }

    static synchronized void deletePlaylist(String name) {
        playlists.remove(name);
        savePlaylists();
    }

    private static void loadPlaylists() {
        playlists.clear();
        if (prefs == null) return;
        try {
            JSONArray arr = new JSONArray(prefs.getString("playlists", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                List<Track> l = new ArrayList<>();
                JSONArray ts = o.getJSONArray("tracks");
                for (int k = 0; k < ts.length(); k++) {
                    Track t = Track.fromJson(ts.getJSONObject(k));
                    if (!t.id.isEmpty()) l.add(t);
                }
                playlists.put(o.getString("name"), l);
            }
        } catch (Exception ignored) {
            playlists.clear();
        }
    }

    private static void savePlaylists() {
        if (prefs == null) return;
        try {
            JSONArray arr = new JSONArray();
            for (Map.Entry<String, List<Track>> e : playlists.entrySet()) {
                JSONObject o = new JSONObject();
                o.put("name", e.getKey());
                JSONArray ts = new JSONArray();
                for (Track t : e.getValue()) ts.put(t.toJson());
                o.put("tracks", ts);
                arr.put(o);
            }
            prefs.edit().putString("playlists", arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static synchronized boolean isFav(String id) {
        for (Track t : favs) if (t.id.equals(id)) return true;
        return false;
    }

    /** Alterna favorito y devuelve el estado nuevo. */
    static synchronized boolean toggle(Track track) {
        for (int i = 0; i < favs.size(); i++) {
            if (favs.get(i).id.equals(track.id)) {
                favs.remove(i);
                save("favs", favs);
                return false;
            }
        }
        favs.add(0, track);
        save("favs", favs);
        return true;
    }

    static synchronized List<Track> favorites() {
        return new ArrayList<>(favs);
    }

    static synchronized List<Track> recents() {
        return new ArrayList<>(recents);
    }

    static synchronized void addRecent(Track track) {
        for (int i = 0; i < recents.size(); i++) {
            if (recents.get(i).id.equals(track.id)) {
                recents.remove(i);
                break;
            }
        }
        recents.add(0, track);
        while (recents.size() > MAX_RECENTS) recents.remove(recents.size() - 1);
        save("recents", recents);
    }

    private static void load(String key, List<Track> into) {
        into.clear();
        if (prefs == null) return;
        try {
            JSONArray arr = new JSONArray(prefs.getString(key, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Track t = Track.fromJson(o);
                if (!t.id.isEmpty()) into.add(t);
            }
        } catch (Exception ignored) {
            into.clear();
        }
    }

    private static void save(String key, List<Track> list) {
        if (prefs == null) return;
        try {
            JSONArray arr = new JSONArray();
            for (Track t : list) arr.put(t.toJson());
            prefs.edit().putString(key, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }
}
