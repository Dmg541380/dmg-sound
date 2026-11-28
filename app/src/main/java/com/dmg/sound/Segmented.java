package com.dmg.sound;

import android.content.Context;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Selector de opciones en "píldora" de cristal; la elegida se ilumina con el color del tema. */
final class Segmented extends LinearLayout {

    interface Listener {
        void onSelect(int index);
    }

    private final TextView[] items;
    private int selected;
    private Listener listener;

    Segmented(Context c, String[] labels, float sp) {
        super(c);
        setOrientation(HORIZONTAL);
        setBackground(Ui.glass(20, Ui.fill(), Ui.stroke()));
        setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(3));
        items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = Ui.text(c, labels[i], sp, Ui.WHITE, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(4), Ui.dp(10), Ui.dp(4), Ui.dp(10));
            t.setOnClickListener(v -> {
                if (idx == selected) return;
                setSelected(idx);
                if (listener != null) listener.onSelect(idx);
            });
            items[i] = t;
            addView(t, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        paint();
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setSelected(int index) {
        selected = index;
        paint();
    }

    private void paint() {
        for (int i = 0; i < items.length; i++) {
            if (i == selected) {
                items[i].setBackground(new GlowDrawable(Ui.dp(17), Ui.dp(2), true, Theme.accent()));
                items[i].setTextColor(Ui.WHITE);
            } else {
                items[i].setBackground(null);
                items[i].setTextColor(Ui.MUTED);
            }
        }
    }

    /** Colores muy claros (blanco, dorado) necesitan texto oscuro para leerse. */
    static boolean isLight(int color) {
        double lum = (0.299 * android.graphics.Color.red(color)
                + 0.587 * android.graphics.Color.green(color)
                + 0.114 * android.graphics.Color.blue(color)) / 255.0;
        return lum > 0.72;
    }
}
