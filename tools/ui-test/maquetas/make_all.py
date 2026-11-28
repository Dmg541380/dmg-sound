import sys
from PIL import Image, ImageDraw
from gfx import Cv, P, K, argb, with_alpha, rr_mask, apply_mask, font, downscale
from screens import screen_now, screen_library, screen_settings, OBS, NEON, GLA, SW, SH, ruler, panel, mini_player, Skin
from minis import MINIS, floating, wallpaper

OUT = sys.argv[1] if len(sys.argv) > 1 else "."
RUN = sys.argv[2:] if __name__ == "__main__" else []
BG = 0xFF060608


def phone(img):
    """Marco de teléfono alrededor de una pantalla (K px/dp)."""
    b = 9
    w, h = img.size
    cv = Cv(SW + 2 * b + 40, SH + 2 * b + 40)
    ox, oy = 20, 20
    cv.rrect(ox + 4, oy + 16, ox + SW + 2 * b - 4, oy + SH + 2 * b + 10, 50, fill=0xCC000000, blur=12)
    cv.rrect(ox, oy, ox + SW + 2 * b, oy + SH + 2 * b, 50, fill=0xFF0B0B0D)
    cv.rrect(ox, oy, ox + SW + 2 * b, oy + SH + 2 * b, 50, outline=0xFF2A2A30, width=1.5)
    cv.rrect(ox + 1.5, oy + 1.5, ox + SW + 2 * b - 1.5, oy + SH + 2 * b - 1.5, 48.5, outline=0x14FFFFFF, width=1)
    scr = apply_mask(img, rr_mask(w, h, P(42)))
    cv.comp(scr, ox + b, oy + b)
    cv.circle(ox + b + SW / 2, oy + b + 14, 5.5, fill=0xFF000000)
    cv.circle(ox + b + SW / 2, oy + b + 14, 5.5, outline=0xFF1A1A22, width=1)
    return cv.im


def sheet(title, subtitle, items, foot, name, cols=None):
    """items: lista de (imagen a K px/dp, pie)."""
    gap = 26
    ws = [im.size[0] / K for im, _ in items]
    hs = [im.size[1] / K for im, _ in items]
    W = sum(ws) + gap * (len(items) - 1) + 80
    H = max(hs) + 190
    cv = Cv(W, H, bg=BG)
    cv.radial(W * 0.5, -40, W * 0.55, 380, [0x22FFFFFF, 0x00FFFFFF])
    cv.text(40, 62, title, 30, 0xFFFFFFFF, "Bold")
    cv.text(40, 92, subtitle, 15, 0x99FFFFFF, "Regular")
    x = 40
    for (im, cap), w, h in zip(items, ws, hs):
        cv.comp(im, x, 110)
        cv.text(x + w / 2, 110 + h + 22, cap, 15, 0xDDFFFFFF, "SemiBold", anchor="ms")
        x += w + gap
    cv.text(40, H - 22, foot, 12, 0x66FFFFFF, "Regular")
    downscale(cv.im).convert("RGB").save(OUT + "/" + name, optimize=True)
    print(name, downscale(cv.im).size)


FOOT = "Maqueta dibujada en el PC con la geometría y los colores del código de la v9.1 (no es una captura del teléfono). Portadas abstractas de ejemplo."

if "1" in RUN:
    sheet("DMG Sound 9.1 · Skins del reproductor",
          "Regla de tiempo: el círculo queda fijo donde va sonando y la línea avanza con la canción",
          [(phone(screen_now(OBS, art=0)), "Obsidiana"),
           (phone(screen_now(NEON, pos=71, dur=198, art=2, title="Neón en la lluvia", artist="Ciudad Violeta")), "Neón violeta"),
           (phone(screen_now(GLA, pos=187, dur=245, art=1, title="Mar de fondo", artist="Ola Norte")), "Glaciar")],
          FOOT, "01_suena_skins.png")

if "2" in RUN:
    sheet("Toda la app combina con la skin",
          "Fondo negro con luz cenital, menú en pastilla con burbuja y marca de acento, mini con línea y valle",
          [(phone(screen_library(OBS)), "Música · Obsidiana"),
           (phone(screen_now(OBS, pos=161, dur=223, press=1.0, start=123)), "Arrastrando la regla (+0:38)"),
           (phone(screen_settings(NEON)), "Ajustes › Skin del reproductor")],
          FOOT, "02_app_completa.png")

