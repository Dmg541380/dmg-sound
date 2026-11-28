# Icono v9.4: ola blanca luminosa sobre cian (imagen de Diego). Separa la ola del fondo con el canal
# rojo (fondo ≈ #01F3F8, ola blanca) y arma las capas del icono adaptable, los PNG heredados y el logo.
import sys, numpy as np
from PIL import Image, ImageDraw
src, out = sys.argv[1], sys.argv[2]
im = np.asarray(Image.open(src).convert("RGB")).astype(np.float32)
BG = np.median(im[:100, :100].reshape(-1, 3), axis=0)
print("fondo", BG)
a = np.clip((im[..., 0] - (BG[0] + 2)) / (255 - BG[0] - 2), 0, 1)
H, W = a.shape
ys, xs = np.nonzero(a > 0.12)
cy, cx = (ys.min() + ys.max()) / 2, (xs.min() + xs.max()) / 2
rmax = np.sqrt((ys - cy) ** 2 + (xs - cx) ** 2).max()
print("bbox", xs.min(), xs.max(), ys.min(), ys.max(), "rmax", round(rmax))
wave = Image.fromarray(np.dstack([np.full_like(a, 255), np.full_like(a, 255), np.full_like(a, 255), a * 255]).astype(np.uint8), "RGBA")
bgc = tuple(int(v) for v in BG)

def place(size, radius_px):
    s = radius_px / rmax
    w2 = wave.resize((int(round(W * s)), int(round(H * s))), Image.LANCZOS)
    c = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    c.paste(w2, (int(round(size / 2 - cx * s)), int(round(size / 2 - cy * s))), w2)
    return c

fg = place(648, 198 * 0.97)
fg.save(out + "/ic_logo_fg.png", optimize=True)
fg.save(out + "/ic_logo_mono.png", optimize=True)

def tile(S, shape, radius_frac):
    base = Image.new("RGBA", (S, S), bgc + (255,))
    base.alpha_composite(place(S, S * radius_frac))
    m = Image.new("L", (S, S), 0)
    d = ImageDraw.Draw(m)
    if shape == "circle":
        d.ellipse([0, 0, S - 1, S - 1], fill=255)
    else:
        d.rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.24), fill=255)
    base.putalpha(m)
    return base

tile(512, "square", 0.40).save(out + "/ic_launcher.png", optimize=True)
tile(512, "circle", 0.36).save(out + "/ic_launcher_round.png", optimize=True)
# logo de la pantalla de inicio y de «Acerca de» (antes el de colores con texto)
logo = Image.new("RGBA", (768, 768), (0, 0, 0, 0))
logo.alpha_composite(tile(672, "square", 0.40), (48, 48))
logo.save(out + "/ic_logo_full.png", optimize=True)
# vista previa en la forma de Samsung (72 dp visibles de 108)
full = Image.new("RGBA", (648, 648), bgc + (255,))
full.alpha_composite(fg)
vis = full.crop((108, 108, 540, 540))
m = Image.new("L", vis.size, 0)
ImageDraw.Draw(m).rounded_rectangle([0, 0, vis.size[0] - 1, vis.size[1] - 1], radius=int(vis.size[0] * 0.30), fill=255)
vis.putalpha(m)
vis.save(out + "/prev_squircle.png")
print("#%02X%02X%02X" % bgc)
