# Maqueta v9.7: los colores de Ajustes › Color tiñen todo el vidrio, y el hueco del ecualizador es
# exactamente la cápsula + la burbuja (quedan alineadas con las barras). Maqueta en PC, no captura.
import math, sys
import numpy as np
from PIL import Image, ImageDraw
from gfx import Cv, P, K, with_alpha, blend, lin_grad, rad_grad, rr_mask, apply_mask, stops_eval, to_img, downscale
from screens import SW, SH, WHITE, MUTED, album, ARTS, status_bar, gesture_bar, fmt
import icons
from v95 import rim_of, orb, cluster as _cluster
from v96 import theme_backdrop, ring

RAINBOW = [0xFFFF375F, 0xFFFF9F0A, 0xFFFFD60A, 0xFF30D158, 0xFF40C8E0, 0xFF5E5CE6, 0xFFBF5AF2]
TC = list(RAINBOW)


def tcolors():
    return TC if len(TC) > 1 else TC * 2


def tint_at(f):
    c = tcolors()
    f = max(0.0, min(1.0, f))
    p = f * len(c)
    i = min(int(p), len(c) - 1)
    return blend(c[i], c[(i + 1) % len(c)], p - i)


def _grad(w, h, x0, x1, alpha):
    cols = [with_alpha(c, alpha) for c in tcolors()]
    cols.append(cols[0])
    return lin_grad(w, h, x0, 0, x1, 0, cols)


def tint_fill(cv, x0, y0, x1, y1, r, alpha, gx0=None, gx1=None):
    W, H = P(x1) - P(x0), P(y1) - P(y0)
    if W <= 0 or H <= 0:
        return
    g = _grad(W, H, P(gx0 if gx0 is not None else x0) - P(x0), P(gx1 if gx1 is not None else x1) - P(x0), alpha)
    cv.comp(apply_mask(g, rr_mask(W, H, P(r))), P(x0), P(y0), px=True)


def tint_edge(cv, x0, y0, x1, y1, r, alpha, width=1, gx0=None, gx1=None):
    W, H = P(x1) - P(x0), P(y1) - P(y0)
    if W <= 0 or H <= 0:
        return
    g = _grad(W, H, P(gx0 if gx0 is not None else x0) - P(x0), P(gx1 if gx1 is not None else x1) - P(x0), alpha)
    m = Image.new("L", (W, H), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, W - 1, H - 1], radius=P(r), outline=255, width=max(1, P(width)))
    cv.comp(apply_mask(g, m), P(x0), P(y0), px=True)


def frost(cv, x0, y0, x1, y1, r):
    cv.grad_rrect(x0, y0, x1, y1, r, [0x33FFFFFF, 0x14FFFFFF])
    tint_fill(cv, x0, y0, x1, y1, r, 0x33)
    W, H = P(x1) - P(x0), P(y1) - P(y0)
    e = lin_grad(W, H, 0, 0, 0, H, [0x80FFFFFF, 0x26FFFFFF])
    em = Image.new("L", (W, H), 0)
    ImageDraw.Draw(em).rounded_rectangle([0, 0, W - 1, H - 1], radius=P(r), outline=255, width=max(1, P(1)))
    cv.comp(apply_mask(e, em), P(x0), P(y0), px=True)
    tint_edge(cv, x0, y0, x1, y1, r, 0x33)


