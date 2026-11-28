# Maquetas v9.2: estilo de la barra lateral de referencia (grafito + brillo violeta) con regla ámbar.
# Misma geometría y colores que el código (PlayerSkin.Ring/drawActivePill/drawMark/rail/separator,
# RainbowTabBar.drawPill, NowPlayingPage, MiniPlayer). Maqueta en PC, no captura del teléfono.
import math
import types
import numpy as np
from PIL import Image, ImageDraw
from gfx import Cv, P, K, argb, with_alpha, blend, lin_grad, rad_grad, rr_mask, apply_mask, stops_eval, to_img
import icons
from screens import (SW, SH, WHITE, MUTED, album, ARTS, status_bar, gesture_bar, panel, cover_card, ruler, fmt,
                     header_icons, glass_card)


def skin(name, accent, ruler_c, spot_x, top, bottom, spot, pfill, pedge):
    return types.SimpleNamespace(name=name, accent=accent, ruler=ruler_c, spotX=spot_x, top=top, bottom=bottom,
                                 spot=spot, pfill=pfill, pedge=pedge)


GRA = skin("Grafito", 0xFFB64BFF, 0xFFF5C542, 0.82, 0xFF0B0B0C, 0xFF000000, 0x26FFFFFF, 0xF2141416, 0x24FFFFFF)
OBS2 = skin("Obsidiana", 0xFFF5C542, 0xFFF5C542, 0.62, 0xFF0D0D10, 0xFF040405, 0x24FFFFFF, 0x99101014, 0x1CFFFFFF)


