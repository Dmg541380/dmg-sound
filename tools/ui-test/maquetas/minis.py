# Mini reproductores flotantes nuevos (MiniSkin + FaceView) y estados de la regla. Maqueta en PC.
import math
import numpy as np
from PIL import Image, ImageDraw
from gfx import Cv, P, argb, with_alpha, blend, lin_grad, rad_grad, rr_mask, apply_mask, font, downscale
import icons
from screens import album, ARTS, knob, ruler, panel, OBS, NEON, GLA, fmt


class MS:
    def __init__(self, name, bg, stroke, radius, title, sub, icon, mono, bars, segmented, fade, face=0, layout=0):
        self.__dict__.update(locals())


MINIS = [
    MS("Obsidiana", [0xF20D0D10, 0xF2040405], 0x40F5C542, 22, 0xFFFFFFFF, 0x99FFFFFF, 0xFFF5C542, False,
       [0x40F5C542, 0xCCF5C542], False, True, 8),
    MS("Neón violeta", [0xF20B0812, 0xF2030205], 0x66C77DFF, 20, 0xFFFFFFFF, 0xB3D9B8FF, 0xFFC77DFF, False,
       [0x55B46BFF, 0xDDC77DFF], False, True),
    MS("Glaciar", [0xB30E3A45, 0xB303090C], 0x55FFFFFF, 26, 0xFFFFFFFF, 0xCCE0F7FA, 0xFFFFFFFF, False,
       [0x338BE6F2, 0x998BE6F2], False, True, 0, 1),
    MS("Casete", [0xFF2A2A31, 0xFF141418], 0xFF4A4A55, 10, 0xFFF2E6C8, 0xFFB0A890, 0xFFF2E6C8, True,
       [0xFFB0A890, 0xFFF2E6C8], True, False, 6),
    MS("VU analógico", [0xFF1E1A14, 0xFF0E0C09], 0xFF6B5A3A, 10, 0xFFF1E4C4, 0xFFB8A882, 0xFFF1E4C4, False,
       [0xFF6B5A3A, 0xFFF1E4C4], False, False, 7),
]