def glass_pill(cv, x0, y0, w, label, frac, value_text, dots=7):
    h, p = 56, 4
    rx0, ry0, rx1, ry1 = x0 + p, y0 + p, x0 + w - p, y0 + h - p
    rad = (ry1 - ry0) / 2
    cv.grad_rrect(rx0, ry0, rx1, ry1, rad, [0x2EFFFFFF, 0x12FFFFFF])
    W, H = P(rx1) - P(rx0), P(ry1) - P(ry0)

    def edge(x1v, cols):
        Wd = P(x1v) - P(rx0)
        e = lin_grad(Wd, H, 0, 0, 0, H, cols)
        em = Image.new("L", (Wd, H), 0)
        ImageDraw.Draw(em).rounded_rectangle([0, 0, Wd - 1, H - 1], radius=P(rad), outline=255, width=max(1, P(1)))
        cv.comp(apply_mask(e, em), P(rx0), P(ry0), px=True)

    edge(rx1, [0x59FFFFFF, 0x14FFFFFF])
    maxv = max(cv.text_w(v, 16, "Regular") for v in (["100"] if dots == 7 else ["PURE", "HI-FI", "POWER"]))
    left = rx0 + 16 + cv.text_w(label, 16, "Regular") + 14
    right = rx1 - 16 - maxv - 14
    cx = left + (right - left) * frac
    if frac > 0:
        fr = min(rx1, rx1 if frac >= 1 else max(rx0 + (ry1 - ry0), cx + 14))
        cv.grad_rrect(rx0, ry0, fr, ry1, rad, [0x66FFFFFF, 0x2EFFFFFF])
        tint_fill(cv, rx0, ry0, fr, ry1, rad, 0x4D, gx0=x0, gx1=x0 + w)
        edge(fr, [0xB3FFFFFF, 0x33FFFFFF])
        tint_edge(cv, rx0, ry0, fr, ry1, rad, 0xCC, gx0=x0, gx1=x0 + w)
    cy = y0 + h / 2
    lx = left + (right - left) * 0.06
    rxx = left + (right - left) * 0.94
    for i in range(dots):
        x = lx + (rxx - lx) * i / (dots - 1)
        if abs(x - cx) < 8:
            continue
        cv.circle(x, cy, 1.8, fill=0x59FFFFFF)
    cv.rrect(cx - 1, cy - 9, cx + 1, cy + 9, 1, fill=blend(tint_at(frac), 0xFFFFFFFF, 0.45))
    cv.text(rx0 + 16, cy + 5.6, label, 16, WHITE, "Regular")
    cv.text(rx1 - 16, cy + 5.6, value_text, 16, WHITE, "Regular", anchor="rs")


def cluster(cv, x0, y0):
    w, h = 200, 72
    r = h / 2
    cv.rrect(x0, y0, x0 + w, y0 + h, r, fill=0x1A000000)
    cv.grad_rrect(x0, y0, x0 + w, y0 + h, r, [0x26FFFFFF, 0x0DFFFFFF])
    tint_fill(cv, x0, y0, x0 + w, y0 + h, r, 0x26)
    cv.rrect(x0, y0, x0 + w, y0 + h, r, outline=0x33FFFFFF, width=1)
    cy = y0 + h / 2
    side = (h - 12) / 2
    for k, x in enumerate((x0 + 6 + side, x0 + w - 6 - side)):
        W = P(2 * side)
        g = lin_grad(W, W, 0, 0, 0, W, [0x38FFFFFF, 0x14FFFFFF])
        m = Image.new("L", (W, W), 0)
        ImageDraw.Draw(m).ellipse([0, 0, W - 1, W - 1], fill=255)
        cv.comp(apply_mask(g, m), P(x - side), P(cy - side), px=True)
        cv.circle(x, cy, side, fill=with_alpha(tint_at(0.15 if k == 0 else 0.85), 0x26))
        cv.circle(x, cy, side, outline=0x40FFFFFF, width=1)
    cv.circle(x0 + w / 2, cy + 3, side + 10, fill=0x40000000, blur=4)
    cv.circle(x0 + w / 2, cy, side + 4, fill=0xFFFFFFFF)
    cv.circle(x0 + w / 2, cy, side + 6, outline=with_alpha(TC[0], 0xCC), width=2)
    icons.draw(cv, "prev", x0 + 6 + side, cy, 19, WHITE)
    icons.draw(cv, "next", x0 + w - 6 - side, cy, 19, WHITE)
    icons.draw(cv, "pause", x0 + w / 2, cy, 23, 0xFF0A0A0B)