def backdrop(cv, sk, w=SW, h=SH):
    W, H = P(w), P(h)
    cv.comp(lin_grad(W, H, 0, 0, 0, H, [sk.top, sk.bottom]), 0, 0, px=True)
    s = sk.spot
    R = max(W, H) * 0.75
    cv.comp(rad_grad(W, H, W * sk.spotX, -H * 0.05, R, R, [s, with_alpha(s, (s >> 24) // 3), with_alpha(s, 0)], [0, 0.45, 1]), 0, 0, px=True)


def ring(cv, cx, cy, r, a, halo=True):
    """PlayerSkin.Ring: halo, cuerpo grafito y anillo con barrido del acento (abajo a la izquierda)."""
    if halo:
        cv.radial(cx, cy, r * 1.32, r * 1.32, [with_alpha(a, 0x48), with_alpha(a, 0x48), with_alpha(a, 0x12), with_alpha(a, 0)], [0, 0.7, 0.86, 1])
    w = P(2 * r)
    body = lin_grad(w, w, 0, 0, 0, w, [0xFF2A2A30, 0xFF121215])
    m = Image.new("L", (w, w), 0)
    ImageDraw.Draw(m).ellipse([0, 0, w - 1, w - 1], fill=255)
    cv.comp(apply_mask(body, m), P(cx - r), P(cy - r), px=True)
    sw = max(1.0, 1.3)
    W = P(2 * r + 4)
    yy, xx = np.mgrid[0:W, 0:W].astype(np.float32)
    c0 = W / 2
    ang = (np.degrees(np.arctan2(yy - c0, xx - c0)) - 135) % 360 / 360
    col = stops_eval(ang, [a, with_alpha(a, 0x66), 0x2EFFFFFF, 0x2EFFFFFF, with_alpha(a, 0x66), a], [0, 0.18, 0.36, 0.64, 0.82, 1])
    dist = np.sqrt((xx - c0) ** 2 + (yy - c0) ** 2)
    band = np.clip(1 - np.abs(dist - P(r)) / (P(sw) / 2), 0, 1)
    col[..., 3] *= band
    cv.comp(to_img(col), P(cx - r - 2), P(cy - r - 2), px=True)


def active_pill(cv, x0, y0, x1, y1, a):
    """PlayerSkin.drawActivePill."""
    h = y1 - y0
    rad = h / 2
    W, H = P(x1) - P(x0), P(y1) - P(y0)
    g = lin_grad(W, H, 0, 0, W, 0, [with_alpha(a, 0x9C), with_alpha(a, 0x38), with_alpha(a, 0x0C)], [0, 0.5, 1])
    mask = rr_mask(W, H, P(rad))
    cv.comp(apply_mask(g, mask), P(x0), P(y0), px=True)
    gl = rad_grad(W, H, P(rad * 0.9), H / 2, P(h * 1.1), P(h * 1.1), [with_alpha(a, 0x55), with_alpha(a, 0)])
    cv.comp(apply_mask(gl, mask), P(x0), P(y0), px=True)
    # borde degradado
    e = lin_grad(W, H, 0, 0, W, 0, [with_alpha(a, 0xE6), 0x26FFFFFF, 0x14FFFFFF], [0, 0.55, 1])
    em = Image.new("L", (W, H), 0)
    ImageDraw.Draw(em).rounded_rectangle([0, 0, W - 1, H - 1], radius=P(rad), outline=255, width=max(1, P(1)))
    cv.comp(apply_mask(e, em), P(x0), P(y0), px=True)


def mark(cv, x, cy, h, a):
    cv.radial(x, cy, h, h, [with_alpha(a, 0x66), with_alpha(a, 0)])
    cv.rrect(x - 1.5, cy - h / 2, x + 1.5, cy + h / 2, 1.5, fill=a)


def separator(cv, x0, x1, y):
    W = P(x1 - x0)
    g = lin_grad(W, max(1, P(1)), 0, 0, W, 0, [0x00FFFFFF, 0x1FFFFFFF, 0x1FFFFFFF, 0x00FFFFFF], [0, 0.18, 0.82, 1])
    cv.comp(g, P(x0), P(y), px=True)


def rail(cv, x0, y0, x1, y1, groups):
    r = (y1 - y0) / 2
    cv.rrect(x0, y0, x1, y1, r, fill=0x40000000)
    cv.rrect(x0 + 0.4, y0 + 0.4, x1 - 0.4, y1 - 0.4, r, outline=0x1CFFFFFF, width=0.8)
    for g in groups:
        x = x0 + (x1 - x0) * g
        cv.line(x, y0 + (y1 - y0) * 0.28, x, y1 - (y1 - y0) * 0.28, 0x1AFFFFFF, 1)


def nav_bar(cv, sk, selected=-1, ind_x=None):
    """RainbowTabBar.drawPill (v9.2): cápsula grafito, icono + nombre, píldora activa y rayita."""
    w = min(SW - 20, 360)
    h = 88
    x0 = (SW - w) / 2
    y0 = SH - 24 - 4 - h
    inset = 11
    rx0, ry0, rx1, ry1 = x0 + inset, y0 + inset + 4, x0 + w - inset, y0 + h - inset - 4
    r = (ry1 - ry0) / 2
    cv.rrect(rx0, ry0 + 5, rx1, ry1 + 5, r, fill=0x99000000, blur=7)
    body = blend(0xFF141417, sk.top, 0.3)
    cv.rrect(rx0, ry0, rx1, ry1, r, fill=with_alpha(body, 0xF5))
    W, H = P(rx1) - P(rx0), P(ry1) - P(ry0)
    cv.comp(apply_mask(lin_grad(W, H, 0, 0, 0, H * 0.55, [0x12FFFFFF, 0x00FFFFFF]), rr_mask(W, H, P(r))), P(rx0), P(ry0), px=True)
    e = lin_grad(W, H, 0, 0, 0, H, [0x30FFFFFF, 0x12FFFFFF])
    em = Image.new("L", (W, H), 0)
    ImageDraw.Draw(em).rounded_rectangle([0, 0, W - 1, H - 1], radius=P(r), outline=255, width=max(1, P(1)))
    cv.comp(apply_mask(e, em), P(rx0), P(ry0), px=True)
    pad = inset + 5
    tabW = (w - 2 * pad) / 3
    labels = ["Buscar", "Música", "Sonido"]
    ics = ["search", "library", "sliders"]
    iconS, gap = 21, 8
    maxc = max(iconS + gap + cv.text_w(l, 13, "Medium") for l in labels)
    centers = [x0 + pad + tabW * (i + 0.5) for i in range(3)]
    ix = ind_x if ind_x is not None else (centers[selected] if selected >= 0 else None)
    if ix is not None:
        bw = min(tabW - 4, maxc + 28)
        bh = (ry1 - ry0) - 14
        cy = y0 + h / 2
        active_pill(cv, ix - bw / 2, cy - bh / 2, ix + bw / 2, cy + bh / 2, sk.accent)
        mark(cv, ix - bw / 2 - 6, cy, 16, sk.accent)
    for i in range(3):
        cx = centers[i]
        near = 0.0 if ix is None else max(0.0, 1 - abs(ix - cx) / tabW)
        col = blend(0x8CFFFFFF, 0xFFFFFFFF, near)
        cw = iconS + gap + cv.text_w(labels[i], 13, "Medium")
        xs = cx - cw / 2
        icons.draw(cv, ics[i], xs + iconS / 2, y0 + h / 2, iconS, col, 1.8)
        cv.text(xs + iconS + gap, y0 + h / 2 + 4.6, labels[i], 13, col, "Medium")


def screen_now(sk, pos=123, dur=223, press=0.0, start=None, title="Luz de medianoche", artist="DMG Sessions",
               art=0, active=("shuffle", "repeat"), dmg_on=True):
    cv = Cv(SW, SH, bg=sk.bottom)
    backdrop(cv, sk)
    status_bar(cv)
    px0, px1 = 16, SW - 16
    p_bottom = SH - 24 - 4 - 88 - 2 - 6
    p_top = p_bottom - 412
    st0, st1 = 40, p_top
    cw = min((st1 - st0) * 0.96, (SW - 32) * 0.72)
    scy = (st0 + st1) / 2
    for d in (-1, 1):
        cover_card(cv, SW / 2 + d * 0.62 * cw, scy, cw, art + d, angle=52 * d, scale=0.9, alpha=0.78)
    cover_card(cv, SW / 2, scy, cw, art)
    panel(cv, sk, px0, p_top, px1, p_bottom, 30)
    ix0, ix1 = px0 + 18, px1 - 18
    y = p_top + 14
    icons.draw(cv, "palette", ix0 + 20, y + 24, 17, with_alpha(sk.accent, 0xCC), 1.6)
    icons.draw(cv, "heart", ix1 - 20, y + 24, 19, MUTED, 1.7)
    cv.text((ix0 + ix1) / 2, y + 22, title, 20, WHITE, "Bold", anchor="ms")
    cv.text((ix0 + ix1) / 2, y + 44, artist, 15, MUTED, "Regular", anchor="ms")
    y += 48
    separator(cv, ix0, ix1, y + 4 + 4.5)
    y += 13
    rs = types.SimpleNamespace(accent=sk.ruler)
    ruler(cv, rs, ix0, y + 4, ix1 - ix0, pos, dur, press, start)
    y += 154
    cy = y + 4 + 40
    cxm = (ix0 + ix1) / 2
    icons.draw(cv, "prev", cxm - 40 - 24 - 32, cy, 26, WHITE)
    icons.draw(cv, "next", cxm + 40 + 24 + 32, cy, 26, WHITE)
    ring(cv, cxm, cy, 40 * 0.78, sk.accent)
    icons.draw(cv, "pause", cxm, cy, 26, WHITE)
    y += 88
    separator(cv, ix0, ix1, y + 4.5)
    y += 13
    rail(cv, ix0, y, ix1, y + 42, [2 / 8, 5 / 8])
    names = ["shuffle", "repeat", "mic", "download", "mix", "party", "queue", "moon"]
    tw = (ix1 - ix0) / len(names)
    for i, n in enumerate(names):
        cx = ix0 + tw * (i + 0.5)
        on = n in active
        if on:
            ring(cv, cx, y + 21, min(tw, 42) * 0.40, sk.accent)
        icons.draw(cv, n, cx, y + 21, 19, WHITE if on else MUTED, 1.7)
    y += 42
    chip = "DMG Sound  ON" if dmg_on else "DMG Sound  OFF"
    cw2 = cv.text_w(chip, 12, "SemiBold") + 24
    if dmg_on:
        active_pill(cv, ix1 - cw2, y + 3, ix1, y + 27, sk.accent)
    else:
        cv.rrect(ix1 - cw2, y + 3, ix1, y + 27, 12, outline=0x33FFFFFF, width=1)
    cv.text(ix1 - cw2 / 2, y + 19.5, chip, 12, WHITE, "SemiBold", anchor="ms")
    nav_bar(cv, sk, -1)
    gesture_bar(cv)
    return cv.im


def app_backdrop(cv, sk, seed=3):
    backdrop(cv, sk)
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
    cv.text(x0 + 82, y0 + 34, title, 15, WHITE, "Bold")
    cv.text(x0 + 82, y0 + 52, artist, 12, MUTED, "Regular")
    pcx = x1 - 6 - 23
    ring(cv, pcx, y0 + 38, 23 * 0.78, sk.accent)
    icons.draw(cv, "pause", pcx, y0 + 38, 15, WHITE)
    ru = sk.ruler
    left, right = x0 + 20, x1 - 20
    ly = y1 - 5
    x = left + (right - left) * frac
    depth, sigma = 3, 9

    def dip(v):
        u = (v - x) / sigma
        return depth * math.exp(-0.5 * u * u)

    cv.radial(x, ly + depth, 31, 11, [with_alpha(ru, 0x80), with_alpha(ru, 0x20), with_alpha(ru, 0)], [0, 0.5, 1])
    cv.poly([(v, ly + dip(v)) for v in np.arange(left, x, 1.0)] + [(x, ly + depth)], with_alpha(ru, 0xE6), 1.5)
    cv.poly([(x, ly + depth)] + [(v, ly + dip(v)) for v in np.arange(x + 1, right, 1.0)], 0x40FFFFFF, 1.5)
    cv.circle(x, ly + depth - 0.5, 2.6, fill=0xFFFFFFFF)


def screen_library(sk):
    cv = Cv(SW, SH, bg=sk.bottom)
    app_backdrop(cv, sk)
    status_bar(cv)
    header_icons(cv)
    cv.text(16, 32 + 50, "Música", 32, WHITE, "Bold")
    segs = ["Favoritos", "Descargas", "Playlists", "Recientes", "Mi música"]
    x = 16
    for i, sg in enumerate(segs):
        w = cv.text_w(sg, 14, "SemiBold") + 32
        if i == 0:
            cv.rrect(x, 98, x + w, 134, 18, fill=with_alpha(sk.accent, 0xB0))
            col = WHITE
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
        cv.rrect(16, y - 2, SW - 16, y + 58, 18, fill=0x14FFFFFF)
        seed, pal = ARTS[ai]
        im = album(seed + i, P(48), pal)
        cv.comp(apply_mask(im, rr_mask(P(48), P(48), P(12))), P(22), P(y + 4), px=True)
        cv.text(82, y + 24, t, 15.5, WHITE, "SemiBold")
        cv.text(82, y + 43, a, 12.5, MUTED, "Regular")
        cv.text(SW - 28, y + 33, d, 12.5, 0x80FFFFFF, "Regular", anchor="rs")
        y += 66
    tabs_top = SH - 24 - 4 - 88
    mini_player(cv, sk, tabs_top - 2 - 76, 0.55)
    nav_bar(cv, sk, 1)
    gesture_bar(cv)
    return cv.im
