# Maquetas v9.3: punto de luz que late con la música en la regla, ✕ en los minis y el icono nuevo.
import math, sys, types
import numpy as np
from PIL import Image, ImageDraw
from gfx import Cv, P, K, with_alpha, blend, apply_mask, rr_mask, downscale
from screens import SW, SH, panel, fmt
import v92, minis

def ripple(x, cx, amp, lam, env, ph):
    if amp == 0:
        return 0.0
    u = x - cx
    return amp * math.cos(2 * math.pi * u / lam) * math.sin(ph) * math.exp(-0.5 * (u / env) ** 2)

def ruler_light(cv, ru, ox, oy, w, pos, dur, energy=0.5, press=0.0, start=None, ph=math.pi / 2):
    a = ru
    cx = ox + w / 2
    ly = oy + 104
    pps = 5.0
    depth = 9 + 3 * press
    sigma = 26.0
    amp = 2.4 * energy
    lam, env = 22.0, 34.0
    dip = lambda x: depth * math.exp(-0.5 * ((x - cx) / sigma) ** 2) + ripple(x, cx, amp, lam, env, ph)
    al = min(255, 130 + 70 * energy + 55 * press) / 255
    cv.radial(cx, ly + depth, 80, 40, [with_alpha(a, int(0x70 * al)), with_alpha(a, int(0x22 * al)), with_alpha(a, 0)], [0, 0.45, 1])
    x0 = max(ox, cx + (0 - pos) * pps)
    x1 = min(ox + w, cx + (dur - pos) * pps)
    fade = 36 / w
    yc = ly + depth + ripple(cx, cx, amp, lam, env, ph)
    if x0 < cx:
        pts = [(x, ly + dip(x)) for x in np.arange(x0, cx, 0.5)] + [(cx, yc)]
        cv.poly_grad(pts, 2, [with_alpha(a, 0), with_alpha(a, 0x59), with_alpha(a, 0xCC), with_alpha(a, 0xCC)], [0, fade * 2, 0.5, 1], ox, ox + w)
    if x1 > cx:
        pts = [(cx, yc)] + [(x, ly + dip(x)) for x in np.arange(cx + 0.5, x1, 0.5)]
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
    # punto de luz
    hr = 13 + 20 * energy + 6 * press
    ha = min(255, 110 + 145 * energy + 60 * press) / 255
    hot = blend(a, 0xFFFFFFFF, 0.55)
    cv.radial(cx, yc, hr, hr, [with_alpha(hot, int(255 * ha)), with_alpha(a, int(0xAA * ha)), with_alpha(a, int(0x2A * ha)), with_alpha(a, 0)], [0, 0.16, 0.5, 1])
    cv.circle(cx, yc, 2.6 + 1.4 * energy + 0.8 * press, fill=blend(a, 0xFFFFFFFF, 0.7))
    cv.circle(cx, yc, 1.3, fill=0xFFFFFFFF)
    cv.text(cx, oy + 42, fmt(pos), 40, a, "Thin", anchor="ms")
    if press > 0 and start is not None:
        d = pos - start
        cv.text(cx, oy + 60, ("+" if d >= 0 else "−") + fmt(abs(d)), 12, with_alpha(a, 0xDD), "Medium", anchor="ms")
    else:
        cv.text(cx, oy + 60, "de %s  ·  −%s" % (fmt(dur), fmt(dur - pos)), 12, 0x80FFFFFF, "Regular", anchor="ms")

