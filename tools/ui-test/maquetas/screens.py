# Maquetas de DMG Sound 9.1 dibujadas en el PC con la geometría y los colores del código
# (PlayerSkin, RulerSeek, RainbowTabBar.drawPill, MiniPlayer, FaceView, MiniSkin). No son capturas de Android.
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from gfx import Cv, P, K, argb, with_alpha, blend, lin_grad, rad_grad, rr_mask, apply_mask, font, downscale
import icons

SW, SH = 384, 832          # Galaxy S24: 1080 × 2340 px a 2,8125 → 384 × 832 dp
WHITE, MUTED = 0xFFFFFFFF, 0x99FFFFFF


class Skin:
    def __init__(self, name, accent, top, bottom, spot, pfill, pedge):
        self.name, self.accent, self.top, self.bottom = name, accent, top, bottom
        self.spot, self.pfill, self.pedge = spot, pfill, pedge


OBS = Skin("Obsidiana", 0xFFF5C542, 0xFF0D0D10, 0xFF040405, 0x24FFFFFF, 0x99101014, 0x1CFFFFFF)
NEON = Skin("Neón violeta", 0xFFC77DFF, 0xFF0B0812, 0xFF030205, 0x22B46BFF, 0x99100C18, 0x22C77DFF)
GLA = Skin("Glaciar", 0xFF8BE6F2, 0xFF0E3A45, 0xFF03090C, 0x3352C9DC, 0x6614323B, 0x33FFFFFF)


# ------------------------------------------------------------------ portadas abstractas (originales)
def album(seed, px, pal):
    rng = np.random.default_rng(seed)
    yy, xx = np.mgrid[0:px, 0:px].astype(np.float32) / px
    c = [np.array(argb(x)[:3], np.float32) for x in pal]
    t = np.clip((xx * 0.6 + yy * 0.8) / 1.4, 0, 1)[..., None]
    img = c[0] * (1 - t) + c[1] * t
    for k in range(3):
        bx, by = rng.uniform(0.15, 0.85, 2)
        r = rng.uniform(0.25, 0.45)
        d = np.sqrt((xx - bx) ** 2 + (yy - by) ** 2) / r
        w = np.clip(1 - d, 0, 1)[..., None] ** 2
        img = img * (1 - w * 0.85) + c[2 + k % 2] * (w * 0.85)
    # anillos finos (onda de sonido)
    cx, cy = rng.uniform(0.3, 0.7, 2)
    rr = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
    rings = (np.sin(rr * 90) > 0.93).astype(np.float32)[..., None] * np.clip(1 - rr * 1.6, 0, 1)[..., None]
    img = img * (1 - rings * 0.35) + 255 * rings * 0.35
    img += rng.normal(0, 5, img.shape)
    a = np.full((px, px, 1), 255, np.float32)
    return Image.fromarray(np.clip(np.concatenate([img, a], 2), 0, 255).astype(np.uint8), "RGBA")


ARTS = [
    (11, [0xFF1B0F3A, 0xFFF5A623, 0xFFFF5E3A, 0xFFFFD27A]),
    (23, [0xFF07162B, 0xFF1C7C8C, 0xFF8BE6F2, 0xFF2E3A8C]),
    (37, [0xFF2B0A2E, 0xFFC77DFF, 0xFFFF4FA3, 0xFF5B2EBF]),
    (41, [0xFF101418, 0xFF6B7A8A, 0xFFE8E0D0, 0xFF3A4450]),
    (53, [0xFF2A1205, 0xFFE8A13A, 0xFF7A2E12, 0xFFFFE2B8]),
]


