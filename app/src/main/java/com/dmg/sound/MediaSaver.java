package com.dmg.sound;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Guarda el resultado en Música/DMG Sound o Películas/DMG Sound. */
final class MediaSaver {

    private static final String FOLDER = "DMG Sound";

    private MediaSaver() {
    }

    static String mimeFor(boolean video) {
        return video ? "video/mp4" : "audio/mp4";
    }

    static String folderLabel(boolean video) {
        return (video ? "Películas/" : "Música/") + FOLDER;
    }

    /** Copia {@code src} a la biblioteca de medios y devuelve su Uri de contenido. */
    static Uri save(Context ctx, File src, String baseName, boolean video) throws IOException {
        String displayName = baseName + "_DMG" + (video ? ".mp4" : ".m4a");
        if (Build.VERSION.SDK_INT >= 29) {
            return saveScoped(ctx, src, displayName, video);
        }
        return saveLegacy(ctx, src, displayName, video);
    }

    private static Uri saveScoped(Context ctx, File src, String displayName, boolean video) throws IOException {
        ContentResolver resolver = ctx.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mimeFor(video));
        v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_MUSIC) + "/" + FOLDER);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);

        Uri collection = video
                ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri uri = resolver.insert(collection, v);
        if (uri == null) throw new IOException("No se pudo crear el archivo de salida.");

        try (InputStream in = new FileInputStream(src);
             OutputStream out = resolver.openOutputStream(uri)) {
            if (out == null) throw new IOException("No se pudo escribir el archivo de salida.");
            copy(in, out);
        } catch (IOException e) {
            resolver.delete(uri, null, null);
            throw e;
        }

        ContentValues done = new ContentValues();
        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
        resolver.update(uri, done, null, null);
        return uri;
    }

    @SuppressWarnings("deprecation")
    private static Uri saveLegacy(Context ctx, File src, String displayName, boolean video) throws IOException {
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_MUSIC), FOLDER);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta " + dir.getAbsolutePath());
        }
        File dst = new File(dir, displayName);
        if (dst.exists()) {
            String stem = displayName.substring(0, displayName.lastIndexOf('.'));
            String ext = displayName.substring(displayName.lastIndexOf('.'));
            dst = new File(dir, stem + "_" + System.currentTimeMillis() + ext);
        }
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            copy(in, out);
        }

        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DATA, dst.getAbsolutePath());
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, dst.getName());
        v.put(MediaStore.MediaColumns.MIME_TYPE, mimeFor(video));
        Uri collection = video
                ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        Uri uri = ctx.getContentResolver().insert(collection, v);
        if (uri == null) throw new IOException("El archivo se guardó pero no se pudo registrar.");
        return uri;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        out.flush();
    }
}
