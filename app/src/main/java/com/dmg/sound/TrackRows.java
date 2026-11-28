package com.dmg.sound;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;

import java.util.List;

/** Filas de canciones con portada, título, artista, descarga y menú. */
final class TrackRows {

    private TrackRows() {
    }

    static void fill(LinearLayout parent, final List<Track> tracks, final MainActivity host) {
        fill(parent, tracks, host, null, null);
    }

    /** {@code playlist}: nombre de la playlist abierta (o null); {@code changed}: repintar lista. */
    static void fill(LinearLayout parent, final List<Track> tracks, final MainActivity host,
                     final String playlist, final Runnable changed) {
        parent.removeAllViews();
        for (int i = 0; i < tracks.size(); i++) {
            parent.addView(row(host, tracks, i, playlist, changed),
                    Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                            0, 3, 0, 3));
        }
    }

    private static View row(final MainActivity host, final List<Track> tracks, final int index,
                            final String playlist, final Runnable changed) {
        final Track t = tracks.get(index);

        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(4), Ui.dp(8));
        row.setBackground(Ui.glass(16, 0x14FFFFFF, 0));

        ImageView art = new ImageView(host);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        // v9.5: carátula en esfera de vidrio con borde de luz del color de la portada
        Orb.apply(art);
        ImageLoader.load(t.thumb, art);
        row.addView(art, new LinearLayout.LayoutParams(Ui.dp(84), Ui.dp(84)));

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.oneLine(host, t.title, 16, Ui.WHITE, true));
        col.addView(Ui.oneLine(host, t.artist, 13, Ui.MUTED, false));
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ((LinearLayout.LayoutParams) col.getLayoutParams()).setMargins(Ui.dp(12), 0, Ui.dp(8), 0);

        final DownloadButton dl = new DownloadButton(host);
        dl.setTrack(t);
        dl.setOnClickListener(v -> {
            if (Downloads.has(t.id)) {
                TrackMenu.show(host, t, playlist, changed);
            } else if (Downloads.progress(t.id) < 0f) {
                Downloads.start(t);
            }
        });
        row.addView(dl, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(44)));

        IconView more = new IconView(host, Icons.MORE, Ui.MUTED);
        more.setScale(0.5f);
        more.setOnClickListener(v -> TrackMenu.show(host, t, playlist, changed));
        row.addView(more, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(44)));

        row.setOnClickListener(v -> host.playQueue(tracks, index));
        row.setOnLongClickListener(v -> {
            TrackMenu.show(host, t, playlist, changed);
            return true;
        });
        return row;
    }
}
