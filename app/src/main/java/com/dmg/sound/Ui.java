package com.dmg.sound;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Ayudas de interfaz: medidas, colores y el estilo "cristal" translúcido. */
final class Ui {

    static final int WHITE = 0xFFFFFFFF;
    static final int MUTED = 0x99FFFFFF;
    static final int[] RAINBOW = {
            0xFFFF3B30, 0xFFFF9500, 0xFFFFCC00, 0xFF34C759,
            0xFF00C7BE, 0xFF0A84FF, 0xFFBF5AF2, 0xFFFF2D55
    };

    private static float density = 3f;

    private Ui() {
    }

    static void init(Context c) {
        density = c.getResources().getDisplayMetrics().density;
    }

    static int dp(float v) {
        return Math.round(v * density);
    }

    /** Relleno de los paneles de cristal (depende de "Intensidad del cristal"). */
    static int fill() {
        return Color.argb(Theme.fillAlpha(), 255, 255, 255);
    }

    /** Relleno de cristal para elementos que deben destacar un poco más. */
    static int fillStrong() {
        return Color.argb(Math.min(0x70, Math.round(Theme.fillAlpha() * 1.7f)), 255, 255, 255);
    }

    /** Borde fino de los paneles de cristal. */
    static int stroke() {
        return Color.argb(Math.min(0x30, Math.round(Theme.fillAlpha() * 0.8f)), 255, 255, 255);
    }

    static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    /** Botón principal: relleno del color del tema (gris apagado si está desactivado). */
    static android.graphics.drawable.StateListDrawable primaryButton() {
        android.graphics.drawable.StateListDrawable s =
                new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{-android.R.attr.state_enabled}, glass(14, 0x33FFFFFF, 0));
        s.addState(new int[]{}, glass(14, withAlpha(Theme.accent(), 0xE6), 0));
        return s;
    }

    /** Botón secundario: cristal con borde del color del tema. */
    static android.graphics.drawable.Drawable secondaryButton() {
        return glass(14, fill(), withAlpha(Theme.accent(), 0xCC));
    }

    static android.graphics.drawable.Drawable glass(float radiusDp, int fill, int stroke) {
        return new GlassDrawable(dp(radiusDp), fill, stroke);
    }

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static TextView oneLine(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = text(c, s, sp, color, bold);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** Parámetros de LinearLayout con márgenes en dp. */
    static LinearLayout.LayoutParams lp(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    static void round(View v, final float radiusDp) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(radiusDp));
            }
        });
    }

    static String time(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    static int blend(int a, int b, float t) {
        return Color.argb(
                (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
}
