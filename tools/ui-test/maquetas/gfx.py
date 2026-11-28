# Utilidades de dibujo para las maquetas de DMG Sound (PC, no Android).
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

K = 4  # píxeles por dp al dibujar (se reduce a la mitad al final: 2 px/dp)


def P(v):
    return int(round(v * K))


_fonts = {}


def font(weight, size_dp):
    key = (weight, size_dp)
    if key not in _fonts:
        path = ("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if weight == "DejaVu"
                else "/usr/share/fonts/opentype/inter/Inter-%s.otf" % weight)
        _fonts[key] = ImageFont.truetype(path, max(1, int(size_dp * K)))
    return _fonts[key]


def argb(c):
    """0xAARRGGBB → (r, g, b, a)."""
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255, (c >> 24) & 255)


def with_alpha(c, a):
    return (c & 0x00FFFFFF) | ((int(a) & 255) << 24)


def blend(c1, c2, t):
    t = max(0.0, min(1.0, t))
    a = argb(c1)
    b = argb(c2)
    r = [int(round(a[i] + (b[i] - a[i]) * t)) for i in range(4)]
    return (r[3] << 24) | (r[0] << 16) | (r[1] << 8) | r[2]


def stops_eval(t, colors, stops=None):
    """t: array 0..1 → array (..., 4) float con interpolación de colores ARGB (premultiplicada no)."""
    n = len(colors)
    if stops is None:
        stops = [i / (n - 1) for i in range(n)]
    cols = np.array([argb(c) for c in colors], dtype=np.float32)
    t = np.clip(t, 0, 1)
    out = np.zeros(t.shape + (4,), np.float32)
    for k in range(4):
        out[..., k] = np.interp(t, stops, cols[:, k])
    return out


def to_img(arr):
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGBA")


def lin_grad(w, h, x0, y0, x1, y1, colors, stops=None):
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    dx, dy = x1 - x0, y1 - y0
    L = dx * dx + dy * dy or 1
    t = ((xx - x0) * dx + (yy - y0) * dy) / L
    return to_img(stops_eval(t, colors, stops))


def rad_grad(w, h, cx, cy, rx, ry, colors, stops=None):
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    t = np.sqrt(((xx - cx) / rx) ** 2 + ((yy - cy) / ry) ** 2)
    return to_img(stops_eval(t, colors, stops))


def rr_mask(w, h, r, inset=0):
    m = Image.new("L", (w, h), 0)
    ImageDraw.Draw(m).rounded_rectangle([inset, inset, w - 1 - inset, h - 1 - inset], radius=max(0, r), fill=255)
    return m


def apply_mask(img, mask):
    a = np.array(img.getchannel("A"), np.float32) * (np.array(mask, np.float32) / 255.0)
    img = img.copy()
    img.putalpha(Image.fromarray(a.astype(np.uint8)))
    return img


