# Iconos de línea simplificados para las maquetas.
import math


def _arc(cx, cy, r, a0, a1, n=24):
    return [(cx + r * math.cos(math.radians(a0 + (a1 - a0) * i / n)),
             cy + r * math.sin(math.radians(a0 + (a1 - a0) * i / n))) for i in range(n + 1)]


def draw(cv, name, cx, cy, s, col, sw=None):
    sw = sw or max(1.4, s * 0.085)
    h = s / 2
    if name == "search":
        cv.circle(cx - s * 0.08, cy - s * 0.08, s * 0.3, outline=col, width=sw)
        cv.line(cx + s * 0.14, cy + s * 0.14, cx + s * 0.38, cy + s * 0.38, col, sw)
    elif name == "library":
        for i, x in enumerate((-0.3, -0.08)):
            cv.line(cx + s * x, cy - s * 0.34, cx + s * x, cy + s * 0.34, col, sw)
        cv.poly([(cx + s * 0.1, cy - s * 0.3), (cx + s * 0.36, cy + s * 0.34)], col, sw)
    elif name == "sliders":
        for i, (y, k) in enumerate(((-0.26, 0.18), (0, -0.16), (0.26, 0.06))):
            cv.line(cx - s * 0.38, cy + s * y, cx + s * 0.38, cy + s * y, col, sw)
            cv.circle(cx + s * k, cy + s * y, s * 0.09, fill=0xFF000000 | 0x111114, outline=col, width=sw)
    elif name == "prev" or name == "next":
        d = -1 if name == "prev" else 1
        tri = [(cx - d * s * 0.22, cy - s * 0.3), (cx + d * s * 0.2, cy), (cx - d * s * 0.22, cy + s * 0.3)]
        cv.poly(tri, col, sw * 0.8, fill=col, closed=True)
        cv.line(cx + d * s * 0.3, cy - s * 0.3, cx + d * s * 0.3, cy + s * 0.3, col, sw * 1.4)
    elif name == "pause":
        for x in (-0.14, 0.14):
            cv.rrect(cx + s * x - s * 0.07, cy - s * 0.3, cx + s * x + s * 0.07, cy + s * 0.3, s * 0.05, fill=col)
    elif name == "play":
        tri = [(cx - s * 0.2, cy - s * 0.3), (cx + s * 0.3, cy), (cx - s * 0.2, cy + s * 0.3)]
        cv.poly(tri, col, sw * 0.6, fill=col, closed=True)
    elif name == "shuffle":
        cv.poly([(cx - s * 0.38, cy - s * 0.22), (cx - s * 0.12, cy - s * 0.22), (cx + s * 0.14, cy + s * 0.22), (cx + s * 0.36, cy + s * 0.22)], col, sw)
        cv.poly([(cx - s * 0.38, cy + s * 0.22), (cx - s * 0.12, cy + s * 0.22), (cx + s * 0.14, cy - s * 0.22), (cx + s * 0.36, cy - s * 0.22)], col, sw)
        for y in (-0.22, 0.22):
            cv.poly([(cx + s * 0.26, cy + s * y - s * 0.1), (cx + s * 0.37, cy + s * y), (cx + s * 0.26, cy + s * y + s * 0.1)], col, sw)
    elif name == "repeat":
        cv.poly([(cx - s * 0.34, cy + s * 0.05), (cx - s * 0.34, cy - s * 0.2), (cx + s * 0.32, cy - s * 0.2)], col, sw)
        cv.poly([(cx + s * 0.34, cy - s * 0.05), (cx + s * 0.34, cy + s * 0.2), (cx - s * 0.32, cy + s * 0.2)], col, sw)
        cv.poly([(cx + s * 0.22, cy - s * 0.31), (cx + s * 0.33, cy - s * 0.2), (cx + s * 0.22, cy - s * 0.09)], col, sw)
        cv.poly([(cx - s * 0.22, cy + s * 0.09), (cx - s * 0.33, cy + s * 0.2), (cx - s * 0.22, cy + s * 0.31)], col, sw)
    elif name == "mic":
        cv.rrect(cx - s * 0.12, cy - s * 0.38, cx + s * 0.12, cy + s * 0.08, s * 0.12, outline=col, width=sw)
        cv.poly(_arc(cx, cy - s * 0.06, s * 0.24, 0, 180), col, sw)
        cv.line(cx, cy + s * 0.18, cx, cy + s * 0.36, col, sw)
    elif name == "download":
        cv.line(cx, cy - s * 0.36, cx, cy + s * 0.12, col, sw)
        cv.poly([(cx - s * 0.18, cy - s * 0.04), (cx, cy + s * 0.14), (cx + s * 0.18, cy - s * 0.04)], col, sw)
        cv.poly([(cx - s * 0.34, cy + s * 0.14), (cx - s * 0.34, cy + s * 0.34), (cx + s * 0.34, cy + s * 0.34), (cx + s * 0.34, cy + s * 0.14)], col, sw)
    elif name == "mix":
        for x, k in ((-0.24, -0.1), (0, 0.16), (0.24, -0.2)):
            cv.line(cx + s * x, cy - s * 0.34, cx + s * x, cy + s * 0.34, col, sw)
            cv.circle(cx + s * x, cy + s * k, s * 0.08, fill=0xFF111114, outline=col, width=sw)
    elif name == "party":
        cv.poly([(cx - s * 0.34, cy + s * 0.36), (cx - s * 0.08, cy - s * 0.24), (cx + s * 0.22, cy + s * 0.06), (cx - s * 0.34, cy + s * 0.36)], col, sw)
        for (x, y) in ((0.2, -0.3), (0.34, -0.1), (0.04, -0.38)):
            cv.circle(cx + s * x, cy + s * y, s * 0.045, fill=col)
    elif name == "close":
        cv.line(cx - s * 0.24, cy - s * 0.24, cx + s * 0.24, cy + s * 0.24, col, sw)
        cv.line(cx + s * 0.24, cy - s * 0.24, cx - s * 0.24, cy + s * 0.24, col, sw)
    elif name == "queue":
        for y in (-0.24, -0.04, 0.16):
            cv.line(cx - s * 0.36, cy + s * y, cx + s * 0.1, cy + s * y, col, sw)
        cv.circle(cx + s * 0.22, cy + s * 0.26, s * 0.09, fill=col)
        cv.line(cx + s * 0.3, cy + s * 0.26, cx + s * 0.3, cy - s * 0.24, col, sw)
    elif name == "moon":
        pts = _arc(cx, cy, s * 0.32, 60, 340) + list(reversed(_arc(cx + s * 0.12, cy - s * 0.1, s * 0.24, 70, 340)))
        cv.poly(pts, col, sw, closed=True)
    elif name == "heart":
        pts = []
        for i in range(60):
            t = math.pi * 2 * i / 60
            x = 16 * math.sin(t) ** 3
            y = -(13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))
            pts.append((cx + x * s * 0.021, cy + y * s * 0.021 - s * 0.02))
        cv.poly(pts, col, sw, closed=True)
    elif name == "palette":
        pts = _arc(cx, cy, s * 0.34, 20, 320)
        pts.append((cx + s * 0.18, cy + s * 0.05))
        cv.poly(pts, col, sw, closed=True)
        for (x, y) in ((-0.14, -0.14), (0.06, -0.2), (-0.18, 0.06)):
            cv.circle(cx + s * x, cy + s * y, s * 0.05, fill=col)
    elif name == "wave":
        pts = [(cx - s * 0.38 + s * 0.76 * i / 40, cy + s * 0.2 * math.sin(i / 40 * math.pi * 3)) for i in range(41)]
        cv.poly(pts, col, sw)
    elif name == "gear":
        cv.circle(cx, cy, s * 0.24, outline=col, width=sw)
        cv.circle(cx, cy, s * 0.08, outline=col, width=sw)
        for k in range(8):
            a = math.radians(k * 45)
            cv.line(cx + math.cos(a) * s * 0.26, cy + math.sin(a) * s * 0.26, cx + math.cos(a) * s * 0.36,
                    cy + math.sin(a) * s * 0.36, col, sw * 1.2)
    elif name == "note":
        cv.circle(cx - s * 0.12, cy + s * 0.22, s * 0.12, fill=col)
        cv.line(cx - s * 0.01, cy + s * 0.22, cx - s * 0.01, cy - s * 0.32, col, sw)
        cv.poly([(cx - s * 0.01, cy - s * 0.32), (cx + s * 0.26, cy - s * 0.2)], col, sw)