if "3" in RUN:
    ims = []
    params = [dict(pr=0.42, seed=3), dict(pr=0.3, seed=5, art=2, title="Neón en la lluvia", artist="Ciudad Violeta"),
              dict(pr=0.6, seed=7, art=1, title="Mar de fondo", artist="Ola Norte"),
              dict(pr=0.35, seed=9), dict(pr=0.5, seed=11, vu=1.2, peak=1.0)]
    for ms, kw in zip(MINIS, params):
        im, w, h = floating(ms, **kw)
        ims.append((im, w, h, ms.name))
    # lienzo: fondo de pantalla de inicio con los minis repartidos
    Wd = 1180
    Hd = 640
    wp = wallpaper(Wd, Hd)
    cv = Cv(Wd, Hd + 120, bg=BG)
    cv.comp(apply_mask(wp.im, rr_mask(wp.w, wp.h, P(28))), 0, 120)
    cv.text(40, 62, "Mini reproductores flotantes nuevos", 30, 0xFFFFFFFF, "Bold")
    cv.text(40, 92, "Con datos reales: avance de la canción (órbita y casete) y nivel de salida (vúmetro con balística de 300 ms)", 15, 0x99FFFFFF)
    pos = [(30, 150), (300, 150), (590, 150), (920, 150), (100, 420), (420, 420)]
    caps = {"Obsidiana": "Obsidiana · órbita de progreso", "Neón violeta": "Neón violeta", "Glaciar": "Glaciar · tarjeta ancha",
            "Casete": "Casete · bobinas con el avance", "VU analógico": "VU analógico · aguja y LED de pico"}
    layout = [(40, 160), (330, 160), (640, 150), (100, 430), (480, 430)]
    for (im, w, h, n), (x, y) in zip(ims, layout):
        cv.comp(im, x, y)
        cv.text(x + w / 2, y + h - 4, caps[n], 13, 0xCCFFFFFF, "SemiBold", anchor="ms")
    # nota lateral
    cv.text(820, 470, "Se cambian con el botón de paleta", 14, 0xAAFFFFFF, "SemiBold")
    cv.text(820, 492, "de la pastilla o en Ajustes.", 14, 0xAAFFFFFF, "SemiBold")
    cv.text(820, 524, "Se suman a las 16 que ya había;", 13, 0x77FFFFFF)
    cv.text(820, 544, "tu skin guardada no cambia.", 13, 0x77FFFFFF)
    cv.text(40, Hd + 120 - 16, FOOT, 12, 0x66FFFFFF)
    downscale(cv.im).convert("RGB").save(OUT + "/03_minis_flotantes.png", optimize=True)
    print("03", downscale(cv.im).size)

if "4" in RUN:
    w = 352
    rows = [("Reproduciendo: la línea avanza por debajo del círculo", dict(pos=123, dur=223)),
            ("Arrastrando: valle más hondo y diferencia en vivo", dict(pos=161, dur=223, press=1.0, start=123)),
            ("Inicio de la canción: la regla empieza en 0:00", dict(pos=6, dur=223))]
    H = 110 + len(rows) * 214 + 150
    cv = Cv(w + 80, H, bg=BG)
    cv.text(40, 54, "La regla de tiempo", 26, 0xFFFFFFFF, "Bold")
    cv.text(40, 80, "Obsidiana · geometría real de RulerSeek", 13, 0x99FFFFFF)
    y = 104
    for cap, kw in rows:
        cv.text(40, y + 16, cap, 12, 0xCCFFFFFF, "SemiBold")
        panel(cv, OBS, 40, y + 26, 40 + w, y + 26 + 176, 22)
        ruler(cv, OBS, 40 + 18, y + 26 + 8, w - 36, **kw)
        y += 214
    cv.text(40, y + 14, "Mini de la app: línea con valle y punto donde va sonando", 12, 0xCCFFFFFF, "SemiBold")
    sub = Cv(SW, 96)
    from screens import backdrop
    mini_player(sub, OBS, 8, 0.55)
    cv.comp(sub.im, 40 - 12 + 0, y + 22)
    cv.text(40, H - 16, "Maqueta en PC (no es captura del teléfono).", 11, 0x66FFFFFF)
    downscale(cv.im).convert("RGB").save(OUT + "/04_regla_detalle.png", optimize=True)
    print("04", downscale(cv.im).size)
