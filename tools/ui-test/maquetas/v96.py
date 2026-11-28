# Maqueta v9.6: reproductor transparente (se ve el fondo del tema) y la línea de tiempo como anillo con
# la bolita de luz alrededor de la carátula redonda. Maqueta en PC, no captura del teléfono.
import math, sys
import numpy as np
from PIL import Image, ImageEnhance
from gfx import Cv, P, K, with_alpha, blend, lin_grad, rad_grad, rr_mask, apply_mask, downscale
from screens import SW, SH, WHITE, MUTED, album, ARTS, status_bar, gesture_bar, fmt
import icons
from v95 import rim_of, orb, frost, glass_pill, cluster, nav

def theme_backdrop(cv, art_idx):
    """Tema «Amanecer»: portada desenfocada teñida de violeta y rosa (como en su teléfono)."""
    W, H = cv.w, cv.h
    seed, pal = ARTS[art_idx]
    tiny = album(seed, 64, pal).convert("RGB").resize((10, 10), Image.BILINEAR)
    big = tiny.resize((96, 96), Image.BILINEAR).resize((W, H), Image.BILINEAR).convert("RGBA")
    cv.im.alpha_composite(big)
    cv.comp(lin_grad(W, H, 0, 0, W, H, [0x996A4BC0, 0x66B0506E, 0x99E08AB4]), 0, 0, px=True)
    cv.comp(lin_grad(W, H, 0, 0, 0, H, [0x14000000, 0x26000000, 0x40000000]), 0, 0, px=True)

def ring(cv, cx, cy, rr, frac, tint, energy=0.6, seeking=False, start=None, pos=0, dur=1, orb_r=0):
    cv.circle(cx, cy, rr, outline=0x40FFFFFF, width=2)
    if frac > 0:
        pts = [(cx + rr * math.cos(math.radians(-90 + 360 * frac * i / 80)), cy + rr * math.sin(math.radians(-90 + 360 * frac * i / 80))) for i in range(81)]
        cv.poly(pts, 0xF2FFFFFF, 2)
    a = math.radians(-90 + 360 * frac)
    bx, by = cx + math.cos(a) * rr, cy + math.sin(a) * rr
    hr = 12 + 18 * energy + (8 if seeking else 0)
    ha = min(255, 90 + 165 * energy + (60 if seeking else 0)) / 255
    cv.radial(bx, by, hr, hr, [with_alpha(blend(tint, 0xFFFFFFFF, 0.7), int(255 * ha)), with_alpha(tint, int(0xAA * ha)), with_alpha(tint, int(0x2A * ha)), with_alpha(tint, 0)], [0, 0.16, 0.5, 1])
    br = 7 if seeking else 5.5
    cv.circle(bx, by, br, fill=blend(tint, 0xFFFFFFFF, 0.6 + 0.35 * energy))
    cv.circle(bx - br * 0.3, by - br * 0.3, br * 0.35, fill=0xCCFFFFFF)
    cv.text(cx, cy + rr + 24, "%s  ·  %s" % (fmt(pos), fmt(dur)), 13, 0xD9FFFFFF, "Regular", anchor="ms")
    if seeking:
        cv.circle(cx, cy, orb_r, fill=0x8C000000)
        cv.text(cx, cy + 10, fmt(pos), 34, WHITE, "Light", anchor="ms")
        d = pos - start
        cv.text(cx, cy + 32, ("+" if d >= 0 else "−") + fmt(abs(d)), 14, WHITE, "Light", anchor="ms")

def screen(art=0, pos=15, dur=185, energy=0.7, seeking=False, start=None, vol=100, mode=1,
           title="A la niña que fui", artist="Artista de ejemplo", active=()):
    cv = Cv(SW, SH, bg=0xFF000000)
    theme_backdrop(cv, art)
    status_bar(cv)
    px0, px1 = 16, SW - 16
    nav_top = SH - 24 - 4 - 88
    panel_h = 8 + 40 + 10 + 36 + 4 + 20 + 16 + 56 + 8 + 56 + 18 + 72 + 14 + 42 + 18 + 4
    p_bottom = nav_top - 2 - 6
    p_top = p_bottom - panel_h
    st0, st1 = 40, p_top
    sh = st1 - st0
    D = min(sh * 0.70, (SW - 32) * 0.54)
    scy = st0 + sh / 2 - 12
    for k, d in enumerate((-1, 1)):
        orb(cv, SW / 2 + d * 0.80 * D, scy, D / 2 * 0.70, (art + d) % len(ARTS), alpha=0.70, label=["Luna", "Con la misma"][k])
    orb(cv, SW / 2, scy, D / 2, art)
    ring(cv, SW / 2, scy, D / 2 + 12, pos / dur, rim_of(ARTS[art]), energy, seeking, start, pos, dur, D / 2)
    y = p_top + 8
    x0 = px0 + 4
    lw = px1 - px0 - 4
    chip = "DMG Sound"
    cw = cv.text_w(chip, 13, "Regular") + 28
    frost(cv, x0, y + 5, x0 + cw, y + 35, 15)
    cv.text(x0 + cw / 2, y + 24.5, chip, 13, WHITE, "Regular", anchor="ms")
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
    cluster(cv, x0 + (lw - 200) / 2, y, True)
    y += 86
    names_t = ["shuffle", "repeat", "mic", "download", "mix", "party", "queue", "moon"]
    tw = lw / 8
    for i, n in enumerate(names_t):
        cx = x0 + tw * (i + 0.5)
        on = n in active
        icons.draw(cv, n, cx, y + 21, 19, WHITE if on else MUTED, 1.7)
        if on:
            cv.circle(cx, y + 21 + min(tw, 42) * 0.40, 2.2, fill=0xFFB64BFF)
    nav(cv, -1)
    gesture_bar(cv)
    return cv.im

def main(out):
    from make_all import phone
    gap = 26
    items = [(phone(screen()), "Reproduciendo"),
             (phone(screen(art=2, pos=118, dur=185, energy=1.0, seeking=True, start=15, vol=64, mode=2, active=("shuffle",))), "Arrastrando la bolita por el anillo")]
    ws = [im.size[0] / K for im, _ in items]
    hs = [im.size[1] / K for im, _ in items]
    W = sum(ws) + gap + 80
    H = max(hs) + 190
    cv = Cv(W, H, bg=0xFF060608)
    cv.text(40, 62, "DMG Sound 9.6", 30, 0xFFFFFFFF, "Bold")
    cv.text(40, 92, "Transparente sobre tu tema · el tiempo es un anillo con la bolita de luz alrededor de la carátula", 15, 0x99FFFFFF)
    x = 40
    for (im, cap), w, h in zip(items, ws, hs):
        cv.comp(im, x, 110)
        cv.text(x + w / 2, 110 + h + 22, cap, 15, 0xDDFFFFFF, "SemiBold", anchor="ms")
        x += w + gap
    cv.text(40, H - 22, "Maqueta en PC con la geometría del código (no es captura del teléfono). Portadas abstractas de ejemplo; fondo simulado del tema Amanecer.", 12, 0x66FFFFFF)
    downscale(cv.im).convert("RGB").save(out + "/10_v96.png", optimize=True)
    print(downscale(cv.im).size)

if __name__ == "__main__":
    main(sys.argv[1])