# ------------------------------------------------------------------ piezas comunes
def backdrop(cv, sk, w=SW, h=SH):
    W, H = P(w), P(h)
    g = lin_grad(W, H, 0, 0, 0, H, [sk.top, sk.bottom])
    cv.comp(g, 0, 0, px=True)
    s = sk.spot
    R = max(W, H) * 0.75
    sp = rad_grad(W, H, W * 0.62, -H * 0.05, R, R, [s, with_alpha(s, (s >> 24) // 3), with_alpha(s, 0)], [0, 0.45, 1])
    cv.comp(sp, 0, 0, px=True)


def status_bar(cv):
    cv.text(26, 23, "9:41", 14, WHITE, "SemiBold")
    x = SW - 26
    cv.rrect(x - 24, 13, x - 2, 24, 3.5, outline=0xCCFFFFFF, width=1.2)
    cv.rrect(x - 22, 15, x - 8, 22, 2, fill=WHITE)
    cv.rrect(x - 1.5, 16.5, x, 20.5, 1, fill=0xCCFFFFFF)
    for i in range(4):
        cv.rrect(x - 56 + i * 4.5, 23 - 3 - i * 2.5, x - 53 + i * 4.5, 23, 1, fill=WHITE)
    for k, r in enumerate((9, 6, 3)):
        pts = [(x - 32 + r * math.cos(math.radians(a)), 22 - r * math.sin(math.radians(a))) for a in range(45, 136, 5)]
        cv.poly(pts, WHITE, 1.6)


def gesture_bar(cv):
    cv.rrect(SW / 2 - 54, SH - 10, SW / 2 + 54, SH - 6, 2, fill=0x99FFFFFF)


def panel(cv, sk, x0, y0, x1, y1, r):
    cv.rrect(x0, y0, x1, y1, r, fill=sk.pfill)
    w, h = P(x1) - P(x0), P(y1) - P(y0)
    sheen = lin_grad(w, h, 0, 0, 0, P(28), [0x14FFFFFF, 0x00FFFFFF])
    cv.comp(apply_mask(sheen, rr_mask(w, h, P(r))), P(x0), P(y0), px=True)
    cv.rrect(x0 + 0.4, y0 + 0.4, x1 - 0.4, y1 - 0.4, r, outline=sk.pedge, width=0.8)


def knob(cv, sk, cx, cy, rad):
    a = sk.accent
    cv.radial(cx, cy, rad, rad, [with_alpha(a, 0x55), with_alpha(a, 0x55), with_alpha(a, 0x14), with_alpha(a, 0)], [0, 0.55, 0.8, 1])
    kr = rad * 0.78
    w = P(2 * kr)
    body = lin_grad(w, w, 0, 0, 0, w, [0xFF34343B, 0xFF121215])
    m = Image.new("L", (w, w), 0)
    ImageDraw.Draw(m).ellipse([0, 0, w - 1, w - 1], fill=255)
    cv.comp(apply_mask(body, m), P(cx - kr), P(cy - kr), px=True)
    cv.circle(cx, cy, kr, outline=with_alpha(a, 0xCC), width=1.4)
    cv.circle(cx, cy, kr - 3, outline=0x1FFFFFFF, width=1)


def cover_card(cv, cx, cy, w, art_idx, angle=0.0, scale=1.0, alpha=1.0):
    """Tarjeta de cristal con portada (CoverFlowView), con perspectiva para las vecinas."""
    S = P(w)
    card = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    g = lin_grad(S, S, 0, 0, 0, S, [with_alpha(0xFFFFFFFF, int(0x3C * alpha)), with_alpha(0xFFFFFFFF, int(0x16 * alpha))])
    card.alpha_composite(apply_mask(g, rr_mask(S, S, P(26))))
    ImageDraw.Draw(card).rounded_rectangle([0, 0, S - 1, S - 1], radius=P(26), outline=argb(with_alpha(0xFFFFFFFF, int(0x66 * alpha))), width=max(1, P(1)))
    seed, pal = ARTS[art_idx % len(ARTS)]
    side = S - P(10)
    art = album(seed, side, pal)
    if alpha < 1:
        a = np.array(art.getchannel("A"), np.float32) * alpha
        art.putalpha(Image.fromarray(a.astype(np.uint8)))
    art = apply_mask(art, rr_mask(side, side, P(20)))
    sh = lin_grad(side, side, 0, 0, 0, side * 0.5, [with_alpha(0xFFFFFFFF, int(0x30 * alpha)), 0x00FFFFFF])
    art.alpha_composite(apply_mask(sh, rr_mask(side, side, P(20))))
    card.alpha_composite(art, (P(5), P(5)))
    if angle != 0:
        # perspectiva: el borde exterior se aleja (más bajo) y la tarjeta se estrecha
        sgn = 1 if angle > 0 else -1
        k = abs(angle) / 52.0
        nw = int(S * (1 - 0.42 * k))
        shrink = int(S * 0.16 * k)
        coeffs = _persp((0, 0, nw, shrink, nw, S - shrink, 0, S) if sgn > 0 else
                        (0, shrink, nw, 0, nw, S, 0, S - shrink), S)
        card = card.transform((nw, S), Image.PERSPECTIVE, coeffs, Image.BICUBIC)
    if scale != 1.0:
        card = card.resize((max(1, int(card.size[0] * scale)), max(1, int(card.size[1] * scale))), Image.LANCZOS)
    # sombra
    sh = Image.new("RGBA", (card.size[0] + P(40), card.size[1] + P(40)), (0, 0, 0, 0))
    m = card.getchannel("A").point(lambda v: int(v * 0.55))
    blk = Image.new("RGBA", card.size, (0, 0, 0, 255))
    blk.putalpha(m)
    sh.alpha_composite(blk, (P(20), P(26)))
    sh = sh.filter(ImageFilter.GaussianBlur(P(10)))
    X = P(cx) - card.size[0] // 2
    Y = P(cy) - card.size[1] // 2
    cv.comp(sh, X - P(20), Y - P(20), px=True)
    cv.comp(card, X, Y, px=True)


def _persp(dst, S):
    """Coeficientes para Image.PERSPECTIVE: destino (4 esquinas) → origen cuadrado S×S."""
    src = [(0, 0), (S, 0), (S, S), (0, S)]
    d = [(dst[0], dst[1]), (dst[2], dst[3]), (dst[4], dst[5]), (dst[6], dst[7])]
    A = []
    B = []
    for (x, y), (u, v) in zip(d, src):
        A.append([x, y, 1, 0, 0, 0, -u * x, -u * y])
        A.append([0, 0, 0, x, y, 1, -v * x, -v * y])
        B += [u, v]
    return np.linalg.solve(np.array(A, float), np.array(B, float)).tolist()


def fmt(s):
    s = int(max(0, s))
    return "%d:%02d" % (s // 60, s % 60)


# ------------------------------------------------------------------ regla (RulerSeek, misma geometría)
def ruler(cv, sk, ox, oy, w, pos, dur, press=0.0, start=None):
    a = sk.accent
    cx = ox + w / 2
    ly = oy + 104
    pps = 5.0
    depth = 9 + 3 * press
    sigma = 26.0

    def dip(x):
        u = (x - cx) / sigma
        return depth * math.exp(-0.5 * u * u)

    # brillo bajo el valle (óvalo 160 × 80 dp)
    al = (200 + 55 * press) / 255
    cv.radial(cx, ly + depth, 80, 40, [with_alpha(a, int(0x70 * al)), with_alpha(a, int(0x22 * al)), with_alpha(a, 0)], [0, 0.45, 1])
    x0 = max(ox, cx + (0 - pos) * pps)
    x1 = min(ox + w, cx + (dur - pos) * pps)
    fade = 36 / w
    if x0 < cx:
        pts = [(x, ly + dip(x)) for x in np.arange(x0, cx, 1.0)] + [(cx, ly + depth)]
        cv.poly_grad(pts, 2, [with_alpha(a, 0), with_alpha(a, 0x59), with_alpha(a, 0xCC), with_alpha(a, 0xCC)], [0, fade * 2, 0.5, 1], ox, ox + w)
    if x1 > cx:
        pts = [(cx, ly + depth)] + [(x, ly + dip(x)) for x in np.arange(cx + 1, x1, 1.0)] + [(x1, ly + dip(x1))]
        cv.poly_grad(pts, 2, [with_alpha(a, 0), a, a, with_alpha(a, 0)], [0, fade, 1 - fade, 1], ox, ox + w)
    # marcas
    ty = ly + 16
    t0 = max(0, math.floor((pos - (w / 2) / pps) / 2) * 2)
    t = t0
    while True:
        if t > dur:
            break
        x = cx + (t - pos) * pps
        if x > ox + w:
            break
        if x >= ox:
            mid = t % 10 == 0
            lab = t % 30 == 0
            near = max(0.0, 1 - abs(x - cx) / 70)
            edge = min(1.0, min(x - ox, ox + w - x) / 36)
            base = 0x99 if lab else (0x70 if mid else 0x40)
            col = blend(with_alpha(0xFFFFFFFF, int(base * edge)), with_alpha(a, int(0xE6 * edge)), near)
            th = 13 if lab else (10 if mid else 6)
            cv.line(x, ty, x, ty + th, col, 1.6 if lab else 1.1)
            if lab:
                cv.text(x, ty + th + 15, fmt(t), 11, with_alpha(0xFFFFFFFF, int(0x88 * edge)), "Medium", anchor="ms")
        t += 2
    # cabezal
    kr = 17 * (1 + 0.06 * press)
    ky = ly + depth - kr - 2
    w2 = P(2 * kr)
    body = lin_grad(w2, w2, 0, 0, 0, w2, [0xFF3A3A42, 0xFF131317])
    m = Image.new("L", (w2, w2), 0)
    ImageDraw.Draw(m).ellipse([0, 0, w2 - 1, w2 - 1], fill=255)
    # sombra del cabezal
    cv.circle(cx, ky + 3, kr, fill=0x80000000, blur=3)
    cv.comp(apply_mask(body, m), P(cx - kr), P(ky - kr), px=True)
    cv.circle(cx, ky, kr, outline=blend(0x22FFFFFF, with_alpha(a, 0xCC), press), width=1)
    cv.circle(cx, ky, kr - 4, outline=0x14FFFFFF, width=1)
    ac = blend(0xFFB0B0B8, a, press)
    s, ax = 4, 5
    cv.poly([(cx - ax - s, ky), (cx - ax, ky - s), (cx - ax, ky + s)], None, 0, fill=ac)
    cv.poly([(cx + ax + s, ky), (cx + ax, ky - s), (cx + ax, ky + s)], None, 0, fill=ac)
    # tiempo grande y subtítulo
    cv.text(cx, oy + 42, fmt(pos), 40, a, "Thin", anchor="ms")
    if press > 0 and start is not None:
        d = pos - start
        sub = ("+" if d >= 0 else "−") + fmt(abs(d))
        cv.text(cx, oy + 60, sub, 12, with_alpha(a, 0xDD), "Medium", anchor="ms")
    else:
        cv.text(cx, oy + 60, "de %s  ·  −%s" % (fmt(dur), fmt(dur - pos)), 12, 0x80FFFFFF, "Regular", anchor="ms")


# ------------------------------------------------------------------ barra de menú (pastilla)
def pill_nav(cv, sk, selected=-1, y_top=None):
    w, h = 300, 88
    x0 = (SW - w) / 2
    y0 = y_top if y_top is not None else SH - 24 - 4 - h
    inset = 11
    rx0, ry0, rx1, ry1 = x0 + inset, y0 + inset, x0 + w - inset, y0 + h - inset
    r = (ry1 - ry0) / 2
    cv.rrect(rx0, ry0 + 4, rx1, ry1 + 4, r, fill=0x66000000, blur=6)
    cv.rrect(rx0, ry0, rx1, ry1, r, fill=with_alpha(sk.top, 0xE0))
    W, H = P(rx1) - P(rx0), P(ry1) - P(ry0)
    sheen = lin_grad(W, H, 0, 0, 0, H * 0.6, [0x1AFFFFFF, 0x00FFFFFF])
    cv.comp(apply_mask(sheen, rr_mask(W, H, P(r))), P(rx0), P(ry0), px=True)
    cv.rrect(rx0, ry0, rx1, ry1, r, outline=0x24FFFFFF, width=1)
    pad = inset + 5
    tabW = (w - 2 * pad) / 3
    labels = ["Buscar", "Música", "Sonido"]
    ics = ["search", "library", "sliders"]
    if selected >= 0:
        ix = x0 + pad + tabW * (selected + 0.5)
        bw = min(tabW * 0.86, (ry1 - ry0) * 1.25)
        bh = (ry1 - ry0) - 10
        by0 = y0 + (h - bh) / 2
        cv.rrect(ix - bw / 2, by0, ix + bw / 2, by0 + bh, bh / 2, fill=0x1CFFFFFF)
        cv.rrect(ix - bw / 2, by0, ix + bw / 2, by0 + bh, bh / 2, outline=0x30FFFFFF, width=1)
        cv.rrect(ix - 7, by0 + bh - 3, ix + 7, by0 + bh - 1, 1, fill=sk.accent)
        cv.rrect(ix - 9, by0 + bh - 4, ix + 9, by0 + bh, 2, fill=with_alpha(sk.accent, 0x88), blur=2.5)
    for i in range(3):
        cx = x0 + pad + tabW * (i + 0.5)
        near = 1.0 if i == selected else 0.0
        icons.draw(cv, ics[i], cx, y0 + h * 0.42, 22, blend(0x80FFFFFF, 0xFFFFFFFF, near), 1.9)
        cv.text(cx, y0 + h * 0.77, labels[i], 11.5, blend(0x66FFFFFF, with_alpha(sk.accent, 0xEE), near), "Bold", anchor="ms")


# ------------------------------------------------------------------ pantalla «Suena»
def screen_now(sk, pos=123, dur=223, press=0.0, start=None, title="Luz de medianoche", artist="DMG Sessions",
               art=0, playing=True):
    cv = Cv(SW, SH, bg=sk.bottom)
    backdrop(cv, sk)
    status_bar(cv)
    # panel
    px0, px1 = 16, SW - 16
    p_bottom = SH - 24 - 4 - 88 - 2 - 6
    p_top = p_bottom - 386
    # carrusel de portadas
    st0, st1 = 32 + 8, p_top
    cw = min((st1 - st0) * 0.96, (SW - 32) * 0.72)
    scy = (st0 + st1) / 2
    for d in (-1, 1):
        cover_card(cv, SW / 2 + d * 0.62 * cw, scy, cw, art + d, angle=52 * d, scale=0.9, alpha=0.78)
    cover_card(cv, SW / 2, scy, cw, art)
    panel(cv, sk, px0, p_top, px1, p_bottom, 30)
    ix0 = px0 + 18
    ix1 = px1 - 18
    y = p_top + 14
    # fila del título
    icons.draw(cv, "palette", ix0 + 20, y + 24, 17, MUTED, 1.6)
    icons.draw(cv, "heart", ix1 - 20, y + 24, 19, MUTED, 1.7)
    cv.text((ix0 + ix1) / 2, y + 22, title, 20, WHITE, "Bold", anchor="ms")
    cv.text((ix0 + ix1) / 2, y + 44, artist, 15, MUTED, "Regular", anchor="ms")
    y += 48
    # regla
    ruler(cv, sk, ix0, y + 4, ix1 - ix0, pos, dur, press, start)
    y += 154
    # controles
    cy = y + 4 + 40
    cxm = (ix0 + ix1) / 2
    icons.draw(cv, "prev", cxm - 40 - 24 - 32, cy, 26, WHITE)
    icons.draw(cv, "next", cxm + 40 + 24 + 32, cy, 26, WHITE)
    knob(cv, sk, cxm, cy, 40)
    icons.draw(cv, "pause" if playing else "play", cxm, cy, 26, sk.accent)
    y += 88
    # herramientas
    names = ["shuffle", "repeat", "mic", "download", "mix", "party", "queue", "moon"]
    tw = (ix1 - ix0) / len(names)
    for i, n in enumerate(names):
        col = sk.accent if n == "shuffle" else MUTED
        icons.draw(cv, n, ix0 + tw * (i + 0.5), y + 21, 20, col, 1.7)
    y += 42
    # fila inferior
    chip = "DMG Sound  ON"
    cw2 = cv.text_w(chip, 12, "SemiBold") + 24
    cv.rrect(ix1 - cw2, y + 2, ix1, y + 26, 12, fill=with_alpha(sk.accent, 0x77), outline=0x30FFFFFF, width=1)
    cv.text(ix1 - cw2 / 2, y + 18.5, chip, 12, WHITE, "SemiBold", anchor="ms")
    pill_nav(cv, sk, -1)
    gesture_bar(cv)
    return cv.im


# ------------------------------------------------------------------ fondo de la app con skin (BackdropView)
def app_backdrop(cv, sk, eq=True, seed=3):
    backdrop(cv, sk)
    if eq:
        rng = np.random.default_rng(seed)
        n = 24
        slot = SW / n
        bw = slot * 0.46
        lv = np.clip(np.convolve(rng.uniform(0.15, 0.9, n), np.ones(3) / 3, "same"), 0.1, 1)
        for i in range(n):
            bh = 3 + lv[i] ** 2 * (SH * 0.5 - 3)
            c = blend(sk.accent, 0xFFFFFFFF, 0.25 * (1 - abs(i / (n - 1) - 0.5) * 2))
            cv.rrect(slot * (i + 0.5) - bw / 2, SH - bh, slot * (i + 0.5) + bw / 2, SH + bw, bw / 2, fill=with_alpha(c, 0x2E))


def mini_player(cv, sk, y0, frac=0.55, title="Luz de medianoche", artist="DMG Sessions", art=0):
    x0, x1 = 12, SW - 12
    h = 76
    y1 = y0 + h
    panel(cv, sk, x0, y0, x1, y1, 26)
    seed, pal = ARTS[art]
    a = album(seed, P(60), pal)
    cv.comp(apply_mask(a, rr_mask(P(60), P(60), P(10))), P(x0 + 10), P(y0 + 8), px=True)
    cv.text(x0 + 10 + 60 + 12, y0 + 34, title, 15, WHITE, "Bold")
    cv.text(x0 + 10 + 60 + 12, y0 + 52, artist, 12, MUTED, "Regular")
    pcx = x1 - 6 - 23
    knob(cv, sk, pcx, y0 + 38, 23)
    icons.draw(cv, "pause", pcx, y0 + 38, 15, sk.accent)
    # línea con valle
    a_ = sk.accent
    left, right = x0 + 20, x1 - 20
    ly = y1 - 5
    x = left + (right - left) * frac
    depth, sigma = 3, 9

    def dip(v):
        u = (v - x) / sigma
        return depth * math.exp(-0.5 * u * u)

    cv.radial(x, ly + depth, 31, 11, [with_alpha(a_, 0x80), with_alpha(a_, 0x20), with_alpha(a_, 0)], [0, 0.5, 1])
    cv.poly([(v, ly + dip(v)) for v in np.arange(left, x, 1.0)] + [(x, ly + depth)], with_alpha(a_, 0xE6), 1.5)
    cv.poly([(x, ly + depth)] + [(v, ly + dip(v)) for v in np.arange(x + 1, right, 1.0)], 0x40FFFFFF, 1.5)
    cv.circle(x, ly + depth - 0.5, 2.6, fill=0xFFFFFFFF)


def header_icons(cv):
    icons.draw(cv, "wave", SW - 8 - 44 - 22, 32 + 10 + 22, 20, MUTED, 1.8)
    icons.draw(cv, "gear", SW - 8 - 22, 32 + 10 + 22, 20, MUTED, 1.8)


def glass_card(cv, x0, y0, x1, y1, r=22):
    cv.rrect(x0, y0, x1, y1, r, fill=0x14FFFFFF)
    cv.rrect(x0, y0, x1, y1, r, outline=0x22FFFFFF, width=1)


def screen_library(sk):
    cv = Cv(SW, SH, bg=sk.bottom)
    app_backdrop(cv, sk)
    status_bar(cv)
    header_icons(cv)
    cv.text(16, 32 + 50, "Música", 32, WHITE, "Bold")
    # chips reales de LibraryPage (seleccionado: vidrio del acento 0xB0; texto oscuro si el acento es claro)
    segs = ["Favoritos", "Descargas", "Playlists", "Recientes", "Mi música"]
    x = 16
    for i, sg in enumerate(segs):
        w = cv.text_w(sg, 14, "SemiBold") + 32
        if i == 0:
            cv.rrect(x, 98, x + w, 134, 18, fill=with_alpha(sk.accent, 0xB0))
            col = 0xFF101018 if sk.accent in (0xFFF5C542, 0xFF8BE6F2) else WHITE
        else:
            cv.rrect(x, 98, x + w, 134, 18, fill=0x1AFFFFFF)
            col = MUTED
        cv.text(x + w / 2, 121, sg, 14, col, "SemiBold", anchor="ms")
        x += w + 8
    songs = [("Luz de medianoche", "DMG Sessions", "3:43", 0), ("Mar de fondo", "Ola Norte", "4:05", 1),
             ("Neón en la lluvia", "Ciudad Violeta", "3:18", 2), ("Grafito", "Estudio 9", "2:57", 3),
             ("Cinta vieja", "Los del Casete", "3:31", 4), ("Amanecer en ámbar", "DMG Sessions", "4:12", 0),
             ("Ruido blanco", "Ola Norte", "3:02", 1)]
    y = 146
    for i, (t, a, d, ai) in enumerate(songs):
        if i == 0:
            cv.rrect(10, y - 4, SW - 10, y + 60, 18, fill=0x0EFFFFFF)
        seed, pal = ARTS[ai]
        im = album(seed + i, P(52), pal)
        cv.comp(apply_mask(im, rr_mask(P(52), P(52), P(12))), P(18), P(y + 2), px=True)
        cv.text(82, y + 24, t, 15.5, (sk.accent if i == 0 else WHITE), "SemiBold")
        cv.text(82, y + 44, a, 12.5, MUTED, "Regular")
        cv.text(SW - 22, y + 34, d, 12.5, 0x80FFFFFF, "Regular", anchor="rs")
        if i == 0:
            for k, hgt in enumerate((8, 13, 6)):
                cv.rrect(SW - 66 + k * 5, y + 36 - hgt, SW - 63 + k * 5, y + 36, 1.2, fill=sk.accent)
        y += 66
    tabs_top = SH - 24 - 4 - 88
    mini_player(cv, sk, tabs_top - 2 - 76, 0.55)
    pill_nav(cv, sk, 1)
    gesture_bar(cv)
    return cv.im


SKINS = [OBS, NEON, GLA]


def skin_tile(cv, sk, x0, y0, x1, y1, selected, classic=False):
    r = 16
    w, h = P(x1) - P(x0), P(y1) - P(y0)
    sub = Cv((x1 - x0), (y1 - y0))
    if classic:
        g = lin_grad(sub.w, sub.h, 0, 0, sub.w, sub.h, [0xFF3A2A6B, 0xFF0B0B12])
        sub.comp(g, 0, 0, px=True)
        acc = 0xFFBF5AF2
    else:
        g = lin_grad(sub.w, sub.h, 0, 0, 0, sub.h, [sk.top, sk.bottom])
        sub.comp(g, 0, 0, px=True)
        s = sk.spot
        R = max(sub.w, sub.h) * 0.75
        sub.comp(rad_grad(sub.w, sub.h, sub.w * 0.62, -sub.h * 0.05, R, R, [s, with_alpha(s, (s >> 24) // 3), with_alpha(s, 0)], [0, 0.45, 1]), 0, 0, px=True)
        acc = sk.accent
    tw, th = x1 - x0, y1 - y0
    cy = th * 0.68
    cx = tw / 2
    depth = 5
    sigma = tw * 0.12
    pts = [(x, cy + depth * math.exp(-0.5 * ((x - cx) / sigma) ** 2)) for x in np.arange(8, tw - 8, 1.0)]
    sub.poly(pts, acc, 1.6)
    for k in range(-4, 5):
        if k == 0:
            continue
        x = cx + k * tw * 0.1
        yv = cy + depth * math.exp(-0.5 * ((x - cx) / sigma) ** 2)
        sub.line(x, yv + 4, x, yv + (9 if k % 2 == 0 else 6), with_alpha(acc, 0x88), 1)
    ky = cy + depth - 6
    sub.circle(cx, ky, 11, fill=with_alpha(acc, 0x33))
    sub.circle(cx, ky, 7, fill=0xFF1E1E23)
    sub.circle(cx, ky, 7, outline=acc, width=1.6)
    img = apply_mask(sub.im, rr_mask(w, h, P(r)))
    cv.comp(img, P(x0), P(y0), px=True)
    cv.rrect(x0, y0, x1, y1, r, outline=(acc if selected else 0x33FFFFFF), width=(2.5 if selected else 1))
    return acc


MINI_SAMPLES = [  # nombre, fondo (2), borde, radio, color de texto, muestra
    ("Obsidiana", [0xF20D0D10, 0xF2040405], 0x40F5C542, 22, 0xFFFFFFFF, "◔ DMG"),
    ("Neón violeta", [0xF20B0812, 0xF2030205], 0x66C77DFF, 20, 0xFFFFFFFF, "♪ DMG"),
    ("Glaciar", [0xB30E3A45, 0xB303090C], 0x55FFFFFF, 26, 0xFFFFFFFF, "♪ DMG"),
    ("Casete", [0xFF2A2A31, 0xFF141418], 0xFF4A4A55, 10, 0xFFF2E6C8, "◎◎ DMG"),
    ("VU analógico", [0xFF1E1A14, 0xFF0E0C09], 0xFF6B5A3A, 10, 0xFFF1E4C4, "◠ VU"),
]


def screen_settings(sk, sel=1):
    cv = Cv(SW, SH, bg=sk.bottom)
    app_backdrop(cv, sk, seed=9)
    status_bar(cv)
    header_icons(cv)
    cv.text(16, 32 + 50, "Ajustes", 32, WHITE, "Bold")
    # tarjeta de skins del reproductor
    y0 = 104
    glass_card(cv, 16, y0, SW - 16, y0 + 214)
    cv.text(32, y0 + 32, "Skin del reproductor", 18, WHITE, "Bold")
    cv.text(32, y0 + 52, "Pantalla «Suena», menú inferior y mini reproductor;", 12.5, MUTED)
    cv.text(32, y0 + 69, "con el tema Cristal, también el fondo de la app", 12.5, MUTED)
    names = ["Obsidiana", "Neón violeta", "Glaciar", "Clásico"]
    tw = (SW - 32 - 32 - 18) / 4
    x = 32
    for i in range(4):
        skn = [OBS, NEON, GLA, OBS][i]
        skin_tile(cv, skn, x, y0 + 86, x + tw, y0 + 160, i == sel, classic=(i == 3))
        cv.text(x + tw / 2, y0 + 178, names[i], 11.5, WHITE, "Regular", anchor="ms")
        x += tw + 6
    cv.text(32, y0 + 200, ["Negro profundo, luz cenital y regla ámbar", "Oscuro con brillo violeta en lo activo",
                           "Azul petróleo con vidrio esmerilado"][sel], 12, MUTED)
    # tarjeta de mini flotante
    y1 = y0 + 228
    glass_card(cv, 16, y1, SW - 16, y1 + 222)
    cv.text(32, y1 + 32, "Mini reproductor flotante", 18, WHITE, "Bold")
    cv.text(32, y1 + 52, "Al salir al menú del celular, la música queda en", 12.5, MUTED)
    cv.text(32, y1 + 69, "una pastilla que mueves por la pantalla", 12.5, MUTED)
    cv.text(32, y1 + 102, "Skins", 16, WHITE, "Bold")
    x = 32 - 10
    for i, (n, bg, st, rad, tc, smp) in enumerate(MINI_SAMPLES):
        if x > SW:
            break
        tx0 = x + 10
        if i == 0:
            cv.rrect(x, y1 + 112, x + 112, y1 + 112 + 92, 14, outline=with_alpha(sk.accent, 0xAA), width=1.6)
            cv.rrect(x, y1 + 112, x + 112, y1 + 112 + 92, 14, fill=with_alpha(sk.accent, 0x18))
        cv.grad_rrect(tx0, y1 + 120, tx0 + 92, y1 + 172, rad / 2 if rad > 12 else rad, bg, angle=45)
        cv.rrect(tx0, y1 + 120, tx0 + 92, y1 + 172, rad / 2 if rad > 12 else rad, outline=st, width=1)
        cv.text(tx0 + 46, y1 + 151, smp, 15, tc, "DejaVu", anchor="ms")
        cv.text(tx0 + 46, y1 + 192, n, 12, WHITE, "Regular", anchor="ms")
        x += 112 + 8
    tabs_top = SH - 24 - 4 - 88
    mini_player(cv, sk, tabs_top - 2 - 76, 0.32, art=2, title="Neón en la lluvia", artist="Ciudad Violeta")
    pill_nav(cv, sk, -1)
    gesture_bar(cv)
    return cv.im
