package com.dmg.sound;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Ventanas emergentes con el mismo estilo de cristal oscuro de la app. */
final class GlassDialog {

    private GlassDialog() {
    }

    static Dialog show(Activity host, View content) {
        Dialog d = new Dialog(host);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.glass(26, 0xF2161622, 0x33FFFFFF));
        box.setPadding(Ui.dp(20), Ui.dp(18), Ui.dp(20), Ui.dp(14));
        box.addView(content);
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout((int) (host.getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(0.55f);
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        d.show();
        return d;
    }

    static TextView title(Activity host, String text) {
        TextView t = Ui.text(host, text, 20, Ui.WHITE, true);
        t.setPadding(0, 0, 0, Ui.dp(10));
        return t;
    }

    /** Una fila tocable del menú. */
    static TextView item(Activity host, String label, int color, View.OnClickListener click) {
        TextView t = Ui.text(host, label, 16, color, false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(14), Ui.dp(14));
        t.setBackground(Ui.glass(14, 0x14FFFFFF, 0));
        t.setOnClickListener(click);
        t.setLayoutParams(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 3));
        return t;
    }
}
