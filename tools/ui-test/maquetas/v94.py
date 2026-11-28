# Maquetas v9.4 minimalista: sin tarjeta ni adornos, bolita de luz encima de la línea, botones limpios,
# logo cian. Misma geometría y colores que el código. Maqueta en PC, no captura del teléfono.
import math, sys, types
import numpy as np
from PIL import Image
from gfx import Cv, P, K, with_alpha, blend, apply_mask, rr_mask, downscale, lin_grad, rad_grad
from screens import SW, SH, WHITE, MUTED, album, ARTS, status_bar, gesture_bar, cover_card, fmt, header_icons
import v92, minis, icons

GRA = types.SimpleNamespace(name="Grafito", accent=0xFFB64BFF, ruler=0xFFF5C542, spotX=0.82, top=0xFF0B0B0C,
                            bottom=0xFF000000, spot=0x1AFFFFFF, pfill=0xF2141416, pedge=0x1FFFFFFF)


def ruler_ball(cv, a, ox, oy, w, pos, dur, energy=0.5, press=0.0, start=None):
    cx = ox + w / 2
    ly = oy + 104
    pps = 5.0
    depth = 9 + 3 * press
    sigma = 26.0
    dip = lambda x: depth * math.exp(-0.5 * ((x - cx) / sigma) ** 2)
    al = min(255, 130 + 70 * energy + 55 * press) / 255
    cv.radial(cx, ly + depth, 80, 40, [with_alpha(a, int(0x70 * al)), with_alpha(a, int(0x22 * al)), with_alpha(a, 0)], [0, 0.45, 1])
    x0 = max(ox, cx + (0 - pos) * pps)
    x1 = min(ox + w, cx + (dur - pos) * pps)
    fade = 36 / w
    if x0 < cx:
        pts = [(x, ly + dip(x)) for x in np.arange(x0, cx, 1.0)] + [(cx, ly + depth)]
        cv.poly_grad(pts, 2, [with_alpha(a, 0), with_alpha(a, 0x59), with_alpha(a, 0xCC), with_alpha(a, 0xCC)], [0, fade * 2, 0.5, 1], ox, ox + w)
    if x1 > cx:
        pts = [(cx, ly + depth)] + [(x, ly + dip(x)) for x in np.arange(cx + 1, x1, 1.0)]
        cv.poly_grad(pts, 2, [with_alpha(a, 0), a, a, with_alpha(a, 0)], [0, fade, 1 - fade, 1], ox, ox + w)
    ty = ly + 16
    t = max(0, math.floor((pos - (w / 2) / pps) / 2) * 2)
    while t <= dur:
        x = cx + (t - pos) * pps
        if x > ox + w:
            break
        if x >= ox:
            mid, lab = t % 10 == 0, t % 30 == 0
            near = max(0.0, 1 - abs(x - cx) / 70)
            edge = min(1.0, min(x - ox, ox + w - x) / 36)
            base = 0x99 if lab else (0x70 if mid else 0x40)
            col = blend(with_alpha(0xFFFFFFFF, int(base * edge)), with_alpha(a, int(0xE6 * edge)), near)
            th = 13 if lab else (10 if mid else 6)
            cv.line(x, ty, x, ty + th, col, 1.6 if lab else 1.1)
            if lab:
                cv.text(x, ty + th + 15, fmt(t), 11, with_alpha(0xFFFFFFFF, int(0x88 * edge)), "Medium", anchor="ms")
        t += 2
    # bolita de luz encima de la línea
    br = 5.5 + 1.5 * press
    by = ly + depth - br - 1.5
    hr = 12 + 18 * energy + 6 * press
    ha = min(255, 90 + 165 * energy + 60 * press) / 255
    hot = blend(a, 0xFFFFFFFF, 0.55)
    cv.radial(cx, by, hr, hr, [with_alpha(hot, int(255 * ha)), with_alpha(a, int(0xAA * ha)), with_alpha(a, int(0x2A * ha)), with_alpha(a, 0)], [0, 0.16, 0.5, 1])
    cv.circle(cx, by, br, fill=blend(a, 0xFFFFFFFF, 0.35 + 0.45 * energy))
    cv.circle(cx - br * 0.3, by - br * 0.3, br * 0.35, fill=0xCCFFFFFF)
    cv.text(cx, oy + 42, fmt(pos), 40, a, "Thin", anchor="ms")
    if press > 0 and start is not None:
        d = pos - start
        cv.text(cx, oy + 60, ("+" if d >= 0 else "−") + fmt(abs(d)), 12, with_alpha(a, 0xDD), "Medium", anchor="ms")
    else:
        cv.text(cx, oy + 60, "de %s  ·  −%s" % (fmt(dur), fmt(dur - pos)), 12, 0x80FFFFFF, "Regular", anchor="ms")


