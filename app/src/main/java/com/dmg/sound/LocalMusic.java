package com.dmg.sound;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;

/** Lee la música guardada en el teléfono. */
final class LocalMusic {

    private LocalMusic() {
    }

    static List<Track> scan(Context ctx) {
        List<Track> out = new ArrayList<>();
        String[] projection = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DURATION
        };
        String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0 AND "
                + MediaStore.Audio.Media.DURATION + " > 30000";
        try (Cursor c = ctx.getContentResolver().query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null,
                MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC")) {
            if (c == null) return out;
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String title = c.getString(1);
                String artist = c.getString(2);
                long durMs = c.getLong(3);
                if (artist == null || artist.equals("<unknown>")) artist = "Artista desconocido";
                Uri uri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
                out.add(new Track("local:" + id, title, artist, "", uri.toString(), durMs / 1000));
            }
        } catch (Exception ignored) {
            // Sin permiso o error de lectura: lista vacía
        }
        return out;
    }
}
