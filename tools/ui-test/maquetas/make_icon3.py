# Logo v9.5: esfera de vidrio con la ola, con fondo TRANSPARENTE (Diego: la interfaz es negra).
# Fuera de la esfera alfa = 0; dentro, alfa sale del brillo con un mínimo de 0,42 (vidrio ahumado),
# y el color se des-premultiplica sobre negro para que en fondos negros se vea idéntico al original.
import sys, numpy as np
from PIL import Image, ImageDraw, ImageFilter
src, out = sys.argv[1], sys.argv[2]
im = np.asarray(Image.open(src).convert("RGB")).astype(np.float32)
H, W, _ = im.shape
mx = im.max(axis=2)
ys, xs = np.nonzero(mx > 60)
cx, cy = (xs.min() + xs.max()) / 2, (ys.min() + ys.max()) / 2
R = max(xs.max() - xs.min(), ys.max() - ys.min()) / 2
print("esfera", round(cx), round(cy), "radio", round(R))
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
inside = np.clip((R - 2 - d) / 3.0, 0, 1)           # disco de la esfera con borde suave
lum = np.clip(mx / 255.0, 0, 1)
a = np.maximum(lum ** 0.85, 0.42 * inside)            # vidrio ahumado dentro, brillo fuera (halo)
a = np.where(d > R + 30, 0, a)
a = np.clip(a, 0, 1)
rgb = np.clip(im / np.maximum(a[..., None], 1e-3), 0, 255)
rgba = np.dstack([rgb, a * 255]).astype(np.uint8)
sphere = Image.fromarray(rgba, "RGBA")
Rm = R + 30

def place(size, radius_px):
    s = radius_px / Rm
    sw, sh = int(round(W * s)), int(round(H * s))
    a2 = sphere.resize((sw, sh), Image.LANCZOS)
    c = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    c.paste(a2, (int(round(size / 2 - cx * s)), int(round(size / 2 - cy * s))), a2)
    return c

# icono adaptable: frente con la esfera dentro de la zona segura (radio 33 dp de 108) y fondo transparente
fg = place(648, 198 * 1.0)
fg.save(out + "/ic_logo_fg.png", optimize=True)
mono = Image.new("RGBA", fg.size, (255, 255, 255, 0))
al = np.asarray(fg.getchannel("A")).astype(np.float32)
lum_fg = np.asarray(fg.convert("L")).astype(np.float32) / 255
mono_a = (np.clip(lum_fg * 1.6, 0, 1) * al).astype(np.uint8)
mono.putalpha(Image.fromarray(mono_a))
mono.save(out + "/ic_logo_mono.png", optimize=True)
place(512, 250).save(out + "/ic_launcher.png", optimize=True)
place(512, 250).save(out + "/ic_launcher_round.png", optimize=True)
place(768, 372).save(out + "/ic_logo_full.png", optimize=True)
# vistas previas sobre fondos distintos
prev = Image.new("RGBA", (3 * 300 + 40, 320), (0, 0, 0, 255))
for i, bg in enumerate([(0, 0, 0), (40, 40, 48), (200, 205, 215)]):
    tile = Image.new("RGBA", (300, 300), bg + (255,))
    tile.alpha_composite(place(300, 140))
    prev.alpha_composite(tile, (10 + i * 310, 10))
prev.convert("RGB").save(out + "/check.png")