def screen_now(sk, pos=123, dur=223, energy=0.55, press=0.0, start=None, title="Luz de medianoche",
               artist="DMG Sessions", art=0, active=("shuffle",), dmg_on=True):
    cv = Cv(SW, SH, bg=sk.bottom)
    v92.backdrop(cv, sk)
    status_bar(cv)
    px0, px1 = 16, SW - 16
    p_bottom = SH - 24 - 4 - 88 - 2 - 6
    p_top = p_bottom - 386
    st0, st1 = 40, p_top
    cw = min((st1 - st0) * 0.96, (SW - 32) * 0.72)
    scy = (st0 + st1) / 2
    for d in (-1, 1):
        cover_card(cv, SW / 2 + d * 0.62 * cw, scy, cw, art + d, angle=52 * d, scale=0.9, alpha=0.78)
    cover_card(cv, SW / 2, scy, cw, art)
    ix0, ix1 = px0 + 18, px1 - 18
    y = p_top + 14
    icons.draw(cv, "heart", ix1 - 20, y + 24, 19, MUTED, 1.7)
    cv.text((ix0 + ix1) / 2, y + 22, title, 20, WHITE, "Bold", anchor="ms")
    cv.text((ix0 + ix1) / 2, y + 44, artist, 15, MUTED, "Regular", anchor="ms")
    y += 48
    ruler_ball(cv, sk.ruler, ix0, y + 4, ix1 - ix0, pos, dur, energy, press, start)
    y += 154
    cy = y + 4 + 40
    cxm = (ix0 + ix1) / 2
    icons.draw(cv, "prev", cxm - 40 - 24 - 32, cy, 24, WHITE)
    icons.draw(cv, "next", cxm + 40 + 24 + 32, cy, 24, WHITE)
    cv.circle(cxm, cy, 32, fill=0xFFFFFFFF)
    icons.draw(cv, "pause", cxm, cy, 24, 0xFF0A0A0B)
    y += 88
    names = ["shuffle", "repeat", "mic", "download", "mix", "party", "queue", "moon"]
    tw = (ix1 - ix0) / len(names)
    for i, n in enumerate(names):
        cx = ix0 + tw * (i + 0.5)
        on = n in active
        icons.draw(cv, n, cx, y + 21, 19, WHITE if on else MUTED, 1.7)
        if on:
            cv.circle(cx, y + 21 + min(tw, 42) * 0.40, 2.2, fill=sk.accent)
    y += 42
    chip = "DMG Sound  ON" if dmg_on else "DMG Sound  OFF"
    padl = 18 if dmg_on else 12
    cw2 = cv.text_w(chip, 12, "SemiBold") + padl + 12
    cv.rrect(ix1 - cw2, y + 3, ix1, y + 27, 12, outline=(0x4DFFFFFF if dmg_on else 0x1FFFFFFF), width=1)
    if dmg_on:
        cv.circle(ix1 - cw2 + 10, y + 15, 2.5, fill=sk.accent)
    cv.text(ix1 - cw2 + padl, y + 19.5, chip, 12, WHITE if dmg_on else MUTED, "SemiBold")
    v92.nav_bar(cv, sk, -1)
    gesture_bar(cv)
    return cv.im


def mini_player(cv, sk, y0, frac=0.55, title="Luz de medianoche", artist="DMG Sessions", art=0):
    x0, x1 = 12, SW - 12
    h = 76
    y1 = y0 + h
    from screens import panel
    panel(cv, sk, x0, y0, x1, y1, 26)
    seed, pal = ARTS[art]
    a = album(seed, P(60), pal)
    cv.comp(apply_mask(a, rr_mask(P(60), P(60), P(10))), P(x0 + 10), P(y0 + 8), px=True)
    cv.text(x0 + 82, y0 + 34, title, 15, WHITE, "Bold")
    cv.text(x0 + 82, y0 + 52, artist, 12, MUTED, "Regular")
    icons.draw(cv, "pause", x1 - 6 - 23, y0 + 38, 19, WHITE)
    ru = sk.ruler
    left, right = x0 + 20, x1 - 20
    ly = y1 - 5
    x = left + (right - left) * frac
    depth, sigma = 3, 9
    dip = lambda v: depth * math.exp(-0.5 * ((v - x) / sigma) ** 2)
    cv.radial(x, ly + depth, 31, 11, [with_alpha(ru, 0x80), with_alpha(ru, 0x20), with_alpha(ru, 0)], [0, 0.5, 1])
    cv.poly([(v, ly + dip(v)) for v in np.arange(left, x, 1.0)] + [(x, ly + depth)], with_alpha(ru, 0xE6), 1.5)
    cv.poly([(x, ly + depth)] + [(v, ly + dip(v)) for v in np.arange(x + 1, right, 1.0)], 0x40FFFFFF, 1.5)
    cv.circle(x, ly + depth - 0.5, 2.6, fill=0xFFFFFFFF)


