package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Skins del reproductor principal (pantalla «Suena», barra de navegación y mini reproductor de la
 * app). Inspiradas en interfaces oscuras de vidrio: negro profundo con luz cenital, bordes finos,
 * iconos de línea y un único acento luminoso. «Clásico» conserva el aspecto anterior (colores del tema).
 */
final class PlayerSkin {

    final String name;
    final String hint;
    /** Color de acento de la interfaz (pestaña activa, botón, activos). 0 = el del tema (Clásico). */
    private final int accent;
    /** Color de la regla de tiempo y de la línea del mini (puede ser distinto del acento). */
    private final int ruler;
    /** Posición horizontal de la luz (0..1). */
    final float spotX;
    final int bgTop;
    final int bgBottom;
    /** Luz cenital (arriba al centro). */
    final int spot;
    final int panelFill;
    final int panelEdge;
    final boolean classic;

    private PlayerSkin(String name, String hint, int accent, int bgTop, int bgBottom, int spot,
                       int panelFill, int panelEdge, boolean classic) {
        this(name, hint, accent, accent, 0.62f, bgTop, bgBottom, spot, panelFill, panelEdge, classic);
    }

    private PlayerSkin(String name, String hint, int accent, int ruler, float spotX, int bgTop, int bgBottom,
                       int spot, int panelFill, int panelEdge, boolean classic) {
        this.name = name;
        this.hint = hint;
        this.accent = accent;
        this.ruler = ruler;
        this.spotX = spotX;
        this.bgTop = bgTop;
        this.bgBottom = bgBottom;
        this.spot = spot;
        this.panelFill = panelFill;
        this.panelEdge = panelEdge;
        this.classic = classic;
    }

    /**
     * v9.4: una sola apariencia, minimalista (se quitaron las skins a elegir). Negro, violeta solo en
     * lo activo y la regla ámbar. Las demás quedaron fuera a pedido: se veían recargadas.
     */
    static final PlayerSkin[] ALL = {
            new PlayerSkin("Grafito", "Negro minimalista, violeta en lo activo y regla ámbar",
                    0xFFB64BFF, 0xFFF5C542, 0.82f, 0xFF0B0B0C, 0xFF000000, 0x1AFFFFFF, 0xF2141416, 0x1FFFFFFF, false),
    };

    private static SharedPreferences prefs;
    private static int index;
    /** Cambia cada vez que se elige otra skin (las vistas comparan para repintarse). */
    static volatile int version;

