package com.dmg.sound;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Descarga un modelo con comprobación de tamaño y SHA-256, reanudación (Range) y reintentos.
 * No depende de Android, así que se puede probar en el PC con un servidor local.
 *
 * Garantías: el archivo final solo existe si su tamaño y su SHA-256 coinciden con lo esperado.
 * Una descarga cortada deja un archivo .part que la siguiente llamada continúa. Si el servidor
 * ignora Range se empieza de cero. Si el SHA-256 no coincide, se borra el .part.
 */
final class ModelDownloader {

    interface Progress {
        void onProgress(long done, long total);

        boolean cancelled();
    }

    static final int MAX_TRIES = 3;
    static final int CONNECT_MS = 20000;
    static final int READ_MS = 30000;
    private static final long SPACE_MARGIN = 20L * 1024 * 1024;

    private ModelDownloader() {
    }

    /** Devuelve el archivo verificado; descarga o reanuda si hace falta. */
    static synchronized File ensure(File dir, String name, String url, long bytes, String sha256,
                                    Progress pg) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("No se pudo crear la carpeta del modelo");
        File dst = new File(dir, name);
        File ok = new File(dir, name + ".ok");
        if (dst.exists()) {
            if (dst.length() == bytes && isMarked(ok, dst, sha256)) return dst;
            if (dst.length() == bytes && sha256.equalsIgnoreCase(sha256(dst, pg))) {
                mark(ok, dst, sha256);
                return dst;
            }
            // versión anterior sin verificar, o archivo dañado: se descarta
            dst.delete();
            ok.delete();
        }
        File part = new File(dir, name + ".part");
        IOException last = null;
        for (int attempt = 1; attempt <= MAX_TRIES; attempt++) {
            if (pg.cancelled()) throw new IOException("cancelado");
            try {
                download(url, part, bytes, dir, pg);
                if (part.length() != bytes) throw new IOException("Descarga incompleta");
                String got = sha256(part, pg);
                if (!sha256.equalsIgnoreCase(got)) {
                    part.delete();
                    throw new VerifyException("El modelo descargado no coincide con la versión esperada (SHA-256)");
                }
                dst.delete();
                if (!part.renameTo(dst)) throw new IOException("No se pudo guardar el modelo");
                mark(ok, dst, sha256);
                return dst;
            } catch (VerifyException e) {
                // contenido corrupto: se borra lo descargado y se reintenta desde cero una vez
                part.delete();
                last = e;
                if (attempt >= 2) throw e;
            } catch (IOException e) {
                if (pg.cancelled() || "cancelado".equals(e.getMessage())) throw e;
                if (e instanceof FatalException) throw e;
                last = e;
                try {
                    Thread.sleep(1500L * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
        throw last != null ? last : new IOException("Descarga fallida");
    }

    private static void download(String url, File part, long bytes, File dir, Progress pg) throws IOException {
        long have = part.exists() ? part.length() : 0;
        if (have > bytes) {
            part.delete();
            have = 0;
        }
        if (have < bytes) {
            long need = bytes - have + SPACE_MARGIN;
            if (dir.getUsableSpace() < need) {
                throw new FatalException("Espacio insuficiente: hacen falta " + (need >> 20) + " MB libres");
            }
        }
        if (have == bytes) return;
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(CONNECT_MS);
            c.setReadTimeout(READ_MS);
            c.setInstanceFollowRedirects(true);
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            int code = c.getResponseCode();
            if (code == 416) {
                // el servidor no acepta ese rango: se vuelve a empezar de cero
                part.delete();
                throw new IOException("Rango no válido, se reintenta desde cero");
            }
            if (code != 200 && code != 206) {
                if (code == 404 || code == 403 || code == 410) {
                    throw new FatalException("El servidor no tiene el modelo (HTTP " + code + ")");
                }
                throw new IOException("HTTP " + code);
            }
            boolean resume = have > 0 && code == 206 && startsAt(c.getHeaderField("Content-Range"), have);
            if (have > 0 && !resume) have = 0;   // el servidor ignoró Range: se empieza de cero
            try (InputStream in = c.getInputStream();
                 RandomAccessFile out = new RandomAccessFile(part, "rw")) {
                out.setLength(have);
                out.seek(have);
                byte[] buf = new byte[64 * 1024];
                long got = have;
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (pg.cancelled()) throw new IOException("cancelado");
                    if (got + n > bytes) throw new VerifyException("El servidor envió más bytes de los esperados");
                    out.write(buf, 0, n);
                    got += n;
                    pg.onProgress(got, bytes);
                }
            }
        } finally {
            c.disconnect();
        }
    }

    private static boolean startsAt(String contentRange, long from) {
        if (contentRange == null) return false;
        String s = contentRange.trim().toLowerCase();
        if (!s.startsWith("bytes ")) return false;
        int dash = s.indexOf('-');
        if (dash < 0) return false;
        try {
            return Long.parseLong(s.substring(6, dash).trim()) == from;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    static String sha256(File f, Progress pg) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
                if (pg != null && pg.cancelled()) throw new IOException("cancelado");
            }
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder(64);
            for (byte b : d) sb.append(String.format("%02x", b & 0xFF));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    // marca de "ya verificado" para no recalcular el hash en cada canción
    private static String stamp(File f, String sha) {
        return sha + "|" + f.length() + "|" + f.lastModified();
    }

    private static boolean isMarked(File ok, File f, String sha) {
        try (RandomAccessFile r = new RandomAccessFile(ok, "r")) {
            byte[] b = new byte[(int) Math.min(r.length(), 512)];
            r.readFully(b);
            return stamp(f, sha).equals(new String(b, "UTF-8"));
        } catch (Exception e) {
            return false;
        }
    }

    private static void mark(File ok, File f, String sha) {
        try (FileOutputStream o = new FileOutputStream(ok)) {
            o.write(stamp(f, sha).getBytes("UTF-8"));
        } catch (Exception ignored) {
            // sin marca se vuelve a calcular el hash: solo cuesta tiempo
        }
    }

    /** Error que no se arregla reintentando (404, sin espacio). */
    static class FatalException extends IOException {
        FatalException(String m) {
            super(m);
        }
    }

    /** El contenido llegó pero no coincide con lo esperado. */
    static final class VerifyException extends IOException {
        VerifyException(String m) {
            super(m);
        }
    }
}
