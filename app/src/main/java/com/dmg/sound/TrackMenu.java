package com.dmg.sound;

import android.app.Dialog;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Menú de una canción: reproducir, descargar, playlists y favoritos. */
final class TrackMenu {

    private TrackMenu() {
    }

    /**
     * @param inPlaylist nombre de la playlist abierta (permite "Quitar de esta playlist"), o null
     * @param changed    se llama cuando algo cambió y la lista debe repintarse (puede ser null)
     */
    static void show(final MainActivity host, final Track t, final String inPlaylist,
                     final Runnable changed) {
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(GlassDialog.title(host, t.title));
        TextView artist = Ui.oneLine(host, t.artist, 13, Ui.MUTED, false);
        artist.setPadding(0, 0, 0, Ui.dp(8));
        col.addView(artist);
        final Dialog[] box = new Dialog[1];

        col.addView(GlassDialog.item(host, "Reproducir", Ui.WHITE, v -> {
            box[0].dismiss();
            List<Track> one = new ArrayList<>();
            one.add(t);
            host.playQueue(one, 0);
        }));

        if (t.isYoutube()) {
            if (Downloads.has(t.id)) {
                col.addView(GlassDialog.item(host, "Quitar descarga", Ui.WHITE, v -> {
                    box[0].dismiss();
                    Downloads.remove(t);
                    if (changed != null) changed.run();
                }));
            } else if (Downloads.progress(t.id) >= 0f) {
                col.addView(GlassDialog.item(host, "Descargando…", Ui.MUTED, v -> box[0].dismiss()));
            } else {
                col.addView(GlassDialog.item(host, "Descargar para escuchar sin internet",
                        Ui.WHITE, v -> {
                            box[0].dismiss();
                            Downloads.start(t);
                        }));
            }
        }

        col.addView(GlassDialog.item(host, "Agregar a una playlist", Ui.WHITE, v -> {
            box[0].dismiss();
            pickPlaylist(host, t, changed);
        }));

        if (inPlaylist != null) {
            col.addView(GlassDialog.item(host, "Quitar de «" + inPlaylist + "»", Ui.WHITE, v -> {
                box[0].dismiss();
                LibraryStore.removeFromPlaylist(inPlaylist, t.id);
                if (changed != null) changed.run();
            }));
        }

        final boolean fav = LibraryStore.isFav(t.id);
        col.addView(GlassDialog.item(host, fav ? "Quitar de favoritos" : "Agregar a favoritos",
                Ui.WHITE, v -> {
                    box[0].dismiss();
                    LibraryStore.toggle(t);
                    if (changed != null) changed.run();
                }));

        box[0] = GlassDialog.show(host, col);
    }

    /** Lista de playlists para elegir una (o crear una nueva). */
    static void pickPlaylist(final MainActivity host, final Track t, final Runnable changed) {
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(GlassDialog.title(host, "Agregar a una playlist"));
        final Dialog[] box = new Dialog[1];

        LinearLayout list = new LinearLayout(host);
        list.setOrientation(LinearLayout.VERTICAL);
        for (final String name : LibraryStore.playlistNames()) {
            int n = LibraryStore.playlist(name).size();
            list.addView(GlassDialog.item(host, name + "  ·  " + n, Ui.WHITE, v -> {
                box[0].dismiss();
                boolean added = LibraryStore.addToPlaylist(name, t);
                Toast.makeText(host, added ? "Agregada a «" + name + "»"
                        : "Ya estaba en «" + name + "»", Toast.LENGTH_SHORT).show();
                if (changed != null) changed.run();
            }));
        }
        ScrollView sv = new ScrollView(host);
        sv.addView(list);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(GlassDialog.item(host, "+  Nueva playlist", Theme.accent(), v -> {
            box[0].dismiss();
            askName(host, name -> {
                String made = LibraryStore.createPlaylist(name);
                if (made.isEmpty()) return;
                LibraryStore.addToPlaylist(made, t);
                Toast.makeText(host, "Creada «" + made + "» con esta canción",
                        Toast.LENGTH_SHORT).show();
                if (changed != null) changed.run();
            });
        }));
        box[0] = GlassDialog.show(host, col);
    }

    interface NameCallback {
        void onName(String name);
    }

    /** Pide el nombre de una playlist nueva. */
    static void askName(final MainActivity host, final NameCallback cb) {
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(GlassDialog.title(host, "Nueva playlist"));
        final EditText input = new EditText(host);
        input.setHint("Nombre");
        input.setHintTextColor(Ui.MUTED);
        input.setTextColor(Ui.WHITE);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setBackground(Ui.glass(14, Ui.fill(), Ui.stroke()));
        input.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(14), Ui.dp(12));
        col.addView(input);
        final Dialog[] box = new Dialog[1];
        TextView ok = GlassDialog.item(host, "Crear", Theme.accent(), v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) return;
            box[0].dismiss();
            cb.onName(name);
        });
        ok.setGravity(Gravity.CENTER);
        col.addView(ok, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
        box[0] = GlassDialog.show(host, col);
        input.requestFocus();
        if (box[0].getWindow() != null) {
            box[0].getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
    }
}
