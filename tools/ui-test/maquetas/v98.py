# Maqueta v9.8: dos mandos circulares (Volumen y Sonido), botón de reproducir con haz de luz girando
# en el borde y karaoke solo con texto. Maqueta en PC con la geometría del código, no captura.
import math, sys
import numpy as np
from PIL import Image, ImageDraw
from gfx import Cv, P, K, with_alpha, blend, lin_grad, rr_mask, apply_mask, stops_eval, to_img, downscale
from screens import SW, SH, WHITE, MUTED, album, ARTS, status_bar, gesture_bar, fmt
import icons, v97
from v97 import tint_at, tint_fill, tint_edge, frost, nav, RAINBOW
from v95 import rim_of, orb
from v96 import theme_backdrop


def dial(cv, cx, cy, rad, label, value_text, frac, press=0.0):
    START, SWEEP = 135.0, 270.0
    # disco de vidrio
    D = P(2 * rad)
    g = lin_grad(D, D, 0, 0, 0, D, [0x2EFFFFFF, 0x0FFFFFFF])
    m = Image.new("L", (D, D), 0)
    ImageDraw.Draw(m).ellipse([0, 0, D - 1, D - 1], fill=255)
    cv.comp(apply_mask(g, m), P(cx - rad), P(cy - rad), px=True)
    cv.circle(cx, cy, rad, outline=0x45FFFFFF, width=1)
    ring = rad - 7
    # pista
    pts = [(cx + ring * math.cos(math.radians(START + SWEEP * i / 90)), cy + ring * math.sin(math.radians(START + SWEEP * i / 90))) for i in range(91)]
    cv.poly(pts, 0x38FFFFFF, 4)
    # arco con los colores del tema
    n = max(2, int(90 * max(frac, 0.02)))
    for i in range(n):
        f0, f1 = i / n, (i + 1) / n
        a0 = math.radians(START + SWEEP * frac * f0)
        a1 = math.radians(START + SWEEP * frac * f1)
        p0 = (cx + ring * math.cos(a0), cy + ring * math.sin(a0))
        p1 = (cx + ring * math.cos(a1), cy + ring * math.sin(a1))
        cv.poly([p0, p1], with_alpha(tint_at(frac * f0), 0xF2), 4)
    a = math.radians(START + SWEEP * frac)
    bx, by = cx + ring * math.cos(a), cy + ring * math.sin(a)
    t = tint_at(frac)
    gr = 11 + 5 * press
    cv.radial(bx, by, gr, gr, [with_alpha(blend(t, 0xFFFFFFFF, 0.7), 255), with_alpha(t, 0xAA), with_alpha(t, 0x2A), with_alpha(t, 0)], [0, 0.18, 0.55, 1])
    cv.circle(bx, by, 4 + press, fill=blend(t, 0xFFFFFFFF, 0.8))
    size = 20 if not value_text.isdigit() else 26
    cv.text(cx, cy - 5 + size * 0.36, value_text, size, WHITE, "Light", anchor="ms")
    cv.text(cx, cy + 20 + 4, label, 12, 0x99FFFFFF, "Regular", anchor="ms")


def play_beam(cv, cx, cy, rad, energy=0.7, ang=50.0):
    acc = v97.TC[0]
    cv.radial(cx, cy, rad * 1.45, rad * 1.45, [with_alpha(acc, 0), with_alpha(acc, 0), with_alpha(acc, int(0x4D * min(1, 0.4 + energy))), with_alpha(acc, 0)], [0, 0.68, 0.85, 1])
    cv.circle(cx, cy, rad, fill=0xFFFFFFFF)
    # haz: tramo corto muy brillante que recorre el borde
    W = P(2 * rad + 16)
    yy, xx = np.mgrid[0:W, 0:W].astype(np.float32)
    c0 = W / 2
    rel = (np.degrees(np.arctan2(yy - c0, xx - c0)) - ang) % 360 / 360
    col = stops_eval(rel, [0x00FFFFFF, with_alpha(acc, 0x33), 0xFFFFFFFF, with_alpha(tint_at(0.5), 0xCC), 0x00FFFFFF, 0x00FFFFFF],
                     [0, 0.06, 0.11, 0.17, 0.3, 1])
    dist = np.sqrt((xx - c0) ** 2 + (yy - c0) ** 2)
    sw = P(2.4 + 1.6 * energy)
    col[..., 3] *= np.clip(1 - np.abs(dist - P(rad + 1.6)) / (sw / 2), 0, 1)
    cv.comp(to_img(col), P(cx - rad - 8), P(cy - rad - 8), px=True)
    icons.draw(cv, "pause", cx, cy, rad * 0.68, 0xFF0A0A0B)


def cluster(cv, x0, y0, energy=0.7):
    w, h = 200, 72
    r = h / 2
    cv.rrect(x0, y0, x0 + w, y0 + h, r, fill=0x1A000000)
    cv.grad_rrect(x0, y0, x0 + w, y0 + h, r, [0x26FFFFFF, 0x0DFFFFFF])
    tint_fill(cv, x0, y0, x0 + w, y0 + h, r, 0x26)
    cv.rrect(x0, y0, x0 + w, y0 + h, r, outline=0x33FFFFFF, width=1)
    cy = y0 + h / 2
    side = (h - 12) / 2
    for k, x in enumerate((x0 + 6 + side, x0 + w - 6 - side)):
        D = P(2 * side)
        g = lin_grad(D, D, 0, 0, 0, D, [0x38FFFFFF, 0x14FFFFFF])
        m = Image.new("L", (D, D), 0)
        ImageDraw.Draw(m).ellipse([0, 0, D - 1, D - 1], fill=255)
        cv.comp(apply_mask(g, m), P(x - side), P(cy - side), px=True)
        cv.circle(x, cy, side, fill=with_alpha(tint_at(0.15 if k == 0 else 0.85), 0x26))
        cv.circle(x, cy, side, outline=0x40FFFFFF, width=1)
    icons.draw(cv, "prev", x0 + 6 + side, cy, 19, WHITE)
    icons.draw(cv, "next", x0 + w - 6 - side, cy, 19, WHITE)
    play_beam(cv, x0 + w / 2, cy, 31, energy)


