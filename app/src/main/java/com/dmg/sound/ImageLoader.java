package com.dmg.sound;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Descarga y cachea portadas. */
final class ImageLoader {

    interface Callback {
        void onBitmap(Bitmap b);
    }

    private static final LruCache<String, Bitmap> CACHE =
            new LruCache<String, Bitmap>(24 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ImageLoader() {
    }

    static void load(String url, ImageView view) {
        load(url, view, null);
    }

    /** Carga {@code url} en la vista; {@code cb} se llama en el hilo principal si sigue vigente. */
    static void load(final String url, final ImageView view, final Callback cb) {
        view.setTag(url);
        if (url == null || url.isEmpty()) {
            view.setImageDrawable(null);
            return;
        }
        Bitmap cached = CACHE.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            if (cb != null) cb.onBitmap(cached);
            return;
        }
        view.setImageDrawable(null);
        POOL.execute(() -> {
            final Bitmap b = fetch(url);
            if (b == null) return;
            CACHE.put(url, b);
            MAIN.post(() -> {
                if (url.equals(view.getTag())) {
                    view.setImageBitmap(b);
                    if (cb != null) cb.onBitmap(b);
                }
            });
        });
    }

    /** Portada ya descargada, o null. */
    static Bitmap cached(String url) {
        return url == null || url.isEmpty() ? null : CACHE.get(url);
    }

    /** Descarga la portada en segundo plano (sin vista) y avisa en el hilo principal. */
    static void prefetch(final String url, final Runnable done) {
        if (url == null || url.isEmpty() || CACHE.get(url) != null) return;
        POOL.execute(() -> {
            Bitmap b = fetch(url);
            if (b == null) return;
            CACHE.put(url, b);
            MAIN.post(done);
        });
    }

    private static Bitmap fetch(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10_000);
            c.setReadTimeout(15_000);
            c.setRequestProperty("User-Agent", NpDownloader.USER_AGENT);
            if (c.getResponseCode() != 200) return null;
            try (InputStream in = c.getInputStream()) {
                return BitmapFactory.decodeStream(in);
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Color vivo dominante de una portada, para teñir el fondo. */
    static int accent(Bitmap src) {
        Bitmap small = Bitmap.createScaledBitmap(src, 24, 24, true);
        float r = 0, g = 0, b = 0, wsum = 0;
        float[] hsv = new float[3];
        for (int y = 0; y < 24; y++) {
            for (int x = 0; x < 24; x++) {
                int p = small.getPixel(x, y);
                Color.colorToHSV(p, hsv);
                float w = hsv[1] * hsv[2] + 0.02f;
                r += Color.red(p) * w;
                g += Color.green(p) * w;
                b += Color.blue(p) * w;
                wsum += w;
            }
        }
        if (small != src) small.recycle();
        int avg = Color.rgb((int) (r / wsum), (int) (g / wsum), (int) (b / wsum));
        Color.colorToHSV(avg, hsv);
        hsv[1] = Math.max(hsv[1], 0.55f);
        hsv[2] = Math.max(hsv[2], 0.75f);
        return Color.HSVToColor(hsv);
    }
}
