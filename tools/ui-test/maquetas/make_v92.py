import sys
from gfx import Cv, P, K, with_alpha, downscale, rr_mask, apply_mask
from screens import SW, SH
from make_all import phone, sheet
import v92

OUT = sys.argv[1]
FOOT = "Maqueta dibujada en el PC con la geometría y los colores del código de la v9.2 (no es una captura del teléfono). Portadas abstractas de ejemplo."
if "1" in sys.argv[2:]:
    sheet("DMG Sound 9.2 · Grafito",
          "Grafito y negro, brillo violeta en lo activo como en tu referencia, y la regla ámbar donde va sonando",
          [(phone(v92.screen_now(v92.GRA)), "Suena"),
           (phone(v92.screen_library(v92.GRA)), "Música (menú con píldora activa)"),
           (phone(v92.screen_now(v92.GRA, pos=161, press=1.0, start=123, active=("shuffle", "mic"), dmg_on=False)), "Arrastrando · karaoke activo · DMG apagado")],
          FOOT, "05_grafito.png")
if "2" in sys.argv[2:]:
    W = 420
    rows = [0, 1, 2]
    H = 120 + 3 * 92 + 120 + 40
    cv = Cv(W, H, bg=0xFF050506)
    cv.text(24, 50, "Barra de abajo", 26, 0xFFFFFFFF, "Bold")
    cv.text(24, 74, "La pestaña activa se desliza en su píldora violeta", 13, 0x99FFFFFF)
    y = 96
    for sel in rows:
        sub = Cv(SW, 100)
        v92.backdrop(sub, v92.GRA, SW, 100)
        # nav_bar dibuja en la parte baja de la pantalla: se usa un lienzo de pantalla y se recorta
        scr = Cv(SW, SH)
        v92.backdrop(scr, v92.GRA)
        v92.nav_bar(scr, v92.GRA, sel)
        crop = scr.im.crop((0, P(SH - 24 - 4 - 88 - 4), P(SW), P(SH - 24)))
        cv.comp(crop, (W - SW) / 2, y)
        y += 92
    cv.text(24, y + 22, "Herramientas en riel · activas con anillo violeta", 13, 0xCCFFFFFF, "SemiBold")
    scr = Cv(SW, 90)
    v92.backdrop(scr, v92.GRA, SW, 90)
    v92.panel(scr, v92.GRA, 16, 6, SW - 16, 84, 22) if hasattr(v92, "panel") else None
    names = ["shuffle", "repeat", "mic", "download", "mix", "party", "queue", "moon"]
    ix0, ix1 = 34, SW - 34
    v92.rail(scr, ix0, 24, ix1, 66, [2 / 8, 5 / 8])
    import icons
    tw = (ix1 - ix0) / 8
    for i, n in enumerate(names):
        cx = ix0 + tw * (i + 0.5)
        on = n in ("shuffle", "mic", "moon")
        if on:
            v92.ring(scr, cx, 45, min(tw, 42) * 0.40, v92.GRA.accent)
        icons.draw(scr, n, cx, 45, 19, 0xFFFFFFFF if on else 0x99FFFFFF, 1.7)
    cv.comp(scr.im, (W - SW) / 2, y + 30)
    cv.text(24, H - 14, "Maqueta en PC (no es captura del teléfono).", 11, 0x66FFFFFF)
    downscale(cv.im).convert("RGB").save(OUT + "/06_barra_y_riel.png", optimize=True)
    print("06", downscale(cv.im).size)
