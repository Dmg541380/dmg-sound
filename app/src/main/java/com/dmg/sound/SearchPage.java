package com.dmg.sound;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Búsqueda en YouTube Music. */
final class SearchPage extends LinearLayout {

    private static final String[] GENRES = {
            "Éxitos del momento", "Reggaetón", "Pop latino", "Salsa", "Vallenato",
            "Rock en español", "Electrónica", "Hip-hop", "Baladas", "Clásica"
    };

    private final MainActivity host;
    private final EditText input;
    private final TextView status;
    private final LinearLayout results;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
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

        HorizontalScrollView chips = new HorizontalScrollView(host);
        chips.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = new LinearLayout(host);
        chipRow.setOrientation(HORIZONTAL);
        for (final String g : GENRES) {
            TextView chip = Ui.text(host, g, 14, Ui.WHITE, false);
            chip.setBackground(Ui.glass(18, Ui.fill(), Ui.stroke()));
            chip.setPadding(Ui.dp(14), Ui.dp(8), Ui.dp(14), Ui.dp(8));
            chip.setOnClickListener(v -> {
                input.setText(g);
                search(g);
            });
            chipRow.addView(chip, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        }
        chips.addView(chipRow);
        addView(chips);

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

        status.setText("Elige un género o escribe lo que quieres escuchar.");
    }

    private void search(String raw) {
        final String q = raw == null ? "" : raw.trim();
        if (q.isEmpty()) return;
        InputMethodManager imm =
                (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);

        final int mine = ++ticket;
        status.setText("Buscando…");
        exec.execute(() -> {
            try {
                final List<Track> found = YtMusic.searchSongs(q);
                host.runOnUiThread(() -> {
                    if (mine != ticket) return;
                    if (found.isEmpty()) {
                        results.removeAllViews();
                        status.setText("Sin resultados para \"" + q + "\".");
                    } else {
                        status.setText(found.size() + " canciones");
                        TrackRows.fill(results, found, host);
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