class Cv:
    """Lienzo en dp con composición alfa correcta."""

    def __init__(self, wdp, hdp, bg=None):
        self.w = P(wdp)
        self.h = P(hdp)
        self.im = Image.new("RGBA", (self.w, self.h), argb(bg) if bg is not None else (0, 0, 0, 0))

    def comp(self, img, xdp=0, ydp=0, px=False):
        x = int(xdp) if px else P(xdp)
        y = int(ydp) if px else P(ydp)
        self.im.alpha_composite(img, (x, y)) if x >= 0 and y >= 0 else self._comp_neg(img, x, y)

    def _comp_neg(self, img, x, y):
        cx = max(0, -x)
        cy = max(0, -y)
        if cx >= img.size[0] or cy >= img.size[1]:
            return
        self.im.alpha_composite(img.crop((cx, cy, img.size[0], img.size[1])), (max(0, x), max(0, y)))

    def layer(self, x0, y0, x1, y1, pad=0):
        """Capa transparente que cubre el rectángulo (dp)."""
        X0, Y0 = P(x0 - pad), P(y0 - pad)
        X1, Y1 = P(x1 + pad), P(y1 + pad)
        return Image.new("RGBA", (max(1, X1 - X0), max(1, Y1 - Y0)), (0, 0, 0, 0)), X0, Y0

    def put(self, lay, X0, Y0, blur_dp=0):
        if blur_dp:
            lay = lay.filter(ImageFilter.GaussianBlur(blur_dp * K))
        self.comp(lay, X0, Y0, px=True)

    # --- formas
    def rrect(self, x0, y0, x1, y1, r, fill=None, outline=None, width=1.0, blur=0):
        pad = blur * 3 + width + 1
        lay, X0, Y0 = self.layer(x0, y0, x1, y1, pad)
        d = ImageDraw.Draw(lay)
        box = [P(x0) - X0, P(y0) - Y0, P(x1) - X0, P(y1) - Y0]
        if fill is not None:
            d.rounded_rectangle(box, radius=P(r), fill=argb(fill))
        if outline is not None:
            d.rounded_rectangle(box, radius=P(r), outline=argb(outline), width=max(1, P(width)))
        self.put(lay, X0, Y0, blur)

    def grad_rrect(self, x0, y0, x1, y1, r, colors, stops=None, vertical=True, angle=None):
        w, h = P(x1) - P(x0), P(y1) - P(y0)
        if angle is not None:
            g = lin_grad(w, h, 0, 0, w, h, colors, stops)
        elif vertical:
            g = lin_grad(w, h, 0, 0, 0, h, colors, stops)
        else:
            g = lin_grad(w, h, 0, 0, w, 0, colors, stops)
        g = apply_mask(g, rr_mask(w, h, P(r)))
        self.comp(g, P(x0), P(y0), px=True)

    def circle(self, cx, cy, r, fill=None, outline=None, width=1.0, blur=0):
        self.ellipse(cx - r, cy - r, cx + r, cy + r, fill, outline, width, blur)

    def ellipse(self, x0, y0, x1, y1, fill=None, outline=None, width=1.0, blur=0):
        pad = blur * 3 + width + 1
        lay, X0, Y0 = self.layer(x0, y0, x1, y1, pad)
        d = ImageDraw.Draw(lay)
        box = [P(x0) - X0, P(y0) - Y0, P(x1) - X0, P(y1) - Y0]
        if fill is not None:
            d.ellipse(box, fill=argb(fill))
        if outline is not None:
            d.ellipse(box, outline=argb(outline), width=max(1, P(width)))
        self.put(lay, X0, Y0, blur)

    def radial(self, cx, cy, rx, ry, colors, stops=None):
        w, h = P(2 * rx), P(2 * ry)
        g = rad_grad(w, h, w / 2, h / 2, w / 2, h / 2, colors, stops)
        self.comp(g, P(cx - rx), P(cy - ry), px=True)

    def poly(self, pts, color, width, blur=0, closed=False, fill=None):
        xs = [p[0] for p in pts]
        ys = [p[1] for p in pts]
        pad = width * 2 + blur * 3 + 2
        lay, X0, Y0 = self.layer(min(xs), min(ys), max(xs), max(ys), pad)
        d = ImageDraw.Draw(lay)
        q = [(P(x) - X0, P(y) - Y0) for x, y in pts]
        if fill is not None:
            d.polygon(q, fill=argb(fill))
        if color is not None and width > 0:
            if closed:
                q = q + [q[0]]
            d.line(q, fill=argb(color), width=max(1, P(width)), joint="curve")
            # extremos redondeados
            rr = P(width) / 2
            for (x, y) in (q[0], q[-1]):
                d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=argb(color))
        self.put(lay, X0, Y0, blur)

    def line(self, x0, y0, x1, y1, color, width, blur=0):
        self.poly([(x0, y0), (x1, y1)], color, width, blur)

    def poly_grad(self, pts, width, colors, stops, gx0, gx1):
        """Trazo con degradado horizontal (como LinearGradient en el Paint de Android)."""
        xs = [p[0] for p in pts]
        ys = [p[1] for p in pts]
        pad = width * 2 + 2
        lay, X0, Y0 = self.layer(min(xs), min(ys), max(xs), max(ys), pad)
        m = Image.new("L", lay.size, 0)
        d = ImageDraw.Draw(m)
        q = [(P(x) - X0, P(y) - Y0) for x, y in pts]
        d.line(q, fill=255, width=max(1, P(width)), joint="curve")
        rr = P(width) / 2
        for (x, y) in (q[0], q[-1]):
            d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=255)
        w, h = lay.size
        g = lin_grad(w, h, P(gx0) - X0, 0, P(gx1) - X0, 0, colors, stops)
        self.put(apply_mask(g, m), X0, Y0)

    def text(self, x, y, s, size, color, weight="Regular", anchor="ls", spacing=0):
        f = font(weight, size)
        tw = f.getlength(s) / K + size
        lay, X0, Y0 = self.layer(x - tw, y - size * 2, x + tw, y + size * 1.2)
        d = ImageDraw.Draw(lay)
        d.text((P(x) - X0, P(y) - Y0), s, font=f, fill=argb(color), anchor=anchor)
        self.put(lay, X0, Y0)

    def ellip(self, s, size, weight, maxw):
        if self.text_w(s, size, weight) <= maxw:
            return s
        while s and self.text_w(s + "…", size, weight) > maxw:
            s = s[:-1]
        return s.rstrip() + "…"

    def text_w(self, s, size, weight="Regular"):
        return font(weight, size).getlength(s) / K


def downscale(img, f=2):
    return img.resize((img.size[0] // f, img.size[1] // f), Image.LANCZOS)
