package com.dmg.sound;

import android.app.Dialog;
import android.content.Context;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;

/** Búsqueda en YouTube Music, con listas sugeridas mientras no se busca nada. */
final class SearchPage extends LinearLayout {

    private final MainActivity host;
    private final EditText input;
    private final TextView status;
    private final LinearLayout results;
    // Un solo hilo que se apaga solo tras 30 s sin trabajo (antes quedaba vivo para siempre)
    private final ExecutorService exec = newWorker();

    private static ExecutorService newWorker() {
        java.util.concurrent.ThreadPoolExecutor ex = new java.util.concurrent.ThreadPoolExecutor(
                1, 1, 30, java.util.concurrent.TimeUnit.SECONDS,
                new java.util.concurrent.LinkedBlockingQueue<>());
        ex.allowCoreThreadTimeOut(true);
        return ex;
    }
    private int ticket;

    SearchPage(MainActivity host) {
        super(host);
        this.host = host;
        setOrientation(VERTICAL);
        setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), 0);

        addView(Ui.text(host, "Buscar", 32, Ui.WHITE, true));
        addView(Ui.text(host, "Todo YouTube Music, con tu sonido mejorado", 14, Ui.MUTED, false));

        input = new EditText(host);
        input.setHint("Canciones, artistas, álbumes");
        input.setHintTextColor(Ui.MUTED);
        input.setTextColor(Ui.WHITE);
        input.setTextSize(16);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setBackground(Ui.glass(16, Ui.fill(), Ui.stroke()));
        input.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                search(input.getText().toString());
                return true;
            }
            return false;
        });
        addView(input, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 8));

        status = Ui.text(host, "", 14, Ui.MUTED, false);
        status.setGravity(Gravity.CENTER_VERTICAL);
        addView(status, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 6));

        ScrollView scroll = new ScrollView(host);
        scroll.setVerticalScrollBarEnabled(false);
        results = new LinearLayout(host);
        results.setOrientation(VERTICAL);
        results.setPadding(0, 0, 0, Ui.dp(24));
        scroll.addView(results);
        addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        showLists();
    }

    /** Vuelve a las listas sugeridas (al entrar y al borrar la búsqueda). */
    void showLists() {
        ticket++;
        results.removeAllViews();
        status.setText("Elige una lista o escribe lo que quieres escuchar.");

        int age = Mixes.age(host);
        section("Para ti", Mixes.forYou(host));
        section("Momentos", Mixes.moments());
        section("Géneros", Mixes.genres());

        TextView edad = Ui.text(host,
                age > 0 ? "Tengo " + age + " años · cambiar" : "Dime tu edad y te armo la música de tus años",
                13, Theme.accent(), false);
        edad.setPadding(Ui.dp(4), Ui.dp(10), Ui.dp(4), Ui.dp(4));
        edad.setOnClickListener(v -> askAge(host, this::showLists));
        results.addView(edad);
    }

    /** Un título y su fila de listas, que se desliza de lado. */
    private void section(String title, List<Mixes.Mix> mixes) {
        if (mixes.isEmpty()) return;
        results.addView(heading(title));

        HorizontalScrollView row = new HorizontalScrollView(host);
        row.setHorizontalScrollBarEnabled(false);
        row.setClipToPadding(false);
        LinearLayout line = new LinearLayout(host);
        line.setOrientation(HORIZONTAL);
        for (final Mixes.Mix m : mixes) line.addView(card(m));
        row.addView(line);
        results.addView(row);
    }

    /** Una lista: esfera con su color, el nombre debajo y la línea de ayuda. */
    private View card(final Mixes.Mix m) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        MixOrb orb = new MixOrb(host, m.name, m.color);
        box.addView(orb, new LinearLayout.LayoutParams(Ui.dp(118), Ui.dp(118)));

        TextView nombre = Ui.oneLine(host, m.name, 14.5f, Ui.WHITE, true);
        nombre.setGravity(Gravity.CENTER);
        box.addView(nombre, Ui.lp(Ui.dp(118), ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));

        TextView note = Ui.oneLine(host, m.note, 11.5f, Ui.MUTED, false);
        note.setGravity(Gravity.CENTER);
        box.addView(note, Ui.lp(Ui.dp(118), ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1, 0, 0));

        box.setOnClickListener(v -> {
            input.setText(m.name);
            search(m.query, m.name);
        });
        box.setLayoutParams(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 14, 0));
        return box;
    }

    /** Fila que se desliza con las primeras canciones encontradas, en esferas. */
    private View picks(final List<Track> found) {
        HorizontalScrollView row = new HorizontalScrollView(host);
        row.setHorizontalScrollBarEnabled(false);
        row.setClipToPadding(false);
        LinearLayout line = new LinearLayout(host);
        line.setOrientation(HORIZONTAL);
        int n = Math.min(10, found.size());
        for (int i = 0; i < n; i++) {
            final int index = i;
            Track t = found.get(i);

            LinearLayout box = new LinearLayout(host);
            box.setOrientation(VERTICAL);
            box.setGravity(Gravity.CENTER_HORIZONTAL);

            ImageView art = new ImageView(host);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Orb.apply(art);
            ImageLoader.load(t.thumb, art);
            box.addView(art, new LinearLayout.LayoutParams(Ui.dp(118), Ui.dp(118)));

            TextView tit = Ui.oneLine(host, t.title, 14.5f, Ui.WHITE, true);
            tit.setGravity(Gravity.CENTER);
            box.addView(tit, Ui.lp(Ui.dp(118), ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));

            TextView art2 = Ui.oneLine(host, t.artist, 11.5f, Ui.MUTED, false);
            art2.setGravity(Gravity.CENTER);
            box.addView(art2, Ui.lp(Ui.dp(118), ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1, 0, 0));

            box.setOnClickListener(v -> host.playQueue(found, index));
            line.addView(box, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 14, 0));
        }
        row.addView(line);
        return row;
    }

    /** Título de sección, como en las pantallas de música. */
    private TextView heading(String text) {
        TextView t = Ui.text(host, text, 18, Ui.WHITE, true);
        t.setPadding(Ui.dp(2), Ui.dp(16), 0, Ui.dp(10));
        return t;
    }

    /** Pregunta la edad. Se puede dejar sin responder. */
    static void askAge(final MainActivity host, final Runnable after) {
        final Dialog[] box = new Dialog[1];
        final boolean[] contestado = { false };
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(GlassDialog.title(host, "¿Qué edad tienes?"));

        TextView hint = Ui.text(host,
                "Solo sirve para sugerirte la música de tus años. Se queda en el teléfono.",
                13, Ui.MUTED, false);
        hint.setGravity(Gravity.CENTER);
        col.addView(hint, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 2, 0, 8));

        final EditText edad = new EditText(host);
        edad.setHint("Edad");
        edad.setHintTextColor(Ui.MUTED);
        edad.setTextColor(Ui.WHITE);
        edad.setTextSize(22);
        edad.setGravity(Gravity.CENTER);
        edad.setSingleLine(true);
        edad.setInputType(InputType.TYPE_CLASS_NUMBER);
        edad.setBackground(Ui.glass(16, Ui.fill(), Ui.stroke()));
        edad.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(10));
        int tengo = Mixes.age(host);
        if (tengo > 0) edad.setText(String.valueOf(tengo));
        col.addView(edad, Ui.lp(Ui.dp(140), ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 10));

        col.addView(GlassDialog.item(host, "Listo", Theme.accent(), v -> {
            int n = 0;
            try { n = Integer.parseInt(edad.getText().toString().trim()); } catch (Exception e) { n = 0; }
            if (n > 0) Mixes.setAge(host, n); else Mixes.markAsked(host);
            contestado[0] = true;
            box[0].dismiss();
            if (after != null) after.run();
        }));
        col.addView(GlassDialog.item(host, "Prefiero no decirlo", Ui.MUTED, v -> {
            Mixes.markAsked(host);
            contestado[0] = true;
            box[0].dismiss();
            if (after != null) after.run();
        }));
        box[0] = GlassDialog.show(host, col);
        // aunque la cierre tocando fuera, no se vuelve a preguntar
        box[0].setOnDismissListener(d -> {
            if (!contestado[0]) {
                Mixes.markAsked(host);
                if (after != null) after.run();
            }
        });
    }

    private void search(String raw) {
        search(raw, null);
    }

    private void search(String raw, final String titulo) {
        final String q = raw == null ? "" : raw.trim();
        if (q.isEmpty()) { showLists(); return; }
        InputMethodManager imm =
                (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);

        final int mine = ++ticket;
        results.removeAllViews();
        status.setText("Buscando…");
        exec.execute(() -> {
            try {
                final List<Track> found = YtMusic.searchSongs(q);
                host.runOnUiThread(() -> {
                    if (mine != ticket) return;
                    if (found.isEmpty()) {
                        results.removeAllViews();
                        status.setText("Sin resultados para \"" + (titulo != null ? titulo : q) + "\".");
                    } else {
                        status.setText(titulo != null
                                ? titulo + " · " + found.size() + " canciones"
                                : found.size() + " canciones");
                        results.removeAllViews();
                        results.addView(heading(titulo != null ? titulo : "Lo mejor"));
                        results.addView(picks(found));
                        results.addView(heading("Todas las canciones"));
                        LinearLayout lista = new LinearLayout(host);
                        lista.setOrientation(VERTICAL);
                        results.addView(lista);
                        TrackRows.fill(lista, found, host);
                    }
                });
            } catch (final Exception e) {
                host.runOnUiThread(() -> {
                    if (mine != ticket) return;
                    results.removeAllViews();
                    String m = e.getMessage() != null ? e.getMessage() : e.toString();
                    status.setText("No se pudo buscar: " + m
                            + "\nRevisa tu conexión e inténtalo de nuevo.");
                });
            }
        });
    }
}