def eq_bars(cv, x0, y0, w, h, ms, seed):
    rng = np.random.default_rng(seed)
    n = 22
    lv = np.clip(np.convolve(rng.uniform(0.05, 0.75, n), np.ones(3) / 3, "same"), 0.04, 1)
    slot = w / n
    bw = slot * 0.58
    cols = ms.bars if len(ms.bars) > 1 else [ms.bars[0], ms.bars[0]]
    for i in range(n):
        cx = x0 + (i + 0.5) * slot
        edge = min(cx - x0, x0 + w - cx) / (w * 0.5)
        fade = min(1.0, edge * 1.9)
        bh = 3 + (h * 0.95 - 3) * lv[i]
        if ms.segmented:
            blk, gap = 4, 1.5
            cnt = max(1, int(bh / (blk + gap)))
            for k in range(cnt):
                bottom = y0 + h - k * (blk + gap)
                t = (k * (blk + gap)) / h
                c = blend(cols[0], cols[-1], t)
                cv.rrect(cx - bw / 2, bottom - blk, cx + bw / 2, bottom, 0.5, fill=with_alpha(c, int(((c >> 24) & 255) * 190 / 255)))
            continue
        a = (fade * fade) if ms.fade else 1.0
        W, H = P(bw), P(bh)
        if W < 1 or H < 1:
            continue
        # degradado de abajo (color 0) a arriba (último) sobre toda la altura del mini, como en EqBarsFrame
        g = lin_grad(W, H, 0, H, 0, H - P(h), cols)
        arr = np.array(g, np.float32)
        arr[..., 3] *= (200 / 255) * a
        g = Image.fromarray(arr.astype(np.uint8), "RGBA")
        g = apply_mask(g, rr_mask(W, H, W // 2))
        cv.comp(g, P(cx - bw / 2), P(y0 + h - bh), px=True)


def cassette(cv, x, y, w, h, pr, base=0xFFE8A13A, ink=0xFF2A1A08, ang=(20, 75)):
    pad = 3
    cv.rrect(x + pad, y + pad, x + w - pad, y + h - pad, 8, fill=0xFF1C1C22)
    cv.rrect(x + pad + 6, y + pad + 5, x + w - pad - 6, y + pad + 15, 3, fill=base)
    cv.line(x + pad + 12, y + pad + 10, x + w - pad - 12, y + pad + 10, with_alpha(ink, 0x99), 1)
    wy = y + h * 0.58
    cv.rrect(x + w * 0.2, wy - 13, x + w * 0.8, wy + 13, 13, fill=0xFF0B0B0E)
    lx, rx = x + w * 0.32, x + w * 0.68
    rmax, rmin = 12, 4.2
    tl = rmin + (rmax - rmin) * (1 - pr)
    tr = rmin + (rmax - rmin) * pr
    cv.circle(lx, wy, tl, fill=0xFF5A3A22)
    cv.circle(rx, wy, tr, fill=0xFF5A3A22)
    cv.line(lx, wy + tl, rx, wy + tr, 0xFF5A3A22, 1.2)
    for (cx, a0) in ((lx, ang[0]), (rx, ang[1])):
        cv.circle(cx, wy, rmin, fill=0xFFE8E8EE)
        for k in range(6):
            a = math.radians(a0 + k * 60)
            cv.line(cx, wy, cx + math.cos(a) * rmin * 0.85, wy + math.sin(a) * rmin * 0.85, 0xFF1C1C22, 1.0)
        cv.circle(cx, wy, rmin * 0.35, fill=0xFF1C1C22)
    cv.circle(x + pad + 5, y + h - pad - 5, 1.6, fill=0xFF3A3A44)
    cv.circle(x + w - pad - 5, y + h - pad - 5, 1.6, fill=0xFF3A3A44)


def vu_angle(db):
    t = (max(-22, min(4, db)) + 20) / 23
    return math.radians(150 - 120 * t)


def vumeter(cv, x, y, w, h, vu=-3.0, peak=0.0):
    pad = 3
    cv.rrect(x + pad, y + pad, x + w - pad, y + h - pad, 8, fill=0xFF15151A)
    cv.rrect(x + pad + 4, y + pad + 4, x + w - pad - 4, y + h - pad - 4, 5, fill=0xFFF1E4C4)
    # luz cálida de la carátula
    cv.radial(x + w / 2, y + h * 0.35, w * 0.45, h * 0.5, [0x55FFF6DA, 0x00FFF6DA])
    px, py = x + w / 2, y + h - pad - 2
    rad = min(w * 0.42, h * 0.78)
    db = -20
    while db <= 3:
        a = vu_angle(db)
        red = db >= 0
        r1 = rad * 0.8
        r2 = rad * (0.93 if (db % 5 == 0 or db >= 0) else 0.88)
        cv.line(px + math.cos(a) * r1, py - math.sin(a) * r1, px + math.cos(a) * r2, py - math.sin(a) * r2,
                0xFFD12B1F if red else 0xFF2A2318, 1)
        db += 5 if db < -10 else (2 if db < 0 else 1)
    a0, a3 = vu_angle(0), vu_angle(3)
    pts = [(px + math.cos(a0 + (a3 - a0) * i / 12) * rad * 0.86, py - math.sin(a0 + (a3 - a0) * i / 12) * rad * 0.86) for i in range(13)]
    cv.poly(pts, 0xFFD12B1F, 2.2)
    cv.text(px, py - rad * 0.38, "VU", 8, 0xFF2A2318, "Bold", anchor="ms")
    a = vu_angle(vu)
    cv.line(px + 1, py + 1.5, px + math.cos(a) * rad * 0.97 + 1, py - math.sin(a) * rad * 0.97 + 1.5, 0x40000000, 1.4, blur=0.8)
    cv.line(px, py, px + math.cos(a) * rad * 0.97, py - math.sin(a) * rad * 0.97, 0xFF111111, 1.4)
    cv.circle(px, py, 3, fill=0xFF111111)
    cv.circle(x + w - pad - 10, y + pad + 10, 2.6, fill=blend(0xFF4A1410, 0xFFFF3B30, peak))
    if peak > 0.5:
        cv.circle(x + w - pad - 10, y + pad + 10, 5, fill=0x66FF3B30, blur=2)


def orbit(cv, cx, cy, s, pr, base, art_idx):
    rad = s / 2
    ring = s * 0.07
    cr = rad - ring * 1.6
    seed, pal = ARTS[art_idx]
    im = album(seed, P(2 * cr), pal)
    m = Image.new("L", im.size, 0)
    ImageDraw.Draw(m).ellipse([0, 0, im.size[0] - 1, im.size[1] - 1], fill=255)
    cv.comp(apply_mask(im, m), P(cx - cr), P(cy - cr), px=True)
    rr = rad - ring / 2
    cv.circle(cx, cy, rr, outline=0x26FFFFFF, width=ring)
    sweep = 360 * pr
    pts = [(cx + math.cos(math.radians(-90 + sweep * i / 60)) * rr, cy + math.sin(math.radians(-90 + sweep * i / 60)) * rr) for i in range(61)]
    cv.poly(pts, with_alpha(base, 0x99), ring, blur=1.5)
    cv.poly(pts, base, ring)
    a = math.radians(sweep - 90)
    cv.circle(cx + math.cos(a) * rr, cy + math.sin(a) * rr, ring * 0.9, fill=0xFFFFFFFF)


def floating(ms, pr=0.42, seed=1, title="Luz de medianoche", artist="DMG Sessions", art=0, vu=-2.0, peak=0.0):
    """Devuelve (imagen, ancho_dp, alto_dp) del mini flotante con su skin."""
    wide = ms.layout == 1
    tt = ms.face in (4, 6, 7)
    padL = 14 if wide else 10
    padT = 14 if wide else 10
    padB = 12 if wide else 6
    if wide:
        topw = 58 + 10 + 130 + 30
        ctl_w = 262
        toph = 58
        ctl_h = 44
    elif tt:
        topw = 130 + 30
        ctl_w = 160
        toph = 76
        ctl_h = 44
    else:
        topw = 52 + 10 + 92 + 30
        ctl_w = 186
        toph = 52
        ctl_h = 44
    inner_w = max(topw, ctl_w)
    W = inner_w + 2 * padL
    H = padT + toph + ctl_h + padB
    m = 24
    cv = Cv(W + 2 * m, H + 2 * m)
    x0, y0 = m, m
    # sombra
    cv.rrect(x0 + 2, y0 + 8, x0 + W - 2, y0 + H + 6, ms.radius, fill=0x99000000, blur=9)
    # fondo TL→BR con borde de 1 px
    cv.grad_rrect(x0, y0, x0 + W, y0 + H, ms.radius, ms.bg, angle=45)
    # barras de audio por detrás del contenido
    lay = Cv(W, H)
    eq_bars(lay, 0, 0, W, H, ms, seed)
    cv.comp(apply_mask(lay.im, rr_mask(P(W), P(H), P(ms.radius))), P(x0), P(y0), px=True)
    cv.rrect(x0, y0, x0 + W, y0 + H, ms.radius, outline=ms.stroke, width=0.6)
    tx = x0 + padL
    ty = y0 + padT
    face_name = "DejaVu" if ms.mono else "Bold"
    sub_face = "DejaVu" if ms.mono else "Regular"
    if tt:
        if ms.face == 6:
            cassette(cv, tx, ty, 130, 76, pr)
        else:
            vumeter(cv, tx, ty, 130, 76, vu, peak)
        icons.draw(cv, "close", tx + 130 + 4 + 13, ty + 38, 12, with_alpha(ms.icon, 0x8C), 1.4)
    else:
        aw = 58 if wide else 52
        acy = ty + toph / 2
        if ms.face == 8:
            orbit(cv, tx + aw / 2, acy, aw, pr, 0xFF000000 | (ms.bars[-1] & 0xFFFFFF), art)
        else:
            seed_, pal = ARTS[art]
            im = album(seed_, P(aw), pal)
            cv.comp(apply_mask(im, rr_mask(P(aw), P(aw), P(16 if wide else 26))), P(tx), P(ty + (toph - aw) / 2), px=True)
        col_x = tx + aw + 10
        ts, ss = (16, 13) if wide else (14, 12)
        colw = 130 if wide else 92
        cv.text(col_x, acy - 2, cv.ellip(title, ts, face_name, colw), ts, ms.title, face_name)
        cv.text(col_x, acy + ss + 3, cv.ellip(artist, ss, sub_face, colw), ss, ms.sub, sub_face)
        close_x = tx + inner_w - 13
        icons.draw(cv, "close", close_x, acy, 12, with_alpha(ms.icon, 0x8C), 1.4)
    # controles
    cy = ty + toph + ctl_h / 2
    if wide:
        bx = tx
        for i, n in enumerate(("prev", "pause", "next")):
            icons.draw(cv, n, bx + 19, cy, 16 if n != "pause" else 20, ms.icon)
            bx += 38 + 8
        lbl = "+  Abrir"
        lw = cv.text_w(lbl, 14, "Bold") + 32
        cv.rrect(tx + ctl_w - lw, cy - 17, tx + ctl_w, cy + 17, 17, fill=0x14FFFFFF, outline=0x40FFFFFF, width=1)
        cv.text(tx + ctl_w - lw / 2, cy + 5, lbl, 14, ms.title, "Bold", anchor="ms")
    else:
        cx0 = tx + (inner_w - ctl_w) / 2
        third = ctl_w / 3
        icons.draw(cv, "prev", cx0 + third * 0.5, cy, 18, ms.icon)
        icons.draw(cv, "pause", cx0 + third * 1.5, cy, 23, ms.icon)
        icons.draw(cv, "next", cx0 + third * 2.5, cy, 18, ms.icon)
    return cv.im, W + 2 * m, H + 2 * m


def wallpaper(wdp, hdp):
    cv = Cv(wdp, hdp, bg=0xFF07070A)
    W, H = cv.w, cv.h
    cv.comp(lin_grad(W, H, 0, 0, W, H, [0xFF14121C, 0xFF07070A, 0xFF0E1418]), 0, 0, px=True)
    cv.comp(rad_grad(W, H, W * 0.2, H * 0.15, W * 0.6, H * 0.5, [0x332B3A8C, 0x002B3A8C]), 0, 0, px=True)
    cv.comp(rad_grad(W, H, W * 0.85, H * 0.8, W * 0.6, H * 0.5, [0x2AF5A623, 0x00F5A623]), 0, 0, px=True)
    return cv