def screen(art=0, pos=46, dur=185, vol=100, mode=1, selected=-1, karaoke=False,
           title="A la niña que fui", artist="Artista de ejemplo", active=("shuffle",)):
    cv = Cv(SW, SH, bg=0xFF000000)
    theme_backdrop(cv, art)
    status_bar(cv)
    px0, px1 = 16, SW - 16
    nav_top = SH - 24 - 4 - 88
    panel_h = 8 + 40 + 10 + 36 + 4 + 20 + 14 + 124 + 18 + 72 + 14 + 42 + 18 + 4
    p_top = nav_top - 2 - 6 - panel_h
    sh = p_top - 40
    D = min(sh * 0.70, (SW - 32) * 0.54)
    scy = 40 + sh / 2 - 12
    frac = pos / dur
    if karaoke:
        for i, (ln, big) in enumerate([("y me quedé mirando", False), ("a la niña que fui", True), ("sin saber qué decir", False)]):
            cv.text(SW / 2, 40 + sh * 0.35 + i * 46, ln, 24 if big else 19,
                    WHITE if big else 0x80FFFFFF, "Light" if not big else "SemiBold", anchor="ms")
        for i, (txt, on) in enumerate([("Karaoke · sin voz", True), ("Voz guía · baja", False)]):
            tw = cv.text_w(txt, 13, "SemiBold") + 28
            x = SW / 2 - (tw if i == 0 else -8) + (0 if i == 0 else 0)
            x0 = SW / 2 - 150 + i * 160
            frost(cv, x0, 48, x0 + tw, 48 + 32, 16)
            cv.text(x0 + tw / 2, 69, txt, 13, WHITE if on else MUTED, "SemiBold", anchor="ms")
    else:
        for k, d in enumerate((-1, 1)):
            orb(cv, SW / 2 + d * 0.80 * D, scy, D / 2 * 0.70, (art + d) % len(ARTS), alpha=0.70, label=["Luna", "Con la misma"][k])
        orb(cv, SW / 2, scy, D / 2, art)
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
        t = blend(rim_of(ARTS[art]), tint_at(frac), 0.5)
        cv.radial(bx, by, 25, 25, [with_alpha(blend(t, 0xFFFFFFFF, 0.7), 220), with_alpha(t, 0xAA), with_alpha(t, 0x2A), with_alpha(t, 0)], [0, 0.16, 0.5, 1])
        cv.circle(bx, by, 5.5, fill=blend(t, 0xFFFFFFFF, 0.85))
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
    y += 34
    dial(cv, SW / 2 - 69, y + 62, 62, "Volumen", str(vol), vol / 100)
    dial(cv, SW / 2 + 69, y + 62, 62, "Sonido", ["PURE", "HI-FI", "POWER"][mode], mode / 2)
    y += 138
    cluster(cv, x0 + (lw - 200) / 2, y)
    y += 86
    names_t = ["shuffle", "repeat", "mic", "download", "mix", "party", "queue", "moon"]
    tw2 = lw / 8
    for i, n in enumerate(names_t):
        cx = x0 + tw2 * (i + 0.5)
        on = n in active or (karaoke and n == "mic")
        icons.draw(cv, n, cx, y + 21, 19, WHITE if on else MUTED, 1.7)
        if on:
            cv.circle(cx, y + 21 + min(tw2, 42) * 0.40, 2.2, fill=v97.TC[0])
    nav(cv, selected, bar_base=SH - 6)
    gesture_bar(cv)
    return cv.im


def main(out):
    from make_all import phone
    ims = []
    v97.TC = list(RAINBOW)
    ims.append((phone(screen(selected=1)), "Mandos circulares y botón con haz de luz"))
    v97.TC = [0xFF00E0C6, 0xFFFF2D87]
    ims.append((phone(screen(art=2, vol=64, mode=2, selected=0)), "Con tus colores"))
    v97.TC = [0xFFFFB300]
    ims.append((phone(screen(art=4, vol=80, mode=0, karaoke=True, selected=2, active=())), "Karaoke solo con texto"))
    gap = 26
    ws = [im.size[0] / K for im, _ in ims]
    hs = [im.size[1] / K for im, _ in ims]
    W = sum(ws) + gap * 2 + 80
    H = max(hs) + 190
    cv = Cv(W, H, bg=0xFF060608)
    cv.text(40, 62, "DMG Sound 9.8", 30, 0xFFFFFFFF, "Bold")
    cv.text(40, 92, "Volumen y Sonido como mandos circulares · el borde del botón brilla como un haz de luz · karaoke sin iconos", 15, 0x99FFFFFF)
    x = 40
    for (im, cap), w, h in zip(ims, ws, hs):
        cv.comp(im, x, 110)
        cv.text(x + w / 2, 110 + h + 22, cap, 15, 0xDDFFFFFF, "SemiBold", anchor="ms")
        x += w + gap
    cv.text(40, H - 22, "Maqueta en PC con la geometría del código (no es captura del teléfono). Portadas abstractas de ejemplo.", 12, 0x66FFFFFF)
    downscale(cv.im).convert("RGB").save(out + "/12_v98.png", optimize=True)
    print(downscale(cv.im).size)


if __name__ == "__main__":
    main(sys.argv[1])
