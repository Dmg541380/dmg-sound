package com.dmg.sound;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;

/** Favoritos, descargas (sin internet), playlists, recientes y música del dispositivo. */
final class LibraryPage extends LinearLayout implements Downloads.Listener {

    private static final int FAVS = 0;
    private static final int DOWNLOADED = 1;
    private static final int PLAYLISTS = 2;
    private static final int RECENTS = 3;
    private static final int DEVICE = 4;
    private static final String[] NAMES =
            {"Favoritos", "Descargas", "Playlists", "Recientes", "Mi música"};

    private final MainActivity host;
    private final TextView[] segments = new TextView[NAMES.length];
    private final TextView status;
    private final LinearLayout actions;
    private final LinearLayout list;
    // Un solo hilo que se apaga solo tras 30 s sin trabajo (antes quedaba vivo para siempre)
    private final ExecutorService exec = newWorker();

    private static ExecutorService newWorker() {
        java.util.concurrent.ThreadPoolExecutor ex = new java.util.concurrent.ThreadPoolExecutor(
                1, 1, 30, java.util.concurrent.TimeUnit.SECONDS,
                new java.util.concurrent.LinkedBlockingQueue<>());
        ex.allowCoreThreadTimeOut(true);
        return ex;
    }
    private int segment = FAVS;
    private int ticket;
    private List<Track> deviceCache;
    private String openPlaylist;