def screen_library(sk):
    cv = Cv(SW, SH, bg=sk.bottom)
    v92.app_backdrop(cv, sk)
    status_bar(cv)
    header_icons(cv)
    cv.text(16, 32 + 50, "Música", 32, WHITE, "Bold")
    segs = ["Favoritos", "Descargas", "Playlists", "Recientes", "Mi música"]
    x = 16
    for i, sg in enumerate(segs):
        w = cv.text_w(sg, 14, "SemiBold") + 32
        cv.rrect(x, 98, x + w, 134, 18, fill=(with_alpha(sk.accent, 0xB0) if i == 0 else 0x1AFFFFFF))
        cv.text(x + w / 2, 121, sg, 14, WHITE if i == 0 else MUTED, "SemiBold", anchor="ms")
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
    v92.nav_bar(cv, sk, 1)
    gesture_bar(cv)
    return cv.im


def main(out, icon_dir):
    from make_all import phone
    gap = 26
    items = [(phone(screen_now(GRA)), "Suena"), (phone(screen_library(GRA)), "Música con el mini"),
             (phone(screen_now(GRA, pos=161, press=1.0, start=123, energy=0.9, active=("shuffle", "mic"))), "Arrastrando")]
    ws = [im.size[0] / K for im, _ in items]
    hs = [im.size[1] / K for im, _ in items]
    W = sum(ws) + gap * 2 + 80
    H = max(hs) + 190 + 260
    cv = Cv(W, H, bg=0xFF060608)
    cv.radial(W * 0.5, -40, W * 0.55, 380, [0x22FFFFFF, 0x00FFFFFF])
    cv.text(40, 62, "DMG Sound 9.4 · minimalista", 30, 0xFFFFFFFF, "Bold")
    cv.text(40, 92, "Sin skins ni adornos: negro, la regla ámbar con la bolita de luz encima y botones limpios", 15, 0x99FFFFFF)
    x = 40
    for (im, cap), w, h in zip(items, ws, hs):
        cv.comp(im, x, 110)
        cv.text(x + w / 2, 110 + h + 22, cap, 15, 0xDDFFFFFF, "SemiBold", anchor="ms")
        x += w + gap
    y = 110 + max(hs) + 60
    cv.text(40, y, "Mini flotante: solo los controles y un botón de cerrar discreto", 14, 0xCCFFFFFF, "SemiBold")
    gra = minis.MS("Grafito", [0xF516161A, 0xF5080809], 0x40B64BFF, 22, 0xFFFFFFFF, 0x8CFFFFFF, 0xFFFFFFFF, False,
                   [0x33B64BFF, 0xAAB64BFF], False, True, 8)
    xx = 30
    for ms, kw in ((gra, dict(pr=0.42, seed=3)), (minis.MINIS[2], dict(pr=0.6, seed=7, art=1, title="Mar de fondo", artist="Ola Norte")),
                   (minis.MINIS[3], dict(pr=0.35, seed=9))):
        im, w, h = minis.floating(ms, **kw)
        cv.comp(im, xx, y + 10)
        xx += w + 10
    # logo nuevo
    ic = Image.open(icon_dir + "/prev_squircle.png").convert("RGBA").resize((P(120), P(120)), Image.LANCZOS)
    lx = W - 40 - 220
    cv.text(lx, y, "Logo nuevo", 14, 0xCCFFFFFF, "SemiBold")
    cv.rrect(lx + 50, y + 34 + 6, lx + 170, y + 154 + 6, 34, fill=0x66000000, blur=8)
    cv.comp(ic, lx + 50, y + 34)
    cv.text(lx + 110, y + 180, "DMG Sound", 14, 0xFFFFFFFF, "SemiBold", anchor="ms")
    cv.text(40, H - 22, "Maqueta dibujada en el PC con la geometría y los colores del código de la v9.4 (no es una captura del teléfono). Portadas abstractas de ejemplo.", 12, 0x66FFFFFF)
    downscale(cv.im).convert("RGB").save(out + "/08_v94_minimal.png", optimize=True)
    print(downscale(cv.im).size)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