def knob(cv, x, y, rad, kc):
    cv.radial(x, y + 5, rad * 1.25, rad * 1.25, [0x66000000, 0x66000000, 0x00000000], [0, 0.7, 1])
    D = P(2 * rad)
    yy, xx = np.mgrid[0:D, 0:D].astype(np.float32)
    c0 = D / 2
    d = np.sqrt((xx - (c0 - rad * 0.2 * K)) ** 2 + (yy - (c0 - rad * 0.35 * K)) ** 2) / (rad * 1.2 * K)
    body = stops_eval(d, [0x4DFFFFFF, 0x1AFFFFFF, 0x2EFFFFFF], [0, 0.65, 1])
    dd = np.sqrt((xx - c0) ** 2 + (yy - c0) ** 2)
    body[..., 3] *= np.clip(c0 - dd, 0, 1)
    cv.comp(to_img(body), P(x - rad), P(y - rad), px=True)
    cv.radial(x, y, rad * 0.9, rad * 0.9, [with_alpha(kc, 0x59), with_alpha(kc, 0x1A), 0x00FFFFFF], [0, 0.6, 1])
    W = P(2 * rad + 4)
    yy, xx = np.mgrid[0:W, 0:W].astype(np.float32)
    c0 = W / 2
    ang = (np.degrees(np.arctan2(yy - c0, xx - c0)) - 45) % 360 / 360
    col = stops_eval(ang, [0xE6FFFFFF, 0x33FFFFFF, 0xE6FFFFFF, 0x33FFFFFF, 0xE6FFFFFF], [0, 0.25, 0.5, 0.75, 1])
    dist = np.sqrt((xx - c0) ** 2 + (yy - c0) ** 2)
    col[..., 3] *= np.clip(1 - np.abs(dist - P(rad - 0.7)) / (P(1.4) / 2), 0, 1)
    cv.comp(to_img(col), P(x - rad - 2), P(y - rad - 2), px=True)
    cv.circle(x, y, rad + 1.6, outline=with_alpha(kc, 0x99), width=1.6)
    pts = [(x + (rad - 4.5) * math.cos(math.radians(t)), y + (rad - 4.5) * math.sin(math.radians(t))) for t in np.linspace(15, 85, 20)]
    cv.poly(pts, 0x4DFFFFFF, 3)


def eq_bars(cv, y_base, h_max, seed=4, hole=None):
    """Barras del ecualizador del fondo, recortadas por el hueco (cápsula + burbuja)."""
    rng = np.random.default_rng(seed)
    n = 24
    slot = SW / n
    bw = slot * 0.46
    lv = np.clip(np.convolve(rng.uniform(0.15, 0.95, n), np.ones(3) / 3, "same"), 0.1, 1)
    lay = Cv(SW, y_base)
    for i in range(n):
        bh = 3 + lv[i] ** 2 * (h_max - 3)
        cx = slot * (i + 0.5)
        lay.rrect(cx - bw / 2, y_base - bh, cx + bw / 2, y_base, bw / 2, fill=with_alpha(tint_at(i / (n - 1)), 0x5A))
    if hole:
        x0, y0, x1, y1, r, kx, ky, kr = hole
        m = Image.new("L", (lay.w, lay.h), 255)
        d = ImageDraw.Draw(m)
        d.rounded_rectangle([P(x0), P(y0), P(x1), P(y1)], radius=P(r), fill=0)
        if kr:
            d.ellipse([P(kx - kr), P(ky - kr), P(kx + kr), P(ky + kr)], fill=0)
        lay.im = apply_mask(lay.im, m)
    cv.comp(lay.im, 0, 0, px=True)