    LibraryPage(MainActivity host) {
        super(host);
        this.host = host;
        setOrientation(VERTICAL);
        setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), 0);

        addView(Ui.text(host, "Música", 32, Ui.WHITE, true));

        HorizontalScrollView chips = new HorizontalScrollView(host);
        chips.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(HORIZONTAL);
        for (int i = 0; i < NAMES.length; i++) {
            final int idx = i;
            TextView t = Ui.text(host, NAMES[i], 14, Ui.WHITE, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(16), Ui.dp(9), Ui.dp(16), Ui.dp(9));
            t.setOnClickListener(v -> {
                segment = idx;
                openPlaylist = null;
                refresh();
            });
            segments[i] = t;
            row.addView(t, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        }
        chips.addView(row);
        addView(chips, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 10));

        actions = new LinearLayout(host);
        actions.setOrientation(HORIZONTAL);
        addView(actions, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 6));

        status = Ui.text(host, "", 14, Ui.MUTED, false);
        addView(status, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 6));

        ScrollView scroll = new ScrollView(host);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(host);
        list.setOrientation(VERTICAL);
        list.setPadding(0, 0, 0, Ui.dp(24));
        scroll.addView(list);
        addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        refresh();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Downloads.addListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        Downloads.removeListener(this);
        super.onDetachedFromWindow();
    }

    /** Si cambian las descargas y se está viendo esa lista, se repinta al terminar. */
    @Override
    public void onDownloadsChanged() {
        if (segment == DOWNLOADED && getVisibility() == VISIBLE) {
            final List<Track> now = Downloads.tracks();
            // Evita reconstruir en cada avance de progreso: solo si cambió la cantidad
            if (now.size() != list.getChildCount()) refresh();
        }
    }

    /** Vuelve a pintar la lista actual (se llama al entrar a la pestaña). */
    void refresh() {
        for (int i = 0; i < NAMES.length; i++) {
            segments[i].setBackground(i == segment
                    ? Ui.glass(18, Ui.withAlpha(Theme.accent(), 0xB0), 0)
                    : Ui.glass(18, Ui.fill(), 0));
            segments[i].setTextColor(i == segment
                    ? (Segmented.isLight(Theme.accent()) ? 0xFF101018 : Ui.WHITE) : Ui.MUTED);
        }
        switch (segment) {
            case DEVICE:
                showDevice();
                break;
            case PLAYLISTS:
                if (openPlaylist == null) showPlaylists();
                else showPlaylist(openPlaylist);
                break;
            case DOWNLOADED:
                show(Downloads.tracks(),
                        "Aún no hay descargas. Toca la flecha ↓ de una canción y quedará "
                                + "disponible sin internet.", null);
                break;
            case RECENTS:
                show(LibraryStore.recents(), "Todavía no has reproducido nada.", null);
                break;
            default:
                show(LibraryStore.favorites(),
                        "Aún no tienes favoritos. Agrégalos desde el menú ⋯ de una canción.", null);
                break;
        }
    }

    // ------------------------------------------------------------ playlists

    private void showPlaylists() {
        ticket++;
        actions.removeAllViews();
        list.removeAllViews();
        actions.addView(actionButton("+  Nueva playlist", () ->
                TrackMenu.askName(host, name -> {
                    LibraryStore.createPlaylist(name);
                    refresh();
                })), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        List<String> names = LibraryStore.playlistNames();
        if (names.isEmpty()) {
            status.setText("Crea tu primera playlist y agrégale canciones desde el menú ⋯.");
            return;
        }
        status.setText(names.size() + (names.size() == 1 ? " playlist" : " playlists"));
        for (final String name : names) {
            List<Track> tracks = LibraryStore.playlist(name);
            LinearLayout card = new LinearLayout(host);
            card.setOrientation(VERTICAL);
            card.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(14));
            card.setBackground(Ui.glass(18, 0x14FFFFFF, 0));
            card.addView(Ui.oneLine(host, name, 17, Ui.WHITE, true));
            int off = 0;
            for (Track t : tracks) if (Downloads.has(t.id) || !t.isYoutube()) off++;
            card.addView(Ui.text(host, tracks.size() + (tracks.size() == 1 ? " canción" : " canciones")
                    + (tracks.isEmpty() ? "" : "  ·  " + off + " sin internet"), 12, Ui.MUTED, false));
            card.setOnClickListener(v -> {
                openPlaylist = name;
                refresh();
            });
            list.addView(card, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 3));
        }
    }

    private void showPlaylist(final String name) {
        ticket++;
        actions.removeAllViews();
        final List<Track> tracks = LibraryStore.playlist(name);
        status.setText("‹  Playlists   ·   " + name + "   ·   " + tracks.size()
                + (tracks.size() == 1 ? " canción" : " canciones"));
        status.setTextColor(Ui.WHITE);
        status.setOnClickListener(v -> {
            openPlaylist = null;
            refresh();
        });
        if (tracks.isEmpty()) {
            list.removeAllViews();
            actions.addView(actionButton("Eliminar playlist", () -> deletePlaylist(name)),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            list.addView(Ui.text(host, "Está vacía. Usa el menú ⋯ de una canción › "
                    + "Agregar a una playlist.", 14, Ui.MUTED, false));
            return;
        }
        addPlayButtons(tracks);
        TextView del = actionButton("Eliminar", () -> deletePlaylist(name));
        actions.addView(del, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
        ((LinearLayout.LayoutParams) del.getLayoutParams()).weight = 0.7f;
        TrackRows.fill(list, tracks, host, name, this::refresh);
    }

    private void deletePlaylist(String name) {
        LibraryStore.deletePlaylist(name);
        openPlaylist = null;
        refresh();
    }

    // ------------------------------------------------------------ listas

    private void showDevice() {
        if (deviceCache != null) {
            show(deviceCache, "No se encontró música en este teléfono.", null);
            return;
        }
        host.withAudioPermission(() -> {
            final int mine = ++ticket;
            status.setText("Buscando música en tu teléfono…");
            list.removeAllViews();
            actions.removeAllViews();
            exec.execute(() -> {
                final List<Track> found = LocalMusic.scan(host);
                host.runOnUiThread(() -> {
                    if (mine != ticket || segment != DEVICE) return;
                    deviceCache = found;
                    show(found, "No se encontró música en este teléfono.", null);
                });
            });
        }, () -> {
            list.removeAllViews();
            actions.removeAllViews();
            status.setText("Necesito permiso para leer la música del teléfono.");
        });
    }

    private void show(final List<Track> tracks, String emptyMessage, String playlist) {
        ticket++;
        status.setTextColor(Ui.MUTED);
        status.setOnClickListener(null);
        actions.removeAllViews();
        if (tracks.isEmpty()) {
            list.removeAllViews();
            status.setText(emptyMessage);
            return;
        }
        status.setText(tracks.size() + (tracks.size() == 1 ? " canción" : " canciones"));
        addPlayButtons(tracks);
        TrackRows.fill(list, tracks, host, playlist, this::refresh);
    }

    private void addPlayButtons(final List<Track> tracks) {
        actions.addView(actionButton("Reproducir todo", () -> host.playQueue(tracks, 0)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView shuffle = actionButton("Aleatorio", () -> {
            List<Track> shuffled = new ArrayList<>(tracks);
            Collections.shuffle(shuffled);
            host.playQueue(shuffled, 0);
        });
        actions.addView(shuffle, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
        ((LinearLayout.LayoutParams) shuffle.getLayoutParams()).weight = 1f;
        final int pending = Downloads.pending(tracks);
        if (pending > 0) {
            final TextView dl = actionButton("Bajar " + pending, null);
            dl.setOnClickListener(v -> {
                Downloads.startAll(tracks, segment == PLAYLISTS && openPlaylist != null
                        ? openPlaylist : "esta lista");
                dl.setText("Bajando…");
            });
            actions.addView(dl, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
            ((LinearLayout.LayoutParams) dl.getLayoutParams()).weight = 1f;
        }
    }

    private TextView actionButton(String label, final Runnable r) {
        TextView b = Ui.text(host, label, 15, Ui.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.glass(16, Ui.fillStrong(), Ui.stroke()));
        b.setPadding(0, Ui.dp(11), 0, Ui.dp(11));
        if (r != null) b.setOnClickListener((View v) -> r.run());
        return b;
    }
}
