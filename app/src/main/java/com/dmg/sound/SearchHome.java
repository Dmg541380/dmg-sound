package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Inicio de la pantalla Buscar (9.20), con el diseño que pidió Diego: saludo, «Escuchado hace
 * poco» en tarjetas de dos columnas, «Tendencias» en carátulas cuadradas grandes con botón de
 * reproducir y «Canciones de la semana» en lista, con la barra de tiempo en la que está sonando.
 * Todo en cuadros de esquinas suaves.
 */
final class SearchHome {

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static List<Track> trendCache;
    private static long trendAt;
    private static final long TREND_TTL_MS = 3L * 60 * 60 * 1000;

    private SearchHome() {
    }

    /** «Buenos días / Buenas tardes / Buenas noches», según la hora del teléfono. */
    static String greeting() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (h >= 5 && h < 12) return "¡Buenos días!";
        if (h >= 12 && h < 19) return "¡Buenas tardes!";
        return "¡Buenas noches!";
    }

    /** Título de sección con «Ver todo ›» a la derecha (si hay acción). */
    static View heading(MainActivity host, String title, String more, Runnable onMore) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(2), Ui.dp(18), Ui.dp(2), Ui.dp(10));
        row.addView(Ui.text(host, title, 18, Ui.WHITE, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (more != null && onMore != null) {
            TextView m = Ui.text(host, more + "  ›", 13, Theme.accent(), true);
            m.setPadding(Ui.dp(8), Ui.dp(4), Ui.dp(2), Ui.dp(4));
            m.setOnClickListener(v -> onMore.run());
            row.addView(m);
        }
        return row;
    }

    // ------------------------------------------------------------ escuchado hace poco

    /** Hasta 4 canciones recientes en dos columnas: carátula pequeña, artista y título. */
    static View recentGrid(final MainActivity host, final List<Track> recents) {
        LinearLayout grid = new LinearLayout(host);
        grid.setOrientation(LinearLayout.VERTICAL);
        int n = Math.min(4, recents.size());
        for (int i = 0; i < n; i += 2) {
            LinearLayout line = new LinearLayout(host);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < i + 2; j++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(j == i ? 0 : Ui.dp(5), Ui.dp(5), j == i ? Ui.dp(5) : 0, Ui.dp(5));
                if (j < n) {
                    final int index = j;
                    line.addView(smallCard(host, recents.get(j), v -> host.playQueue(recents, index)), lp);
                } else {
                    line.addView(new View(host), lp);
                }
            }
            grid.addView(line);
        }
        return grid;
    }

    private static View smallCard(MainActivity host, Track t, View.OnClickListener click) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.glass(14, 0x14FFFFFF, Ui.stroke()));
        card.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
        ImageView art = new ImageView(host);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Orb.applySquare(art);
        ImageLoader.load(t.thumb, art);
        card.addView(art, new LinearLayout.LayoutParams(Ui.dp(42), Ui.dp(42)));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.oneLine(host, t.artist, 11, Ui.MUTED, false));
        col.addView(Ui.oneLine(host, t.title, 14, Ui.WHITE, true));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cl.setMargins(Ui.dp(10), 0, 0, 0);
        card.addView(col, cl);
        card.setOnClickListener(click);
        return card;
    }

    // ------------------------------------------------------------ tendencias y semana

    /**
     * Rellena {@code box} con «Tendencias» y «Canciones de la semana». Las canciones salen de la
     * lista «Lo nuevo» (se buscan una vez cada 3 h). {@code stillHere} dice si la pantalla sigue
     * mostrando el inicio cuando llega la respuesta.
     */
    static void loadTrends(final MainActivity host, final LinearLayout box,
                           final java.util.function.BooleanSupplier stillHere,
                           final java.util.function.BiConsumer<String, String> openList) {
        List<Track> cached = trendCache;
        if (cached != null && System.currentTimeMillis() - trendAt < TREND_TTL_MS) {
            fillTrends(host, box, cached, openList);
            return;
        }
        box.removeAllViews();
        TextView wait = Ui.text(host, "Buscando lo que suena ahora…", 13, Ui.MUTED, false);
        wait.setPadding(Ui.dp(2), Ui.dp(18), 0, Ui.dp(6));
        box.addView(wait);
        final String query = Mixes.forYou(host).get(0).query;
        EXEC.execute(() -> {
            List<Track> found;
            try {
                found = YtMusic.searchSongs(query);
            } catch (Exception e) {
                found = new ArrayList<>();
            }
            final List<Track> res = found;
            host.runOnUiThread(() -> {
                if (!stillHere.getAsBoolean()) return;
                if (!res.isEmpty()) {
                    trendCache = res;
                    trendAt = System.currentTimeMillis();
                }
                fillTrends(host, box, res, openList);
            });
        });
    }

    private static void fillTrends(final MainActivity host, LinearLayout box, final List<Track> all,
                                   final java.util.function.BiConsumer<String, String> openList) {
        box.removeAllViews();
        if (all.isEmpty()) return;
        final String nuevo = Mixes.forYou(host).get(0).query;
        final List<Track> trend = new ArrayList<>(all.subList(0, Math.min(10, all.size())));
        box.addView(heading(host, "Tendencias", "Ver todo", () -> openList.accept(nuevo, "Lo nuevo")));
        box.addView(trendRow(host, trend));

        List<Track> week = new ArrayList<>(all.subList(Math.min(10, all.size()),
                Math.min(18, all.size())));
        if (week.isEmpty()) week = new ArrayList<>(trend.subList(0, Math.min(6, trend.size())));
        // lo que está sonando va arriba, con su barra de tiempo
        Track playing = playingTrack(host);
        if (playing != null) {
            for (int i = week.size() - 1; i >= 0; i--) {
                if (week.get(i).id.equals(playing.id)) week.remove(i);
            }
            week.add(0, playing);
        }
        box.addView(heading(host, "Canciones de la semana", null, null));
        LinearLayout list = new LinearLayout(host);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < week.size(); i++) {
            list.addView(weekRow(host, week, i), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 4));
        }
        box.addView(list);
    }

    private static Track playingTrack(MainActivity host) {
        try {
            Player p = host.client.player();
            MediaItem m = p == null ? null : p.getCurrentMediaItem();
            return m == null ? null : Track.fromMediaItem(m);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Carátulas cuadradas grandes con botón de reproducir encima. */
    private static View trendRow(final MainActivity host, final List<Track> list) {
        HorizontalScrollView row = new HorizontalScrollView(host);
        row.setHorizontalScrollBarEnabled(false);
        row.setClipToPadding(false);
        LinearLayout line = new LinearLayout(host);
        line.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < list.size(); i++) {
            final int index = i;
            Track t = list.get(i);
            LinearLayout box = new LinearLayout(host);
            box.setOrientation(LinearLayout.VERTICAL);

            FrameLayout frame = new FrameLayout(host);
            ImageView art = new ImageView(host);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Orb.applySquare(art);
            ImageLoader.load(t.thumb, art);
            frame.addView(art, new FrameLayout.LayoutParams(Ui.dp(132), Ui.dp(132)));
            PlayDot dot = new PlayDot(host);
            FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(Ui.dp(38), Ui.dp(38),
                    Gravity.CENTER);
            frame.addView(dot, dl);
            box.addView(frame);

            box.addView(Ui.oneLine(host, t.title, 14, Ui.WHITE, true),
                    Ui.lp(Ui.dp(132), ViewGroup.LayoutParams.WRAP_CONTENT, 2, 8, 0, 0));
            box.addView(Ui.oneLine(host, t.artist, 12, Ui.MUTED, false),
                    Ui.lp(Ui.dp(132), ViewGroup.LayoutParams.WRAP_CONTENT, 2, 1, 0, 0));
            box.setOnClickListener(v -> host.playQueue(list, index));
            line.addView(box, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 12, 0));
        }
        row.addView(line);
        return row;
    }

    /** Fila de la semana; la que suena lleva pausa y barra de tiempo con «01:20 — 03:40». */
    private static View weekRow(final MainActivity host, final List<Track> list, final int index) {
        final Track t = list.get(index);
        final Track playing = playingTrack(host);
        final boolean now = playing != null && playing.id.equals(t.id);

        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.glass(16, now ? 0x24FFFFFF : 0x14FFFFFF, Ui.stroke()));
        card.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(10), Ui.dp(10));

        LinearLayout top = new LinearLayout(host);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView art = new ImageView(host);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Orb.applySquare(art);
        ImageLoader.load(t.thumb, art);
        top.addView(art, new LinearLayout.LayoutParams(Ui.dp(48), Ui.dp(48)));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.oneLine(host, t.artist, 11.5f, Ui.MUTED, false));
        col.addView(Ui.oneLine(host, t.title, 15, now ? Theme.accent() : Ui.WHITE, true));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cl.setMargins(Ui.dp(12), 0, Ui.dp(8), 0);
        top.addView(col, cl);

        if (now) {
            final IconView pp = new IconView(host, Icons.PAUSE, Ui.WHITE);
            pp.setScale(0.42f);
            pp.setBackground(Ui.glass(12, 0x26FFFFFF, 0));
            pp.setOnClickListener(v -> {
                Player p = host.client.player();
                if (p == null) return;
                if (p.isPlaying()) p.pause();
                else {
                    if (p.getPlaybackState() == Player.STATE_IDLE) p.prepare();
                    p.play();
                }
            });
            top.addView(pp, new LinearLayout.LayoutParams(Ui.dp(38), Ui.dp(38)));
            card.addView(top);
            TimeBar bar = new TimeBar(host, pp);
            card.addView(bar, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(26), 0, 8, 0, 0));
        } else {
            long d = t.durationSec;
            if (d > 0) {
                TextView chip = Ui.text(host, SeekMath.fmt(d * 1000L), 12, Theme.accent(), true);
                chip.setBackground(Ui.glass(10, 0x1AFFFFFF, Ui.withAlpha(Theme.accent(), 0x66)));
                chip.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(10), Ui.dp(4));
                top.addView(chip);
            }
            card.addView(top);
        }
        card.setOnClickListener(v -> {
            if (now) host.showTab(MainActivity.TAB_NOW);
            else host.playQueue(list, index);
        });
        return card;
    }

    /** Botón redondo de reproducir sobre la carátula de Tendencias. */
    private static final class PlayDot extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        PlayDot(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x8C000000);
            c.drawCircle(w / 2f, h / 2f, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(1.2f));
            p.setColor(0x99FFFFFF);
            c.drawCircle(w / 2f, h / 2f, r - Ui.dp(0.6f), p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            Icons.draw(c, Icons.PLAY, w / 2f + Ui.dp(1), h / 2f, r * 0.9f, p);
        }
    }

    /** Barra de tiempo de la que suena: tiempo actual, la línea y la duración. Se toca para buscar. */
    private static final class TimeBar extends View {
        private final MainActivity host;
        private final IconView playPause;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Runnable tick = this::tickNow;
        private boolean ticking;

        TimeBar(MainActivity host, IconView playPause) {
            super(host);
            this.host = host;
            this.playPause = playPause;
            text.setTextSize(Ui.dp(11.5f));
            text.setColor(Ui.MUTED);
            text.setFontFeatureSettings("tnum");
        }

        private void tickNow() {
            ticking = false;
            invalidate();
            Player p = host.client.player();
            if (p != null) playPause.setType(p.isPlaying() ? Icons.PAUSE : Icons.PLAY);
            if (isAttachedToWindow() && isShown() && p != null && p.isPlaying()) schedule();
        }

        private void schedule() {
            if (ticking) return;
            ticking = true;
            postDelayed(tick, 500);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            schedule();
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(tick);
            ticking = false;
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas c) {
            Player p = host.client.player();
            long pos = p == null ? 0 : Math.max(0, p.getCurrentPosition());
            long dur = p == null ? 0 : Math.max(0, p.getDuration());
            float frac = dur > 0 ? Math.min(1f, pos / (float) dur) : 0f;
            String a = SeekMath.fmt(pos), b = SeekMath.fmt(dur);
            float cy = getHeight() / 2f;
            float ta = text.measureText("00:00");
            float left = ta + Ui.dp(10), right = getWidth() - ta - Ui.dp(10);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(a, 0, cy + Ui.dp(4), text);
            text.setTextAlign(Paint.Align.RIGHT);
            c.drawText(b, getWidth(), cy + Ui.dp(4), text);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeWidth(Ui.dp(3));
            line.setColor(0x33FFFFFF);
            c.drawLine(left, cy, right, cy, line);
            if (frac > 0f) {
                line.setColor(Theme.accent());
                c.drawLine(left, cy, left + (right - left) * frac, cy, line);
                line.setStyle(Paint.Style.FILL);
                c.drawCircle(left + (right - left) * frac, cy, Ui.dp(5), line);
            }
            if (p != null && p.isPlaying()) schedule();
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            Player p = host.client.player();
            if (p == null || p.getDuration() <= 0) return false;
            float ta = text.measureText("00:00");
            float left = ta + Ui.dp(10), right = getWidth() - ta - Ui.dp(10);
            if (e.getAction() == android.view.MotionEvent.ACTION_UP) {
                float f = Math.max(0f, Math.min(1f, (e.getX() - left) / Math.max(1f, right - left)));
                p.seekTo((long) (p.getDuration() * f));
                invalidate();
            }
            return true;
        }
    }
}