def nav(cv, selected=1, y0=None, draw_bars=True, bar_base=None):
    w = min(SW - 20, 360)
    vx = (SW - w) / 2
    h = 88
    y0 = y0 if y0 is not None else SH - 24 - 4 - h
    cy = y0 + h / 2
    labels = ["Buscar", "Música", "Sonido"]
    ics = ["search", "library", "sliders"]
    base = 58
    widths = [base + (6 + cv.text_w(l, 16, "Regular") + 22) * (1.0 if i == selected else 0.0) for i, l in enumerate(labels)]
    xs = []
    x = vx + (w - sum(widths)) / 2
    for wi in widths:
        xs.append(x)
        x += wi
    left = max(vx + 11, xs[0] - 8)
    right = min(vx + w - 11, xs[-1] + widths[-1] + 8)
    capH = 54
    r = capH / 2
    kx = xs[selected] + base / 2
    kr = 32
    if draw_bars:
        eq_bars(cv, bar_base or (SH - 6), SH * 0.34,
                hole=(left, cy - r, right, cy + r, r, kx, cy, kr))
    cv.rrect(left, cy - r + 3, right, cy + r + 3, r, fill=0x33000000, blur=3)
    cv.rrect(left, cy - r, right, cy + r, r, fill=0x26000000)
    cv.grad_rrect(left, cy - r, right, cy + r, r, [0x33FFFFFF, 0x12FFFFFF])
    W, H = P(right) - P(left), P(2 * r)
    e = lin_grad(W, H, 0, 0, 0, H, [0x73FFFFFF, 0x14FFFFFF])
    em = Image.new("L", (W, H), 0)
    ImageDraw.Draw(em).rounded_rectangle([0, 0, W - 1, H - 1], radius=P(r), outline=255, width=max(1, P(1)))
    cv.comp(apply_mask(e, em), P(left), P(cy - r), px=True)
    tint_fill(cv, left, cy - r, right, cy + r, r, 0x2E)
    tint_edge(cv, left, cy - r, right, cy + r, r, 0xA6)
    kc = tint_at((kx - left) / (right - left))
    knob(cv, kx, cy, kr, kc)
    for i in range(3):
        on = i == selected
        ix = xs[i] + base / 2
        tc = blend(0xFFFFFFFF, tint_at((ix - left) / (right - left)), 0.55)
        col = tc if on else 0x99FFFFFF
        icons.draw(cv, ics[i], ix, cy, 22, col, 1.9)
        if on:
            cv.text(xs[i] + base + 4, cy + 5.8, labels[i], 16, with_alpha(tc, 0xF2), "Regular")


