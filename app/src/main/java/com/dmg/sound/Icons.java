package com.dmg.sound;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Iconos dibujados con Canvas (sin archivos de imagen ni fuentes). */
final class Icons {

    static final int PLAY = 0;
    static final int PAUSE = 1;
    static final int PREV = 2;
    static final int NEXT = 3;
    static final int SHUFFLE = 4;
    static final int REPEAT = 5;
    static final int HEART = 6;
    static final int HEART_FILLED = 7;
    static final int SEARCH = 8;
    static final int LIBRARY = 9;
    static final int NOW = 10;
    static final int SLIDERS = 11;
    static final int WAVE = 12;
    static final int REPEAT_ONE = 13;
    static final int GEAR = 14;
    static final int DOWNLOAD = 15;
    static final int CHECK = 16;
    static final int MORE = 17;
    static final int PLAYLIST_ADD = 18;
    static final int MIC = 19;
    static final int QUEUE = 20;
    static final int MOON = 21;
    static final int MIX = 22;
    static final int PARTY = 23;
    static final int PALETTE = 24;
    static final int CLOSE = 25;

    private static final Path PATH = new Path();
    private static final RectF RECT = new RectF();

    private Icons() {
    }

    /** Dibuja el icono centrado en (cx, cy) dentro de un cuadrado de lado {@code s}. */
    static void draw(Canvas c, int type, float cx, float cy, float s, Paint p) {
        float stroke = Math.max(2f, s * 0.085f);
        p.setStrokeWidth(stroke);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        c.save();
        c.translate(cx, cy);
        switch (type) {
            case PLAY:
                fill(p);
                PATH.reset();
                PATH.moveTo(-0.28f * s, -0.4f * s);
                PATH.lineTo(0.42f * s, 0);
                PATH.lineTo(-0.28f * s, 0.4f * s);
                PATH.close();
                c.drawPath(PATH, p);
                break;
            case PAUSE:
                fill(p);
                RECT.set(-0.30f * s, -0.38f * s, -0.07f * s, 0.38f * s);
                c.drawRoundRect(RECT, s * 0.06f, s * 0.06f, p);
                RECT.set(0.07f * s, -0.38f * s, 0.30f * s, 0.38f * s);
                c.drawRoundRect(RECT, s * 0.06f, s * 0.06f, p);
                break;
            case PREV:
                fill(p);
                RECT.set(-0.42f * s, -0.36f * s, -0.30f * s, 0.36f * s);
                c.drawRoundRect(RECT, s * 0.04f, s * 0.04f, p);
                PATH.reset();
                PATH.moveTo(0.40f * s, -0.36f * s);
                PATH.lineTo(-0.22f * s, 0);
                PATH.lineTo(0.40f * s, 0.36f * s);
                PATH.close();
                c.drawPath(PATH, p);
                break;
            case NEXT:
                fill(p);
                RECT.set(0.30f * s, -0.36f * s, 0.42f * s, 0.36f * s);
                c.drawRoundRect(RECT, s * 0.04f, s * 0.04f, p);
                PATH.reset();
                PATH.moveTo(-0.40f * s, -0.36f * s);
                PATH.lineTo(0.22f * s, 0);
                PATH.lineTo(-0.40f * s, 0.36f * s);
                PATH.close();
                c.drawPath(PATH, p);
                break;
            case SHUFFLE:
                line(p);
                PATH.reset();
                PATH.moveTo(-0.42f * s, 0.24f * s);
                PATH.lineTo(-0.12f * s, 0.24f * s);
                PATH.lineTo(0.14f * s, -0.24f * s);
                PATH.lineTo(0.30f * s, -0.24f * s);
                PATH.moveTo(-0.42f * s, -0.24f * s);
                PATH.lineTo(-0.12f * s, -0.24f * s);
                PATH.lineTo(0.14f * s, 0.24f * s);
                PATH.lineTo(0.30f * s, 0.24f * s);
                c.drawPath(PATH, p);
                fill(p);
                arrowHead(c, 0.30f * s, -0.24f * s, s, p);
                arrowHead(c, 0.30f * s, 0.24f * s, s, p);
                break;
            case REPEAT:
            case REPEAT_ONE:
                line(p);
                RECT.set(-0.40f * s, -0.24f * s, 0.40f * s, 0.24f * s);
                c.drawRoundRect(RECT, s * 0.2f, s * 0.2f, p);
                fill(p);
                PATH.reset();
                PATH.moveTo(0.02f * s, -0.38f * s);
                PATH.lineTo(0.02f * s, -0.10f * s);
                PATH.lineTo(0.24f * s, -0.24f * s);
                PATH.close();
                c.drawPath(PATH, p);
                if (type == REPEAT_ONE) {
                    p.setTextSize(s * 0.34f);
                    p.setTextAlign(Paint.Align.CENTER);
                    c.drawText("1", 0, s * 0.12f, p);
                }
                break;
            case HEART:
            case HEART_FILLED:
                if (type == HEART_FILLED) fill(p);
                else line(p);
                PATH.reset();
                PATH.moveTo(0, 0.36f * s);
                PATH.cubicTo(-0.60f * s, -0.02f * s, -0.38f * s, -0.46f * s, 0, -0.16f * s);
                PATH.cubicTo(0.38f * s, -0.46f * s, 0.60f * s, -0.02f * s, 0, 0.36f * s);
                PATH.close();
                c.drawPath(PATH, p);
                break;
            case SEARCH:
                line(p);
                c.drawCircle(-0.08f * s, -0.08f * s, 0.27f * s, p);
                c.drawLine(0.12f * s, 0.12f * s, 0.38f * s, 0.38f * s, p);
                break;
            case LIBRARY:
                line(p);
                c.drawLine(-0.36f * s, -0.26f * s, 0.36f * s, -0.26f * s, p);
                c.drawLine(-0.36f * s, 0f, 0.36f * s, 0f, p);
                c.drawLine(-0.36f * s, 0.26f * s, 0.10f * s, 0.26f * s, p);
                break;
            case NOW:
                line(p);
                c.drawCircle(0, 0, 0.40f * s, p);
                fill(p);
                PATH.reset();
                PATH.moveTo(-0.11f * s, -0.19f * s);
                PATH.lineTo(0.21f * s, 0);
                PATH.lineTo(-0.11f * s, 0.19f * s);
                PATH.close();
                c.drawPath(PATH, p);
                break;
            case SLIDERS:
                line(p);
                c.drawLine(-0.28f * s, -0.38f * s, -0.28f * s, 0.38f * s, p);
                c.drawLine(0, -0.38f * s, 0, 0.38f * s, p);
                c.drawLine(0.28f * s, -0.38f * s, 0.28f * s, 0.38f * s, p);
                fill(p);
                c.drawCircle(-0.28f * s, 0.12f * s, 0.10f * s, p);
                c.drawCircle(0, -0.16f * s, 0.10f * s, p);
                c.drawCircle(0.28f * s, 0.18f * s, 0.10f * s, p);
                break;
            case WAVE:
                line(p);
                c.drawLine(-0.36f * s, -0.08f * s, -0.36f * s, 0.08f * s, p);
                c.drawLine(-0.18f * s, -0.24f * s, -0.18f * s, 0.24f * s, p);
                c.drawLine(0, -0.38f * s, 0, 0.38f * s, p);
                c.drawLine(0.18f * s, -0.20f * s, 0.18f * s, 0.20f * s, p);
                c.drawLine(0.36f * s, -0.07f * s, 0.36f * s, 0.07f * s, p);
                break;
            case GEAR:
                line(p);
                c.drawCircle(0, 0, 0.27f * s, p);
                c.drawCircle(0, 0, 0.09f * s, p);
                for (int k = 0; k < 8; k++) {
                    double a = Math.PI / 4 * k;
                    float ca = (float) Math.cos(a);
                    float sa = (float) Math.sin(a);
                    c.drawLine(0.27f * s * ca, 0.27f * s * sa, 0.41f * s * ca, 0.41f * s * sa, p);
                }
                break;
            case DOWNLOAD:
                line(p);
                c.drawLine(0, -0.34f * s, 0, 0.12f * s, p);
                c.drawLine(-0.19f * s, -0.07f * s, 0, 0.14f * s, p);
                c.drawLine(0.19f * s, -0.07f * s, 0, 0.14f * s, p);
                PATH.reset();
                PATH.moveTo(-0.32f * s, 0.12f * s);
                PATH.lineTo(-0.32f * s, 0.34f * s);
                PATH.lineTo(0.32f * s, 0.34f * s);
                PATH.lineTo(0.32f * s, 0.12f * s);
                c.drawPath(PATH, p);
                break;
            case CHECK:
                line(p);
                c.drawCircle(0, 0, 0.36f * s, p);
                PATH.reset();
                PATH.moveTo(-0.16f * s, 0.01f * s);
                PATH.lineTo(-0.04f * s, 0.13f * s);
                PATH.lineTo(0.17f * s, -0.12f * s);
                c.drawPath(PATH, p);
                break;
            case MORE:
                fill(p);
                c.drawCircle(-0.26f * s, 0, 0.065f * s, p);
                c.drawCircle(0, 0, 0.065f * s, p);
                c.drawCircle(0.26f * s, 0, 0.065f * s, p);
                break;
            case MIC:
                line(p);
                RECT.set(-0.12f * s, -0.36f * s, 0.12f * s, 0.06f * s);
                c.drawRoundRect(RECT, 0.12f * s, 0.12f * s, p);
                RECT.set(-0.24f * s, -0.16f * s, 0.24f * s, 0.26f * s);
                c.drawArc(RECT, 20, 140, false, p);
                c.drawLine(0, 0.26f * s, 0, 0.38f * s, p);
                c.drawLine(-0.12f * s, 0.38f * s, 0.12f * s, 0.38f * s, p);
                break;
            case MIX:
                line(p);
                c.drawCircle(-0.15f * s, 0, 0.25f * s, p);
                c.drawCircle(0.15f * s, 0, 0.25f * s, p);
                break;
            case MOON: {
                line(p);
                android.graphics.Path a = new android.graphics.Path();
                a.addCircle(-0.03f * s, 0.02f * s, 0.34f * s, android.graphics.Path.Direction.CW);
                android.graphics.Path b = new android.graphics.Path();
                b.addCircle(0.16f * s, -0.12f * s, 0.30f * s, android.graphics.Path.Direction.CW);
                a.op(b, android.graphics.Path.Op.DIFFERENCE);
                c.drawPath(a, p);
                break;
            }
            case PARTY: {
                // bola de disco: esfera con cuadrícula, cuerda y una chispa
                line(p);
                c.drawLine(0, -0.40f * s, 0, -0.26f * s, p);
                c.drawCircle(0, 0.08f * s, 0.30f * s, p);
                c.drawLine(-0.30f * s, 0.08f * s, 0.30f * s, 0.08f * s, p);
                c.drawLine(-0.26f * s, -0.07f * s, 0.26f * s, -0.07f * s, p);
                c.drawLine(-0.26f * s, 0.23f * s, 0.26f * s, 0.23f * s, p);
                c.drawLine(0, -0.22f * s, 0, 0.38f * s, p);
                c.drawArc(new android.graphics.RectF(-0.14f * s, -0.22f * s, 0.14f * s, 0.38f * s),
                        0f, 360f, false, p);
                c.drawLine(0.34f * s, -0.30f * s, 0.34f * s, -0.18f * s, p);
                c.drawLine(0.28f * s, -0.24f * s, 0.40f * s, -0.24f * s, p);
                break;
            }
            case PALETTE: {
                // paleta de pintor: contorno redondo con tres manchas de color
                line(p);
                c.drawCircle(0, 0, 0.36f * s, p);
                android.graphics.Paint.Style old = p.getStyle();
                p.setStyle(android.graphics.Paint.Style.FILL);
                c.drawCircle(-0.14f * s, -0.12f * s, 0.07f * s, p);
                c.drawCircle(0.10f * s, -0.17f * s, 0.07f * s, p);
                c.drawCircle(0.22f * s, 0.02f * s, 0.07f * s, p);
                c.drawCircle(-0.16f * s, 0.12f * s, 0.07f * s, p);
                p.setStyle(old);
                break;
            }
            case CLOSE:
                line(p);
                c.drawLine(-0.24f * s, -0.24f * s, 0.24f * s, 0.24f * s, p);
                c.drawLine(0.24f * s, -0.24f * s, -0.24f * s, 0.24f * s, p);
                break;
            case QUEUE:
                line(p);
                c.drawLine(-0.36f * s, -0.22f * s, 0.36f * s, -0.22f * s, p);
                c.drawLine(-0.36f * s, 0.0f, 0.36f * s, 0.0f, p);
                c.drawLine(-0.36f * s, 0.22f * s, 0.10f * s, 0.22f * s, p);
                break;
            case PLAYLIST_ADD:
                line(p);
                c.drawLine(-0.38f * s, -0.24f * s, 0.10f * s, -0.24f * s, p);
                c.drawLine(-0.38f * s, -0.04f * s, 0.10f * s, -0.04f * s, p);
                c.drawLine(-0.38f * s, 0.16f * s, -0.06f * s, 0.16f * s, p);
                c.drawLine(0.27f * s, 0.0f, 0.27f * s, 0.34f * s, p);
                c.drawLine(0.11f * s, 0.17f * s, 0.43f * s, 0.17f * s, p);
                break;
            default:
                break;
        }
        c.restore();
    }

    private static void fill(Paint p) {
        p.setStyle(Paint.Style.FILL);
    }

    private static void line(Paint p) {
        p.setStyle(Paint.Style.STROKE);
    }

    private static void arrowHead(Canvas c, float x, float y, float s, Paint p) {
        PATH.reset();
        PATH.moveTo(x + 0.14f * s, y);
        PATH.lineTo(x - 0.02f * s, y - 0.12f * s);
        PATH.lineTo(x - 0.02f * s, y + 0.12f * s);
        PATH.close();
        c.drawPath(PATH, p);
    }
}