def main(out, icon_dir):
    W = 1180
    H = 940
    cv = Cv(W, H, bg=0xFF050506)
    cv.radial(W * 0.5, -40, W * 0.55, 380, [0x22FFFFFF, 0x00FFFFFF])
    cv.text(40, 62, "DMG Sound 9.3", 30, 0xFFFFFFFF, "Bold")
    cv.text(40, 92, "Punto de luz que late con la canción · botón para cerrar el mini · icono nuevo", 15, 0x99FFFFFF)
    # reglas
    pw = 352
    y = 120
    for cap, kw in (("Pasaje suave: la luz queda tenue y la cuerda casi quieta", dict(energy=0.15)),
                    ("Golpe de bajo: la luz se enciende y la cuerda vibra", dict(energy=1.0)),
                    ("Arrastrando: la luz crece y marca la diferencia", dict(energy=0.6, press=1.0, start=123, pos=161))):
        cv.text(40, y + 14, cap, 12, 0xCCFFFFFF, "SemiBold")
        sub = Cv(pw + 20, 200)
        v92.backdrop(sub, v92.GRA, pw + 20, 200)
        panel(sub, v92.GRA, 0, 0, pw, 176, 22)
        args = dict(pos=123, dur=223)
        args.update(kw)
        ruler_light(sub, v92.GRA.ruler, 18, 8, pw - 36, **args)
        cv.comp(apply_mask(sub.im.crop((0, 0, P(pw), P(176))), rr_mask(P(pw), P(176), P(22))), 40, y + 24)
        y += 214
    # minis con ✕
    x0 = 470
    cv.text(x0, 134, "Mini flotante con botón de cerrar (la música sigue; vuelve al salir otra vez de la app)", 12, 0xCCFFFFFF, "SemiBold")
    yy = 150
    for ms, kw in ((minis.MINIS[0], dict(pr=0.42, seed=3)),):
        pass
    gra = minis.MS("Grafito", [0xF516161A, 0xF5080809], 0x40B64BFF, 22, 0xFFFFFFFF, 0x8CFFFFFF, 0xFFFFFFFF, False,
                   [0x33B64BFF, 0xAAB64BFF], False, True, 8)
    items = [(gra, dict(pr=0.42, seed=3)), (minis.MINIS[3], dict(pr=0.35, seed=9)), (minis.MINIS[2], dict(pr=0.6, seed=7, art=1, title="Mar de fondo", artist="Ola Norte"))]
    pos = [(x0 - 10, 150), (x0 + 250, 150), (x0 - 10, 330)]
    for (ms, kw), (px, py) in zip(items, pos):
        im, w, h = minis.floating(ms, **kw)
        cv.comp(im, px, py)
    # icono nuevo
    ix, iy = 470, 560
    cv.text(ix, iy, "Icono de la app", 12, 0xCCFFFFFF, "SemiBold")
    home = Cv(660, 300)
    hw, hh = home.w, home.h
    from gfx import lin_grad, rad_grad
    home.comp(lin_grad(hw, hh, 0, 0, hw, hh, [0xFF1C2433, 0xFF0B0D14, 0xFF241A2E]), 0, 0, px=True)
    home.comp(rad_grad(hw, hh, hw * 0.75, hh * 0.2, hw * 0.5, hh * 0.6, [0x33F5A623, 0x00F5A623]), 0, 0, px=True)
    names = ["Cámara", "Fotos", "DMG Sound", "Mensajes", "Reloj", "Ajustes", "Notas", "Mapas"]
    sq = Image.open(icon_dir + "/prev_squircle.png").convert("RGBA")
    for i, n in enumerate(names):
        cx = 60 + (i % 4) * 160
        cy = 70 + (i // 4) * 160
        if n == "DMG Sound":
            ic = sq.resize((P(68), P(68)), Image.LANCZOS)
            home.rrect(cx - 34, cy - 34 + 3, cx + 34, cy + 34 + 3, 20, fill=0x80000000, blur=4)
            home.comp(ic, cx - 34, cy - 34)
            home.text(cx, cy + 56, n, 13, 0xFFFFFFFF, "SemiBold", anchor="ms")
        else:
            home.rrect(cx - 34, cy - 34, cx + 34, cy + 34, 20, fill=0x26FFFFFF, outline=0x1AFFFFFF, width=1)
            home.text(cx, cy + 56, n, 13, 0x99FFFFFF, "Regular", anchor="ms")
    cv.comp(apply_mask(home.im, rr_mask(home.w, home.h, P(22))), ix, iy + 14)
    cv.text(40, H - 18, "Maqueta dibujada en el PC con la geometría y los colores del código (no es una captura del teléfono).", 12, 0x66FFFFFF)
    downscale(cv.im).convert("RGB").save(out + "/07_v93.png", optimize=True)
    print(downscale(cv.im).size)

if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
