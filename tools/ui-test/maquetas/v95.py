# Maquetas v9.5: vidrio minimalista (referencia naranja), carátulas en esfera, barra inferior tipo «Light».
# Copia la geometría y colores del código (ArtBackdrop, Orb, GlassPill, TimelineSeek, PlayerSkin.cluster/
# frost, RainbowTabBar.drawPill). Maqueta en PC, no captura del teléfono.
import math, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageEnhance
from gfx import Cv, P, K, argb, with_alpha, blend, lin_grad, rad_grad, rr_mask, apply_mask, downscale, stops_eval, to_img
from screens import SW, SH, WHITE, MUTED, album, ARTS, status_bar, gesture_bar, fmt, header_icons
import icons

def rim_of(seed_pal):
    seed, pal = seed_pal
    im = album(seed, 48, pal).convert("RGB")
    a = np.asarray(im).reshape(-1, 3).astype(np.float32)
    import colorsys
    hsv = np.array([colorsys.rgb_to_hsv(*(p / 255)) for p in a])
    w = hsv[:, 1] * hsv[:, 2] + 0.02
    avg = (a * w[:, None]).sum(0) / w.sum()
    h, s, v = colorsys.rgb_to_hsv(*(avg / 255))
    r, g, b = colorsys.hsv_to_rgb(h, max(s, 0.55), max(v, 0.75))
    return 0xFF000000 | (int(r * 255) << 16) | (int(g * 255) << 8) | int(b * 255)

def backdrop(cv, art_idx):
    W, H = cv.w, cv.h
    seed, pal = ARTS[art_idx]
    tiny = album(seed, 64, pal).convert("RGB").resize((12, 12), Image.BILINEAR)
    mid = tiny.resize((96, 96), Image.BILINEAR)
    mid = ImageEnhance.Color(mid).enhance(1.35)
    ox, oy = W // 6, H // 8
    big = mid.resize((W + 2 * ox, H + 2 * oy), Image.BILINEAR).crop((ox, oy, ox + W, oy + H)).convert("RGBA")
    cv.im.alpha_composite(big)
    cv.comp(rad_grad(W, H, W * 0.55, -H * 0.02, max(W, H) * 0.6, max(W, H) * 0.6, [0x33FFFFFF, 0x0AFFFFFF, 0x00FFFFFF], [0, 0.45, 1]), 0, 0, px=True)
    cv.comp(lin_grad(W, H, 0, 0, 0, H, [0x33000000, 0x4D000000, 0xB3000000, 0xE6000000], [0, 0.35, 0.75, 1]), 0, 0, px=True)