def screen(art=0, pos=46, dur=185, vol=100, mode=1, selected=-1,
           title="A la niña que fui", artist="Artista de ejemplo", active=("shuffle",)):
    cv = Cv(SW, SH, bg=0xFF000000)
    theme_backdrop(cv, art)
    status_bar(cv)
    px0, px1 = 16, SW - 16
    nav_top = SH - 24 - 4 - 88
    panel_h = 8 + 40 + 10 + 36 + 4 + 20 + 16 + 56 + 8 + 56 + 18 + 72 + 14 + 42 + 18 + 4
    p_top = nav_top - 2 - 6 - panel_h
    sh = p_top - 40
    D = min(sh * 0.70, (SW - 32) * 0.54)
    scy = 40 + sh / 2 - 12
    for k, d in enumerate((-1, 1)):
        orb(cv, SW / 2 + d * 0.80 * D, scy, D / 2 * 0.70, (art + d) % len(ARTS), alpha=0.70, label=["Luna", "Con la misma"][k])
    orb(cv, SW / 2, scy, D / 2, art)
    frac = pos / dur
    # anillo: blanco + los colores del tema por encima
    rr = D / 2 + 12
    cv.circle(SW / 2, scy, rr, outline=0x40FFFFFF, width=2)
    pts = [(SW / 2 + rr * math.cos(math.radians(-90 + 360 * frac * i / 80)), scy + rr * math.sin(math.radians(-90 + 360 * frac * i / 80))) for i in range(81)]
    cv.poly(pts, 0xF2FFFFFF, 2)
    for i in range(80):
        f0, f1 = i / 80, (i + 1) / 80
        p0 = (SW / 2 + rr * math.cos(math.radians(-90 + 360 * frac * f0)), scy + rr * math.sin(math.radians(-90 + 360 * frac * f0)))
        p1 = (SW / 2 + rr * math.cos(math.radians(-90 + 360 * frac * f1)), scy + rr * math.sin(math.radians(-90 + 360 * frac * f1)))
        cv.poly([p0, p1], with_alpha(tint_at(frac * f0), 0xCC), 2)
    a = math.radians(-90 + 360 * frac)
    bx, by = SW / 2 + math.cos(a) * rr, scy + math.sin(a) * rr
    tint = blend(rim_of(ARTS[art]), tint_at(frac), 0.5)
    e = 0.7
    cv.radial(bx, by, 25, 25, [with_alpha(blend(tint, 0xFFFFFFFF, 0.7), 220), with_alpha(tint, 0xAA), with_alpha(tint, 0x2A), with_alpha(tint, 0)], [0, 0.16, 0.5, 1])
    cv.circle(bx, by, 5.5, fill=blend(tint, 0xFFFFFFFF, 0.85))
    cv.text(SW / 2, scy + rr + 24, "%s  ·  %s" % (fmt(pos), fmt(dur)), 13, 0xD9FFFFFF, "Regular", anchor="ms")
    y = p_top + 8
    x0 = px0 + 4
    lw = px1 - px0 - 4
    chip = "DMG Sound"
    cwid = cv.text_w(chip, 13, "Regular") + 28
    frost(cv, x0, y + 5, x0 + cwid, y + 35, 15)
    cv.text(x0 + cwid / 2, y + 24.5, chip, 13, WHITE, "Regular", anchor="ms")
    icons.draw(cv, "heart", x0 + lw - 24, y + 20, 19, MUTED, 1.7)
    y += 50
    cv.text(x0 + 2, y + 28, title, 30, WHITE, "Light")
    y += 40
    cv.text(x0 + 2, y + 15, artist, 15, 0x99FFFFFF, "Regular")
    y += 36
    glass_pill(cv, x0, y, lw, "Volumen", vol / 100, str(vol))
    y += 64
    glass_pill(cv, x0, y, lw, "Sonido", mode / 2, ["PURE", "HI-FI", "POWER"][mode], dots=6)
    y += 74
    cluster(cv, x0 + (lw - 200) / 2, y)
    y += 86
    names_t = ["shuffle", "repeat", "mic", "download", "mix", "party", "queue", "moon"]
    tw = lw / 8
    for i, n in enumerate(names_t):
        cx = x0 + tw * (i + 0.5)
        on = n in active
        icons.draw(cv, n, cx, y + 21, 19, WHITE if on else MUTED, 1.7)
        if on:
            cv.circle(cx, y + 21 + min(tw, 42) * 0.40, 2.2, fill=TC[0])
    nav(cv, selected, bar_base=SH - 6)
    gesture_bar(cv)
    return cv.im


def main(out):
    global TC
    from make_all import phone
    sets = [(list(RAINBOW), "Arcoíris", 0, 1), ([0xFF00E0C6, 0xFFFF2D87], "Dos colores: turquesa + fucsia", 2, 0),
            ([0xFFFFB300], "Un color: ámbar", 4, 2)]
    ims = []
    for colors, cap, art, sel in sets:
        TC = colors
        ims.append((phone(screen(art=art, selected=sel)), cap))
    gap = 26
    ws = [im.size[0] / K for im, _ in ims]
    hs = [im.size[1] / K for im, _ in ims]
    W = sum(ws) + gap * 2 + 80
    H = max(hs) + 190
    cv = Cv(W, H, bg=0xFF060608)
    cv.text(40, 62, "DMG Sound 9.7", 30, 0xFFFFFFFF, "Bold")
    cv.text(40, 92, "Los colores de Ajustes › Color tiñen todo el vidrio · las barras del ecualizador llegan justo hasta la cápsula y rodean la burbuja", 15, 0x99FFFFFF)
    x = 40
    for (im, cap), w, h in zip(ims, ws, hs):
        cv.comp(im, x, 110)
        cv.text(x + w / 2, 110 + h + 22, cap, 15, 0xDDFFFFFF, "SemiBold", anchor="ms")
        x += w + gap
    cv.text(40, H - 22, "Maqueta en PC con la geometría del código (no es captura del teléfono). Portadas abstractas de ejemplo.", 12, 0x66FFFFFF)
    downscale(cv.im).convert("RGB").save(out + "/11_v97.png", optimize=True)
    print(downscale(cv.im).size)


if __name__ == "__main__":
    main(sys.argv[1])