    static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("dmg_pskin", Context.MODE_PRIVATE);
        // se guarda por nombre: agregar skins no cambia la elegida. Por defecto, Grafito.
        index = indexOf(prefs.getString("n", ALL[0].name));
    }

    static int indexOf(String name) {
        for (int i = 0; i < ALL.length; i++) if (ALL[i].name.equals(name)) return i;
        return 0;
    }

    static PlayerSkin current() {
        return ALL[index];
    }

    static int index() {
        return index;
    }

    static void select(int i) {
        index = Math.max(0, Math.min(ALL.length - 1, i));
        version++;
        if (prefs != null) prefs.edit().putString("n", ALL[index].name).apply();
    }

    static int next() {
        select((index + 1) % ALL.length);
        return index;
    }

    /**
     * Acento de la interfaz. En modo arcoíris es el de la skin; si elegiste «Un color» o «Del álbum»,
     * manda tu elección (pestaña activa, anillos y botón la siguen). La regla usa {@link #ruler()}.
     */
    int accent() {
        return classic || Theme.mode != Theme.MODE_RAINBOW ? Theme.accent() : accent;
    }

    /**
     * Color de la línea de avance (el mini de la app). Ámbar por defecto, pero si en Ajustes › Color
     * elegiste «Un color» o «Del álbum», manda tu color, para que todo combine.
     */
    int ruler() {
        return classic || Theme.mode != Theme.MODE_RAINBOW ? Theme.accent() : ruler;
    }

    // ------------------------------------------------------------------ dibujables

    /** Fondo de la pantalla «Suena»: degradado vertical y luz cenital suave. */
    Drawable backdrop() {
        final PlayerSkin s = this;
        return new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private int w = -1;
            private int h = -1;
            private Shader g;
            private Shader spotShader;

            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                if (b.width() != w || b.height() != h) {
                    w = b.width();
                    h = b.height();
                    g = new LinearGradient(0, 0, 0, h, s.bgTop, s.bgBottom, Shader.TileMode.CLAMP);
                    spotShader = new RadialGradient(w * s.spotX, -h * 0.05f, Math.max(w, h) * 0.75f,
                            new int[]{s.spot, Ui.withAlpha(s.spot, (s.spot >>> 24) / 3), 0},
                            new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
                }
                p.setShader(g);
                c.drawRect(b, p);
                p.setShader(spotShader);
                c.drawRect(b, p);
            }

            @Override
            public void setAlpha(int a) {
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.OPAQUE;
            }
        };
    }

    /** Miniatura para Ajustes: el fondo de la skin con la regla y su perilla. */
    Drawable preview(final boolean selected) {
        final PlayerSkin s = this;
        final Drawable bd = classic ? null : backdrop();
        return new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF r = new RectF();
            private final android.graphics.Path path = new android.graphics.Path();

            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float rad = Ui.dp(16);
                r.set(b);
                int save = c.save();
                path.reset();
                path.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
                c.clipPath(path);
                if (bd != null) {
                    bd.setBounds(b);
                    bd.draw(c);
                } else {
                    int[] pv = PlayerTheme.PREVIEW[PlayerTheme.id()];
                    p.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, pv, null, Shader.TileMode.CLAMP));
                    c.drawRect(b, p);
                    p.setShader(null);
                }
                int a = s.accent();
                int ru = s.ruler();
                float cy = b.top + b.height() * 0.68f;
                float cx = b.exactCenterX();
                float depth = Ui.dp(5);
                float sigma = b.width() * 0.12f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dp(1.6f));
                p.setStrokeCap(Paint.Cap.ROUND);
                path.reset();
                for (int x = b.left + Ui.dp(8); x <= b.right - Ui.dp(8); x += 2) {
                    float y = cy + SeekMath.dip(x, cx, depth, sigma);
                    if (x == b.left + Ui.dp(8)) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                p.setColor(ru);
                c.drawPath(path, p);
                p.setStrokeWidth(Ui.dp(1));
                for (int k = -4; k <= 4; k++) {
                    float x = cx + k * b.width() * 0.1f;
                    float y = cy + SeekMath.dip(x, cx, depth, sigma);
                    p.setColor(Ui.withAlpha(ru, k == 0 ? 0 : 0x88));
                    c.drawLine(x, y + Ui.dp(4), x, y + Ui.dp(k % 2 == 0 ? 9 : 6), p);
                }
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.withAlpha(ru, 0x33));
                c.drawCircle(cx, cy + depth - Ui.dp(6), Ui.dp(11), p);
                p.setColor(0xFF1E1E23);
                c.drawCircle(cx, cy + depth - Ui.dp(6), Ui.dp(7), p);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(a);
                c.drawCircle(cx, cy + depth - Ui.dp(6), Ui.dp(7), p);
                c.restoreToCount(save);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dp(selected ? 2.5f : 1f));
                p.setColor(selected ? a : 0x33FFFFFF);
                r.inset(p.getStrokeWidth() / 2, p.getStrokeWidth() / 2);
                c.drawRoundRect(r, rad, rad, p);
            }

            @Override
            public void setAlpha(int al) {
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /** Panel de vidrio oscuro: relleno translúcido, borde fino y brillo de 1 px arriba. */
    Drawable panel(final float radiusDp) {
        final PlayerSkin s = this;
        return new Drawable() {
            private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF r = new RectF();
            private int lastH = -1;

            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float rad = Ui.dp(radiusDp);
                r.set(b);
                fill.setColor(s.panelFill);
                c.drawRoundRect(r, rad, rad, fill);
                if (b.height() != lastH) {
                    lastH = b.height();
                    sheen.setShader(new LinearGradient(0, b.top, 0, b.top + Ui.dp(28),
                            0x14FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                }
                c.drawRoundRect(r, rad, rad, sheen);
                edge.setStyle(Paint.Style.STROKE);
                edge.setStrokeWidth(Math.max(1f, Ui.dp(0.8f)));
                edge.setColor(s.panelEdge);
                r.inset(edge.getStrokeWidth() / 2, edge.getStrokeWidth() / 2);
                c.drawRoundRect(r, rad, rad, edge);
            }

            @Override
            public void setAlpha(int a) {
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /**
     * Botón tipo perilla, como el icono activo de la barra lateral de referencia: círculo grafito con
     * relieve, anillo que pasa del acento (abajo a la izquierda) a gris y halo suave del acento.
     */
    Drawable knob() {
        final int a = accent();
        return new Drawable() {
            private final Ring ring = new Ring();

            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float rad = Math.min(b.width(), b.height()) / 2f;
                ring.draw(c, b.exactCenterX(), b.exactCenterY(), rad * 0.78f, a, true);
            }

            @Override
            public void setAlpha(int al) {
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /** Píldora de vidrio esmerilado (chips como «Stress Relief» de la referencia). */
    static Drawable frost(final float radiusDp) {
        return new Drawable() {
            private final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint e = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF r = new RectF();
            private int h = -1;
            private int w = -1;
            private int ver = -1;

            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                if (b.height() != h || b.width() != w || ver != Tint.version) {
                    h = b.height();
                    w = b.width();
                    ver = Tint.version;
                    f.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x33FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP));
                    e.setStyle(Paint.Style.STROKE);
                    e.setStrokeWidth(Math.max(1f, Ui.dp(1)));
                    e.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x80FFFFFF, 0x26FFFFFF, Shader.TileMode.CLAMP));
                    // tinte del tema: un velo de color y el borde de colores
                    t.setShader(Tint.across(b.left, b.right, 0x33));
                }
                r.set(b);
                float rad = Math.min(Ui.dp(radiusDp), r.height() / 2f);
                c.drawRoundRect(r, rad, rad, f);
                t.setStyle(Paint.Style.FILL);
                c.drawRoundRect(r, rad, rad, t);
                r.inset(e.getStrokeWidth() / 2f, e.getStrokeWidth() / 2f);
                c.drawRoundRect(r, rad, rad, e);
                t.setStyle(Paint.Style.STROKE);
                t.setStrokeWidth(e.getStrokeWidth());
                c.drawRoundRect(r, rad, rad, t);
            }

            @Override
            public void setAlpha(int al) {
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /**
     * Grupo de controles de la referencia: cápsula de vidrio oscuro con tres círculos unidos, los de
     * los lados de vidrio y el del centro blanco liso (reproducir). Los centros se calculan del ancho:
     * lado = alto − 2·pad, centro = lado + 8 dp.
     */
    static Drawable cluster() {
        return new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint e = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF r = new RectF();

            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float pad = Ui.dp(6);
                r.set(b);
                float rad = r.height() / 2f;
                p.setShader(null);
                p.setColor(0x1A000000);
                c.drawRoundRect(r, rad, rad, p);
                p.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x26FFFFFF, 0x0DFFFFFF, Shader.TileMode.CLAMP));
                c.drawRoundRect(r, rad, rad, p);
                e.setStyle(Paint.Style.STROKE);
                e.setStrokeWidth(Math.max(1f, Ui.dp(1)));
                e.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x4DFFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP));
                c.drawRoundRect(r, rad, rad, e);
                // un velo con los colores del tema sobre el vidrio
                p.setShader(Tint.across(b.left, b.right, 0x26));
                c.drawRoundRect(r, rad, rad, p);
                float cy = b.exactCenterY();
                float side = (b.height() - 2 * pad) / 2f;
                float lx = b.left + pad + side;
                float rx = b.right - pad - side;
                for (float x : new float[]{lx, rx}) {
                    p.setShader(new LinearGradient(0, cy - side, 0, cy + side, 0x38FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP));
                    c.drawCircle(x, cy, side, p);
                    p.setShader(null);
                    p.setColor(Ui.withAlpha(Tint.at(x < b.exactCenterX() ? 0.15f : 0.85f), 0x26));
                    c.drawCircle(x, cy, side, p);
                    c.drawCircle(x, cy, side, e);
                }
                // el centro lo dibuja el botón con el haz de luz (PlayBeam): aquí solo su sombra
                p.setShader(new RadialGradient(b.exactCenterX(), cy + Ui.dp(3), side + Ui.dp(12),
                        new int[]{0x55000000, 0}, new float[]{0.72f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(b.exactCenterX(), cy + Ui.dp(3), side + Ui.dp(12), p);
                p.setShader(null);
                e.setShader(null);
            }

            @Override
            public void setAlpha(int al) {
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /** Círculo liso de un color (botón de reproducir minimalista). */
    static Drawable solid(final int color) {
        return new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                p.setColor(color);
                c.drawCircle(b.exactCenterX(), b.exactCenterY(), Math.min(b.width(), b.height()) / 2f * 0.8f, p);
            }

            @Override
            public void setAlpha(int al) {
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /** Círculo activo con anillo degradado (perilla, herramientas activas, pestañas). Cachea sus shaders. */
    static final class Ring {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Matrix m = new android.graphics.Matrix();
        private float kx = Float.NaN;
        private float ky;
        private float kr;
        private int ka;
        private Shader halo;
        private Shader body;
        private Shader edge;

        void draw(Canvas c, float cx, float cy, float r, int a, boolean withHalo) {
            if (cx != kx || cy != ky || r != kr || a != ka) {
                kx = cx;
                ky = cy;
                kr = r;
                ka = a;
                halo = new RadialGradient(cx, cy, r * 1.32f, new int[]{Ui.withAlpha(a, 0x48), Ui.withAlpha(a, 0x12), 0},
                        new float[]{0.7f, 0.86f, 1f}, Shader.TileMode.CLAMP);
                body = new LinearGradient(0, cy - r, 0, cy + r, 0xFF2A2A30, 0xFF121215, Shader.TileMode.CLAMP);
                android.graphics.SweepGradient sw = new android.graphics.SweepGradient(cx, cy,
                        new int[]{a, Ui.withAlpha(a, 0x66), 0x2EFFFFFF, 0x2EFFFFFF, Ui.withAlpha(a, 0x66), a},
                        new float[]{0f, 0.18f, 0.36f, 0.64f, 0.82f, 1f});
                // el tramo del acento queda abajo a la izquierda (135°)
                m.setRotate(135f, cx, cy);
                sw.setLocalMatrix(m);
                edge = sw;
            }
            p.setStyle(Paint.Style.FILL);
            if (withHalo) {
                p.setShader(halo);
                c.drawCircle(cx, cy, r * 1.32f, p);
            }
            p.setShader(body);
            c.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, Ui.dp(1.3f)));
            p.setShader(edge);
            c.drawCircle(cx, cy, r, p);
            p.setShader(null);
        }
    }

    /**
     * Píldora activa de la referencia: violeta intenso a la izquierda que se apaga hacia la derecha,
     * con borde degradado. Se usa en la pestaña activa y en el chip «DMG Sound ON».
     */
    static void drawActivePill(Canvas c, RectF r, int a, Paint fill, Paint edge) {
        float rad = r.height() / 2f;
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(new LinearGradient(r.left, 0, r.right, 0,
                new int[]{Ui.withAlpha(a, 0x9C), Ui.withAlpha(a, 0x38), Ui.withAlpha(a, 0x0C)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, fill);
        // brillo interior a la izquierda
        fill.setShader(new RadialGradient(r.left + rad * 0.9f, r.centerY(), r.height() * 1.1f,
                new int[]{Ui.withAlpha(a, 0x55), 0}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, fill);
        fill.setShader(null);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, Ui.dp(1f)));
        edge.setShader(new LinearGradient(r.left, 0, r.right, 0,
                new int[]{Ui.withAlpha(a, 0xE6), 0x26FFFFFF, 0x14FFFFFF}, new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, edge);
        edge.setShader(null);
    }

    /** Marca vertical del acento con brillo (la rayita a la izquierda del elemento activo). */
    static void drawMark(Canvas c, float x, float cy, float h, int a, Paint p) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, cy, h, new int[]{Ui.withAlpha(a, 0x66), 0}, null, Shader.TileMode.CLAMP));
        c.drawCircle(x, cy, h, p);
        p.setShader(null);
        p.setColor(a);
        float w = Ui.dp(3);
        c.drawRoundRect(x - w / 2f, cy - h / 2f, x + w / 2f, cy + h / 2f, w / 2f, w / 2f, p);
    }

    /** Chip minimalista: solo un borde fino (más visible encendido) y un puntito del acento si está activo. */
    Drawable chip(final boolean on) {
        final int a = accent();
        return new Drawable() {
            private final Paint e = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF r = new RectF();

            @Override
            public void draw(Canvas c) {
                r.set(getBounds());
                r.inset(Ui.dp(0.5f), Ui.dp(0.5f));
                e.setStyle(Paint.Style.STROKE);
                e.setStrokeWidth(Math.max(1f, Ui.dp(1f)));
                e.setColor(on ? 0x4DFFFFFF : 0x1FFFFFFF);
                c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, e);
                if (on) {
                    e.setStyle(Paint.Style.FILL);
                    e.setColor(a);
                    c.drawCircle(r.left + Ui.dp(10), r.centerY(), Ui.dp(2.5f), e);
                }
            }

            @Override
            public void setAlpha(int al) {
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /**
     * Riel de herramientas (la barra lateral contraída de la referencia, en horizontal): cápsula más
     * oscura con borde fino y separadores entre grupos (fracciones del ancho).
     */
    Drawable rail(final float... groups) {
        return new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF r = new RectF();

            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                r.set(b);
                float rad = r.height() / 2f;
                p.setStyle(Paint.Style.FILL);
                p.setShader(null);
                p.setColor(0x40000000);
                c.drawRoundRect(r, rad, rad, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1f, Ui.dp(0.8f)));
                p.setColor(0x1CFFFFFF);
                r.inset(p.getStrokeWidth() / 2f, p.getStrokeWidth() / 2f);
                c.drawRoundRect(r, rad, rad, p);
                p.setStrokeWidth(Math.max(1f, Ui.dp(1f)));
                p.setColor(0x1AFFFFFF);
                for (float g : groups) {
                    float x = b.left + b.width() * g;
                    c.drawLine(x, b.top + b.height() * 0.28f, x, b.bottom - b.height() * 0.28f, p);
                }
            }

            @Override
            public void setAlpha(int al) {
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /** Separador horizontal fino que se desvanece en los extremos. */
    static Drawable separator() {
        return new Drawable() {
            private final Paint p = new Paint();
            private int w = -1;

            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                if (b.width() != w) {
                    w = b.width();
                    p.setShader(new LinearGradient(b.left, 0, b.right, 0,
                            new int[]{0x00FFFFFF, 0x1FFFFFFF, 0x1FFFFFFF, 0x00FFFFFF},
                            new float[]{0f, 0.18f, 0.82f, 1f}, Shader.TileMode.CLAMP));
                }
                c.drawRect(b.left, b.exactCenterY() - 0.5f, b.right, b.exactCenterY() + 0.5f, p);
            }

            @Override
            public void setAlpha(int al) {
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }
}