def orb(cv, cx, cy, rad, art_idx, alpha=1.0, label=None):
    rim = rim_of(ARTS[art_idx % len(ARTS)])
    a = int(255 * alpha)
    cv.radial(cx, cy + rad * 0.1, rad * 1.25, rad * 1.25, [with_alpha(rim, a * 0x55 // 255), with_alpha(rim, a * 0x55 // 255), with_alpha(rim, a * 0x14 // 255), with_alpha(rim, 0)], [0, 0.72, 0.88, 1])
    seed, pal = ARTS[art_idx % len(ARTS)]
    D = P(2 * rad)
    im = album(seed, D, pal)
    m = Image.new("L", (D, D), 0)
    ImageDraw.Draw(m).ellipse([0, 0, D - 1, D - 1], fill=int(255 * alpha))
    lay = Image.new("RGBA", (D, D), (0, 0, 0, 0))
    lay.alpha_composite(apply_mask(im, m))
    yy, xx = np.mgrid[0:D, 0:D].astype(np.float32)
    c0 = D / 2
    d = np.sqrt((xx - c0) ** 2 + (yy - c0) ** 2) / (D / 2)
    inside = (d <= 1).astype(np.float32)
    vig = stops_eval(d, [0x00000000, 0x00000000, with_alpha(0xFF000000, a * 0x70 // 255)], [0, 0.55, 1]); vig[..., 3] *= inside
    lay.alpha_composite(to_img(vig))
    d2 = np.sqrt((xx - c0) ** 2 + (yy - (c0 + D * 0.06)) ** 2) / (D / 2 * 1.04)
    rimg = stops_eval(d2, [0x00000000, with_alpha(rim, a * 0x20 // 255), with_alpha(rim, a * 0xC8 // 255)], [0.62, 0.86, 1]); rimg[..., 3] *= inside
    lay.alpha_composite(to_img(rimg))
    d3 = np.sqrt((xx - (c0 - D * 0.19)) ** 2 + (yy - (c0 - D * 0.23)) ** 2) / (D / 2 * 0.55)
    sp = stops_eval(d3, [with_alpha(0xFFFFFFFF, a * 0x40 // 255), 0x00FFFFFF]); sp[..., 3] *= inside
    lay.alpha_composite(to_img(sp))
    cv.comp(lay, P(cx - rad), P(cy - rad), px=True)
    # arco de luz
    pts = [(cx + (rad * 0.94) * math.cos(math.radians(t)), cy + (rad * 0.94) * math.sin(math.radians(t))) for t in np.linspace(200, 255, 20)]
    cv.poly(pts, with_alpha(0xFFFFFFFF, a * 0x8C // 255), max(1.0, rad * 0.035))
    if label:
        cv.text(cx, cy + rad * 0.62, label, 11, with_alpha(0xFFFFFFFF, int(0xE6 * alpha)), "Medium", anchor="ms")

def frost(cv, x0, y0, x1, y1, r):
    cv.grad_rrect(x0, y0, x1, y1, r, [0x33FFFFFF, 0x14FFFFFF])
    W, H = P(x1) - P(x0), P(y1) - P(y0)
    e = lin_grad(W, H, 0, 0, 0, H, [0x80FFFFFF, 0x26FFFFFF])
    em = Image.new("L", (W, H), 0)
    ImageDraw.Draw(em).rounded_rectangle([0, 0, W - 1, H - 1], radius=P(r), outline=255, width=max(1, P(1)))
    cv.comp(apply_mask(e, em), P(x0), P(y0), px=True)

def glass_pill(cv, x0, y0, w, label, frac, value_text, dots=7):
    h = 56
    p = 4
    rx0, ry0, rx1, ry1 = x0 + p, y0 + p, x0 + w - p, y0 + h - p
    rad = (ry1 - ry0) / 2
    cv.grad_rrect(rx0, ry0, rx1, ry1, rad, [0x2EFFFFFF, 0x12FFFFFF])
    W, H = P(rx1) - P(rx0), P(ry1) - P(ry0)
    def edge(x1, cols):
        Wd = P(x1) - P(rx0)
        e = lin_grad(Wd, H, 0, 0, 0, H, cols)
        em = Image.new("L", (Wd, H), 0)
        ImageDraw.Draw(em).rounded_rectangle([0, 0, Wd - 1, H - 1], radius=P(rad), outline=255, width=max(1, P(1)))
        cv.comp(apply_mask(e, em), P(rx0), P(ry0), px=True)
    edge(rx1, [0x59FFFFFF, 0x14FFFFFF])
    hh = ry1 - ry0
    maxv = max(cv.text_w(v, 16, "Regular") for v in (["100"] if dots == 7 else ["PURE", "HI-FI", "POWER"]))
    left = rx0 + 16 + cv.text_w(label, 16, "Regular") + 14
    right = rx1 - 16 - maxv - 14
    cx = left + (right - left) * frac
    if frac > 0:
        fr = rx1 + p if frac >= 1 else min(rx1, max(rx0 + hh, cx + 14))
        fr = min(rx1, fr)
        cv.grad_rrect(rx0, ry0, fr, ry1, rad, [0x66FFFFFF, 0x2EFFFFFF])
        edge(fr, [0xB3FFFFFF, 0x33FFFFFF])
    cy = y0 + h / 2
    lx = left + (right - left) * 0.06
    rxx = left + (right - left) * 0.94
    for i in range(dots):
        x = lx + (rxx - lx) * i / (dots - 1)
        if abs(x - cx) < 8:
            continue
        cv.circle(x, cy, 1.8, fill=0x59FFFFFF)
    cv.rrect(cx - 1, cy - 9, cx + 1, cy + 9, 1, fill=0xFFFFFFFF)
    cv.text(rx0 + 16, cy + 5.6, label, 16, WHITE, "Regular")
    cv.text(rx1 - 16, cy + 5.6, value_text, 16, WHITE, "Regular", anchor="rs")

def cluster(cv, x0, y0, playing=True):
    w, h = 200, 72
    r = h / 2
    cv.rrect(x0, y0, x0 + w, y0 + h, r, fill=0x1A000000)
    cv.grad_rrect(x0, y0, x0 + w, y0 + h, r, [0x26FFFFFF, 0x0DFFFFFF])
    cv.rrect(x0, y0, x0 + w, y0 + h, r, outline=0x33FFFFFF, width=1)
    cy = y0 + h / 2
    side = (h - 12) / 2
    for x in (x0 + 6 + side, x0 + w - 6 - side):
        cv.ellipse(x - side, cy - side, x + side, cy + side, fill=None)
        W = P(2 * side)
        g = lin_grad(W, W, 0, 0, 0, W, [0x38FFFFFF, 0x14FFFFFF])
        m = Image.new("L", (W, W), 0); ImageDraw.Draw(m).ellipse([0, 0, W - 1, W - 1], fill=255)
        cv.comp(apply_mask(g, m), P(x - side), P(cy - side), px=True)
        cv.circle(x, cy, side, outline=0x40FFFFFF, width=1)
    cv.circle(x0 + w / 2, cy + 3, side + 10, fill=0x40000000, blur=4)
    cv.circle(x0 + w / 2, cy, side + 4, fill=0xFFFFFFFF)
    icons.draw(cv, "prev", x0 + 6 + side, cy, 19, WHITE)
    icons.draw(cv, "next", x0 + w - 6 - side, cy, 19, WHITE)
    icons.draw(cv, "pause" if playing else "play", x0 + w / 2, cy, 23, 0xFF0A0A0B)

def timeline(cv, x0, y0, w, h, pos, dur, tint, energy=0.6, dragging=False, start=None):
    x = x0 + w - 22
    top, bot = y0 + 6, y0 + h - 6
    y = top + (bot - top) * pos / dur
    cv.line(x, top, x, bot, 0x4DFFFFFF, 2)
    cv.line(x, top, x, y, 0xFFFFFFFF, 2)
    cv.text(x - 10, top + 12, fmt(start if dragging else pos), 13, 0xE6FFFFFF, "Regular", anchor="rs")
    cv.text(x - 10, bot - 3, fmt(dur), 13, 0xE6FFFFFF, "Regular", anchor="rs")
    hr = 12 + 18 * energy + (8 if dragging else 0)
    ha = min(255, 90 + 165 * energy + (60 if dragging else 0)) / 255
    cv.radial(x, y, hr, hr, [with_alpha(blend(tint, 0xFFFFFFFF, 0.7), int(255 * ha)), with_alpha(tint, int(0xAA * ha)), with_alpha(tint, int(0x2A * ha)), with_alpha(tint, 0)], [0, 0.16, 0.5, 1])
    br = 7 if dragging else 5.5
    cv.circle(x, y, br, fill=blend(tint, 0xFFFFFFFF, 0.6 + 0.35 * energy))
    cv.circle(x - br * 0.3, y - br * 0.3, br * 0.35, fill=0xCCFFFFFF)
    if dragging:
        t, d = fmt(pos), ("+" if pos >= start else "−") + fmt(abs(pos - start))
        bw = max(cv.text_w(t, 15, "Medium"), cv.text_w(d, 11, "Medium") * 0.75) + 16
        bh = 46
        bx = max(x0, x - 10 - bw)
        by = y - bh / 2
        cv.rrect(bx, by, bx + bw, by + bh, bh / 2, fill=0x59000000)
        cv.rrect(bx, by, bx + bw, by + bh, bh / 2, fill=0x26FFFFFF, outline=0x4DFFFFFF, width=1)
        cv.text(bx + bw / 2, by + 21, t, 15, WHITE, "Medium", anchor="ms")
        cv.text(bx + bw / 2, by + 37, d, 11, WHITE, "Medium", anchor="ms")

def knob(cv, x, y, rad):
    cv.radial(x, y + 5, rad * 1.25, rad * 1.25, [0x66000000, 0x66000000, 0x00000000], [0, 0.7, 1])
    D = P(2 * rad)
    yy, xx = np.mgrid[0:D, 0:D].astype(np.float32)
    c0 = D / 2
    d = np.sqrt((xx - (c0 - rad * 0.2 * K)) ** 2 + (yy - (c0 - rad * 0.35 * K)) ** 2) / (rad * 1.2 * K)
    body = stops_eval(d, [0x4DFFFFFF, 0x1AFFFFFF, 0x2EFFFFFF], [0, 0.65, 1])
    dd = np.sqrt((xx - c0) ** 2 + (yy - c0) ** 2)
    body[..., 3] *= np.clip(c0 - dd, 0, 1)
    cv.comp(to_img(body), P(x - rad), P(y - rad), px=True)
    cv.radial(x, y, rad * 0.75, rad * 0.75, [0x40FFFFFF, 0x00FFFFFF])
    # borde con barrido: brillos a 45° y 225°
    W = P(2 * rad + 4)
    yy, xx = np.mgrid[0:W, 0:W].astype(np.float32)
    c0 = W / 2
    ang = (np.degrees(np.arctan2(yy - c0, xx - c0)) - 45) % 360 / 360
    col = stops_eval(ang, [0xE6FFFFFF, 0x33FFFFFF, 0xE6FFFFFF, 0x33FFFFFF, 0xE6FFFFFF], [0, 0.25, 0.5, 0.75, 1])
    dist = np.sqrt((xx - c0) ** 2 + (yy - c0) ** 2)
    col[..., 3] *= np.clip(1 - np.abs(dist - P(rad - 0.7)) / (P(1.4) / 2), 0, 1)
    cv.comp(to_img(col), P(x - rad - 2), P(y - rad - 2), px=True)
    pts = [(x + (rad - 4.5) * math.cos(math.radians(t)), y + (rad - 4.5) * math.sin(math.radians(t))) for t in np.linspace(15, 85, 20)]
    cv.poly(pts, 0x4DFFFFFF, 3)

def nav(cv, selected=-1, y0=None, w_view=None):
    w = w_view or min(SW - 20, 360)
    vx = (SW - w) / 2
    h = 88
    y0 = y0 if y0 is not None else SH - 24 - 4 - h
    cy = y0 + h / 2
    labels = ["Buscar", "Música", "Sonido"]
    ics = ["search", "library", "sliders"]
    base = 58
    widths = []
    for i, l in enumerate(labels):
        act = 1.0 if i == selected else 0.0
        widths.append(base + (6 + cv.text_w(l, 16, "Regular") + 22) * act)
    total = sum(widths)
    xs = []
    x = vx + (w - total) / 2
    for wi in widths:
        xs.append(x); x += wi
    left = max(vx + 11, xs[0] - 8)
    right = min(vx + w - 11, xs[-1] + widths[-1] + 8)
    capH = 54
    r = capH / 2
    cv.rrect(left, cy - r + 3, right, cy + r + 3, r, fill=0x33000000, blur=3)
    cv.rrect(left, cy - r, right, cy + r, r, fill=0x26000000)
    cv.grad_rrect(left, cy - r, right, cy + r, r, [0x33FFFFFF, 0x12FFFFFF])
    W, H = P(right) - P(left), P(2 * r)
    e = lin_grad(W, H, 0, 0, 0, H, [0x73FFFFFF, 0x14FFFFFF])
    em = Image.new("L", (W, H), 0)
    ImageDraw.Draw(em).rounded_rectangle([0, 0, W - 1, H - 1], radius=P(r), outline=255, width=max(1, P(1)))
    cv.comp(apply_mask(e, em), P(left), P(cy - r), px=True)
    if selected >= 0:
        knob(cv, xs[selected] + base / 2, cy, 32)
    for i in range(3):
        on = i == selected
        icons.draw(cv, ics[i], xs[i] + base / 2, cy, 22, WHITE if on else 0x99FFFFFF, 1.9)
        if on:
            cv.text(xs[i] + base + 4, cy + 5.8, labels[i], 16, 0xF2FFFFFF, "Regular")

def screen_now(art=0, pos=123, dur=223, energy=0.6, dragging=False, start=None, vol=54, mode=2,
               title="Luz de medianoche", artist="DMG Sessions", active=("shuffle",)):
    cv = Cv(SW, SH, bg=0xFF000000)
    backdrop(cv, art)
    status_bar(cv)
    px0, px1 = 16, SW - 16
    nav_top = SH - 24 - 4 - 88
    # panel
    left_w = (px1 - px0) - 84
    title_lines = 1 if cv.text_w(title, 30, "Light") < left_w - 6 else 2
    panel_h = 8 + 40 + 10 + 36 * title_lines + 4 + 20 + 16 + 56 + 8 + 56 + 18 + 72 + 14 + 42 + 18 + 4
    p_bottom = nav_top - 2 - 6
    p_top = p_bottom - panel_h
    # carátulas en esfera
    st0, st1 = 40, p_top
    D = min((st1 - st0) * 0.86, (SW - 32) * 0.56)
    scy = (st0 + st1) / 2
    names = ["Cinta vieja", "Mar de fondo"]
    for k, d in enumerate((-1, 1)):
        rad = D / 2 * 0.70
        orb(cv, SW / 2 + d * 0.80 * D, scy, rad, (art + d) % len(ARTS), alpha=0.70, label=names[k])
    orb(cv, SW / 2, scy, D / 2, art)
    y = p_top + 8
    x0 = px0 + 4
    chip = "DMG Sound"
    cw = cv.text_w(chip, 13, "Regular") + 28
    frost(cv, x0, y + 5, x0 + cw, y + 35, 15)
    cv.text(x0 + cw / 2, y + 24.5, chip, 13, WHITE, "Regular", anchor="ms")
    icons.draw(cv, "heart", x0 + left_w - 24, y + 20, 19, MUTED, 1.7)
    y += 40 + 10
    if title_lines == 1:
        cv.text(x0 + 2, y + 28, title, 30, WHITE, "Light")
    else:
        words = title.split(); l1 = ""
        for wd in words:
            if cv.text_w((l1 + " " + wd).strip(), 30, "Light") < left_w - 6: l1 = (l1 + " " + wd).strip()
            else: break
        cv.text(x0 + 2, y + 28, l1, 30, WHITE, "Light")
        cv.text(x0 + 2, y + 28 + 33, title[len(l1):].strip(), 30, WHITE, "Light")
    y += 36 * title_lines + 4
    cv.text(x0 + 2, y + 15, artist, 15, 0x99FFFFFF, "Regular")
    y += 20 + 16
    glass_pill(cv, x0, y, left_w, "Volumen", vol / 100, str(vol))
    y += 56 + 8
    glass_pill(cv, x0, y, left_w, "Sonido", mode / 2, ["PURE", "HI-FI", "POWER"][mode], dots=6)
    y += 56 + 18
    cluster(cv, x0 + (left_w - 200) / 2, y, True)
    y += 72
    tl_top = p_top + 8
    timeline(cv, px1 - 84, tl_top, 84, y - tl_top, pos, dur, rim_of(ARTS[art]), energy, dragging, start)
    y += 14
    names_t = ["shuffle", "repeat", "mic", "download", "mix", "party", "queue", "moon"]
    tw = (px1 - px0 - 4) / 8
    for i, n in enumerate(names_t):
        cx = x0 + tw * (i + 0.5)
        on = n in active
        icons.draw(cv, n, cx, y + 21, 19, WHITE if on else MUTED, 1.7)
        if on:
            cv.circle(cx, y + 21 + min(tw, 42) * 0.40, 2.2, fill=0xFFB64BFF)
    nav(cv, -1)
    gesture_bar(cv)
    return cv.im

def screen_library():
    cv = Cv(SW, SH, bg=0xFF000000)
    W, H = cv.w, cv.h
    cv.comp(lin_grad(W, H, 0, 0, 0, H, [0xFF0B0B0C, 0xFF000000]), 0, 0, px=True)
    cv.comp(rad_grad(W, H, W * 0.82, -H * 0.05, max(W, H) * 0.75, max(W, H) * 0.75, [0x1AFFFFFF, 0x08FFFFFF, 0x00FFFFFF], [0, 0.45, 1]), 0, 0, px=True)
    status_bar(cv)
    header_icons(cv)
    cv.text(16, 32 + 50, "Música", 32, WHITE, "Bold")
    segs = ["Favoritos", "Descargas", "Playlists", "Recientes", "Mi música"]
    x = 16
    for i, sg in enumerate(segs):
        w = cv.text_w(sg, 14, "SemiBold") + 32
        if i == 0:
            frost(cv, x, 98, x + w, 134, 18)
            cv.text(x + w / 2, 121, sg, 14, WHITE, "SemiBold", anchor="ms")
        else:
            cv.rrect(x, 98, x + w, 134, 18, fill=0x12FFFFFF)
            cv.text(x + w / 2, 121, sg, 14, MUTED, "SemiBold", anchor="ms")
        x += w + 8
    songs = [("Luz de medianoche", "DMG Sessions", 0), ("Mar de fondo", "Ola Norte", 1),
             ("Neón en la lluvia", "Ciudad Violeta", 2), ("Grafito", "Estudio 9", 3),
             ("Cinta vieja", "Los del Casete", 4), ("Amanecer en ámbar", "DMG Sessions", 0)]
    y = 146
    songs = songs[:5]
    for i, (t, a, ai) in enumerate(songs):
        cv.rrect(16, y, SW - 16, y + 92, 16, fill=0x14FFFFFF)
        orb(cv, 16 + 8 + 38, y + 46, 38, ai)
        cv.text(16 + 8 + 84 + 12, y + 42, t, 16, WHITE, "SemiBold")
        cv.text(16 + 8 + 84 + 12, y + 62, a, 13, MUTED, "Regular")
        icons.draw(cv, "download", SW - 16 - 4 - 40 - 20, y + 46, 18, MUTED, 1.6)
        cv.circle(SW - 16 - 4 - 20, y + 40, 1.8, fill=MUTED); cv.circle(SW - 16 - 4 - 20, y + 46, 1.8, fill=MUTED); cv.circle(SW - 16 - 4 - 20, y + 52, 1.8, fill=MUTED)
        y += 98
    nav_top = SH - 24 - 4 - 88
    my = nav_top - 2 - 76
    frost(cv, 12, my, SW - 12, my + 76, 30)
    orb(cv, 12 + 10 + 30, my + 38, 30, 0)
    cv.text(12 + 82, my + 34, "Luz de medianoche", 15, WHITE, "Bold")
    cv.text(12 + 82, my + 52, "DMG Sessions", 12, MUTED, "Regular")
    icons.draw(cv, "pause", SW - 12 - 6 - 23, my + 38, 19, WHITE)
    ru = 0xFFF5C542
    left, right = 32, SW - 32
    ly = my + 76 - 5
    xx = left + (right - left) * 0.55
    dip = lambda v: 3 * math.exp(-0.5 * ((v - xx) / 9) ** 2)
    cv.radial(xx, ly + 3, 31, 11, [with_alpha(ru, 0x80), with_alpha(ru, 0x20), with_alpha(ru, 0)], [0, 0.5, 1])
    cv.poly([(v, ly + dip(v)) for v in np.arange(left, xx, 1.0)] + [(xx, ly + 3)], with_alpha(ru, 0xE6), 1.5)
    cv.poly([(xx, ly + 3)] + [(v, ly + dip(v)) for v in np.arange(xx + 1, right, 1.0)], 0x40FFFFFF, 1.5)
    cv.circle(xx, ly + 2.5, 2.6, fill=0xFFFFFFFF)
    nav(cv, 1)
    gesture_bar(cv)
    return cv.im

def main(out):
    from make_all import phone
    gap = 26
    items = [(phone(screen_now()), "Suena"), (phone(screen_library()), "Música"),
             (phone(screen_now(art=2, pos=71, dur=198, title="Neón en la lluvia", artist="Ciudad Violeta", vol=72, mode=1,
                               energy=0.95, dragging=True, start=45, active=("shuffle", "mic"))), "Arrastrando la línea de tiempo")]
    ws = [im.size[0] / K for im, _ in items]
    hs = [im.size[1] / K for im, _ in items]
    W = sum(ws) + gap * 2 + 80
    H = max(hs) + 190 + 200
    cv = Cv(W, H, bg=0xFF060608)
    cv.radial(W * 0.5, -40, W * 0.55, 380, [0x22FFFFFF, 0x00FFFFFF])
    cv.text(40, 62, "DMG Sound 9.5 · vidrio", 30, 0xFFFFFFFF, "Bold")
    cv.text(40, 92, "Fondo con la portada difuminada, carátulas en esfera, píldoras de vidrio, línea de tiempo vertical y barra tipo «Light»", 15, 0x99FFFFFF)
    x = 40
    for (im, cap), w, h in zip(items, ws, hs):
        cv.comp(im, x, 110)
        cv.text(x + w / 2, 110 + h + 22, cap, 15, 0xDDFFFFFF, "SemiBold", anchor="ms")
        x += w + gap
    # barra inferior en sus tres estados
    y = 110 + max(hs) + 50
    cv.text(40, y, "Barra de abajo: la burbuja de vidrio se desliza y muestra el nombre", 14, 0xCCFFFFFF, "SemiBold")
    for k, sel in enumerate((0, 1, 2)):
        sub = Cv(SW, 96, bg=0xFF0B0B0D)
        nav(sub, sel, y0=4)
        cv.comp(apply_mask(sub.im, rr_mask(sub.w, sub.h, P(20))), 40 + k * (SW + 30), y + 14)
    cv.text(40, H - 22, "Maqueta dibujada en el PC con la geometría y los colores del código de la v9.5 (no es una captura del teléfono). Portadas abstractas de ejemplo.", 12, 0x66FFFFFF)
    downscale(cv.im).convert("RGB").save(out + "/09_v95_vidrio.png", optimize=True)
    print(downscale(cv.im).size)

if __name__ == "__main__":
    main(sys.argv[1])
