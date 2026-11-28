import sys, numpy as np
from PIL import Image, ImageDraw, ImageFilter
src, out = sys.argv[1], sys.argv[2]
im = np.asarray(Image.open(src).convert("RGB")).astype(np.float32)
mx = im.max(axis=2)
a = np.clip((mx - 8) / (255 - 8), 0, 1)
rgb = np.clip(im / np.maximum(a[..., None], 1e-3) , 0, 255)
rgb = np.where(a[..., None] > 0.002, rgb, 255)
H, W = a.shape
ys, xs = np.nonzero(a > 0.10)
cy, cx = (ys.min() + ys.max()) / 2, (xs.min() + xs.max()) / 2
rmax = np.sqrt((ys - cy) ** 2 + (xs - cx) ** 2).max()
print("bbox", xs.min(), xs.max(), ys.min(), ys.max(), "rmax", rmax)
rgba = np.dstack([rgb, a * 255]).astype(np.uint8)
art = Image.fromarray(rgba, "RGBA")

def place(size, radius_px, mono=False):
    """Coloca la ola centrada de modo que su punto más lejano quede a radius_px del centro."""
    s = radius_px / rmax
    sw, sh = int(round(W * s)), int(round(H * s))
    a2 = art.resize((sw, sh), Image.LANCZOS)
    if mono:
        al = a2.getchannel("A")
        a2 = Image.new("RGBA", a2.size, (255, 255, 255, 255))
        a2.putalpha(al)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    ox = int(round(size / 2 - cx * s))
    oy = int(round(size / 2 - cy * s))
    canvas.alpha_composite(a2, (ox, oy)) if ox >= 0 and oy >= 0 else canvas.paste(a2, (ox, oy), a2)
    return canvas

# capa frontal adaptable: 108 dp → 648 px; zona segura: círculo de 66 dp (radio 198 px)
fg = place(648, 198 * 0.97)
fg.save(out + "/ic_logo_fg.png", optimize=True)
place(648, 198 * 0.97, mono=True).save(out + "/ic_logo_mono.png", optimize=True)

def legacy(round_):
    S = 512
    bg = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    m = Image.new("L", (S, S), 0)
    d = ImageDraw.Draw(m)
    if round_:
        d.ellipse([8, 8, S - 9, S - 9], fill=255)
    else:
        d.rounded_rectangle([8, 8, S - 9, S - 9], radius=int(S * 0.23), fill=255)
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    rr = np.sqrt((xx - S * 0.5) ** 2 + (yy - S * 0.45) ** 2) / (S * 0.7)
    g = np.clip(1 - rr, 0, 1)
    base = np.dstack([18 * g, 18 * g, 20 * g, np.full((S, S), 255.0)]).astype(np.uint8)
    b = Image.fromarray(base, "RGBA")
    b.putalpha(m)
    bg.alpha_composite(b)
    wave = place(S, S * (0.36 if round_ else 0.40))
    bg.alpha_composite(wave)
    bg.putalpha(Image.fromarray(np.minimum(np.asarray(bg.getchannel("A")), np.asarray(m))))
    return bg

legacy(False).save(out + "/ic_launcher.png", optimize=True)
legacy(True).save(out + "/ic_launcher_round.png", optimize=True)

# vista previa: forma redonda y squircle de Samsung con el fondo negro
def preview(shape):
    S = 648
    bgc = Image.new("RGBA", (S, S), (0, 0, 0, 255))
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    rr = np.sqrt((xx - S / 2) ** 2 + (yy - S / 2) ** 2) / (S * 0.75)
    g = np.clip(1 - rr, 0, 1) ** 1.5
    bgc = Image.fromarray(np.dstack([18 * g, 18 * g, 20 * g, np.full((S, S), 255.0)]).astype(np.uint8), "RGBA")
    bgc.alpha_composite(fg)
    vis = bgc.crop((108, 108, 540, 540))  # 72 dp visibles
    m = Image.new("L", vis.size, 0)
    d = ImageDraw.Draw(m)
    if shape == "circle":
        d.ellipse([0, 0, vis.size[0] - 1, vis.size[1] - 1], fill=255)
    else:
        d.rounded_rectangle([0, 0, vis.size[0] - 1, vis.size[1] - 1], radius=int(vis.size[0] * 0.30), fill=255)
    vis.putalpha(m)
    return vis
preview("circle").save(out + "/prev_circle.png")
preview("squircle").save(out + "/prev_squircle.png")
print("ok")
