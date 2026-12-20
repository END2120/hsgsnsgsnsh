"""Paints the GWO PvP GUI textures (mode emblems + HUD icons) with anti-aliasing.

Every texture is painted on a 2x supersampled master, then saved in several sizes so the game can pick
the one closest to the on-screen size (Minecraft has no mipmaps for GUI textures).
"""
import math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageChops

OUT = sys.argv[1] if len(sys.argv) > 1 else '/tmp/tex'
os.makedirs(OUT, exist_ok=True)

SS = 2          # supersampling of the master
M = 1024        # emblem master size (after supersampling)


def rgba(h, a=255):
    h = h.lstrip('#')
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


class Canvas:
    """Square canvas with coordinates in 'units' around the centre (unit = u pixels)."""

    def __init__(self, size, unit):
        self.n = size * SS
        self.u = unit * SS
        self.c = self.n / 2
        self.img = Image.new('RGBA', (self.n, self.n), (0, 0, 0, 0))

    def p(self, x, y):
        return (self.c + x * self.u, self.c + y * self.u)

    def layer(self):
        return Image.new('RGBA', (self.n, self.n), (0, 0, 0, 0))

    def mask(self):
        return Image.new('L', (self.n, self.n), 0)

    def comp(self, layer):
        self.img = Image.alpha_composite(self.img, layer)

    def poly(self, pts, fill, target=None):
        lay = target if target is not None else self.layer()
        ImageDraw.Draw(lay).polygon([self.p(*q) for q in pts], fill=fill)
        if target is None:
            self.comp(lay)

    def mpoly(self, m, pts, val=255):
        ImageDraw.Draw(m).polygon([self.p(*q) for q in pts], fill=val)

    def mrrect(self, m, x0, y0, x1, y1, r, val=255):
        a, b = self.p(x0, y0), self.p(x1, y1)
        ImageDraw.Draw(m).rounded_rectangle([a[0], a[1], b[0], b[1]], radius=r * self.u, fill=val)

    def mellipse(self, m, cx, cy, rx, ry, val=255):
        a, b = self.p(cx - rx, cy - ry), self.p(cx + rx, cy + ry)
        ImageDraw.Draw(m).ellipse([a[0], a[1], b[0], b[1]], fill=val)

    def mline(self, m, pts, w, val=255):
        ImageDraw.Draw(m).line([self.p(*q) for q in pts], fill=val, width=max(1, round(w * self.u)), joint='curve')

    def paint(self, m, color, target=None):
        """Fill mask m with a solid colour (or a (top, bottom) vertical gradient) onto the canvas."""
        if isinstance(color, tuple) and len(color) == 2 and isinstance(color[0], tuple):
            top, bot = color
            grad = Image.new('RGBA', (1, self.n))
            for y in range(self.n):
                t = y / (self.n - 1)
                grad.putpixel((0, y), tuple(int(top[k] + (bot[k] - top[k]) * t) for k in range(4)))
            src = grad.resize((self.n, self.n))
        else:
            src = Image.new('RGBA', (self.n, self.n), color)
        a = ImageChops.multiply(src.getchannel('A'), m)
        src.putalpha(a)
        if target is not None:
            return Image.alpha_composite(target, src)
        self.comp(src)

    def glow(self, m, color, radius, strength=1.0):
        g = m.filter(ImageFilter.GaussianBlur(radius * SS))
        if strength != 1.0:
            g = g.point(lambda v: min(255, int(v * strength)))
        self.paint(g, color)

    def shadow(self, m, dx, dy, radius, alpha):
        s = Image.new('L', m.size, 0)
        s.paste(m, (round(dx * self.u), round(dy * self.u)))
        s = s.filter(ImageFilter.GaussianBlur(radius * SS))
        self.paint(s, (0, 0, 0, alpha))

    def cut(self, m):
        """Make the masked area transparent."""
        a = ImageChops.subtract(self.img.getchannel('A'), m)
        self.img.putalpha(a)


def diamond(r):
    return [(0, -r), (r, 0), (0, r), (-r, 0)]


def bleed(img):
    """Give fully transparent pixels the colour of their neighbours so linear filtering has no dark fringe."""
    arr = np.asarray(img).astype(np.float32)
    a = arr[..., 3:4] / 255.0
    pre = Image.fromarray(np.clip(arr[..., :3] * a, 0, 255).astype(np.uint8))
    amap = Image.fromarray((a[..., 0] * 255).astype(np.uint8))
    rgb = arr[..., :3].copy()
    for rad in (2, 6, 16):
        pb = np.asarray(pre.filter(ImageFilter.GaussianBlur(rad))).astype(np.float32)
        ab = np.asarray(amap.filter(ImageFilter.GaussianBlur(rad))).astype(np.float32)[..., None] / 255.0
        fill = np.where(ab > 1e-4, pb / np.maximum(ab, 1e-4), 0)
        hole = (arr[..., 3:4] == 0) & (rgb.sum(axis=2, keepdims=True) == 0)
        rgb = np.where(hole, fill, rgb)
    out = np.concatenate([np.clip(rgb, 0, 255), arr[..., 3:4]], axis=2).astype(np.uint8)
    return Image.fromarray(out, 'RGBA')


def save(canvas, name, sizes):
    master = canvas.img
    for s in sizes:
        im = master.resize((s, s), Image.LANCZOS)
        im = bleed(im)
        im.save(os.path.join(OUT, '%s_%d.png' % (name, s)), optimize=False)
    master.resize((sizes[-1], sizes[-1]), Image.LANCZOS).save(os.path.join(OUT, 'preview_%s.png' % name))


# =====================================================================
# mode emblems (diamond badge, red chevrons, mode icon)
# =====================================================================
R = 0.86     # outer half-diagonal in units (unit = half the texture size)
LIGHT = rgba('E9F7FF')
DARK = rgba('1B3140')


def emblem_base():
    cv = Canvas(M, M / 2)
    outer = cv.mask(); cv.mpoly(outer, diamond(R))
    cv.shadow(outer, 0, 0.025, 10, 150)
    # rim with a light top / cooler bottom
    cv.paint(outer, (rgba('F7FBFD'), rgba('B9C9D4')))
    gapm = cv.mask(); cv.mpoly(gapm, diamond(R * 0.915))
    cv.paint(gapm, rgba('0C151C'))
    face = cv.mask(); cv.mpoly(face, diamond(R * 0.885))
    cv.paint(face, (rgba('3A6178'), rgba('172833')))
    # soft highlight on the upper half of the face
    hl = cv.mask(); cv.mellipse(hl, 0, -R * 0.42, R * 0.55, R * 0.32)
    hl = ImageChops.multiply(hl.filter(ImageFilter.GaussianBlur(40 * SS)), face)
    cv.paint(hl, rgba('7FC4E0', 70))
    # inner bevel line
    bev = cv.mask(); cv.mline(bev, diamond(R * 0.84) + [diamond(R * 0.84)[0]], 0.008)
    cv.paint(bev, rgba('6FA3BD', 110))
    # red chevrons at the four corners, pointing outwards, with a glow
    ch = cv.mask()
    d, s, t = R * 0.66, R * 0.16, R * 0.06
    for ang in (-90, 0, 90, 180):
        a = math.radians(ang)
        ax, ay = math.cos(a), math.sin(a)
        px, py = -ay, ax
        tipx, tipy = ax * (d + s * 0.45), ay * (d + s * 0.45)
        cv.mline(ch, [(tipx - ax * s + px * s, tipy - ay * s + py * s), (tipx, tipy),
                      (tipx - ax * s - px * s, tipy - ay * s - py * s)], t)
    cv.glow(ch, rgba('FF2A3C', 200), 9, 1.2)
    cv.paint(ch, rgba('FF3B4C'))
    return cv


def icon_glow(cv, m):
    cv.glow(m, rgba('9FE6FF', 120), 10, 1.0)
    cv.paint(m, LIGHT)


def emblem_snd():
    cv = emblem_base()
    u = R
    m = cv.mask()
    # lid
    cv.mrrect(m, -0.40 * u, -0.40 * u, 0.40 * u, 0.09 * u, 0.06 * u)
    # base (perspective trapezoid)
    cv.mpoly(m, [(-0.42 * u, 0.15 * u), (0.42 * u, 0.15 * u), (0.49 * u, 0.40 * u), (-0.49 * u, 0.40 * u)])
    icon_glow(cv, m)
    det = cv.mask()
    cv.mrrect(det, -0.32 * u, -0.32 * u, 0.13 * u, 0.01 * u, 0.025 * u)      # screen
    cv.mellipse(det, 0.26 * u, -0.24 * u, 0.045 * u, 0.045 * u)           # dial
    cv.mrrect(det, 0.21 * u, -0.10 * u, 0.31 * u, -0.04 * u, 0.015 * u)    # button
    cv.mrrect(det, -0.30 * u, 0.215 * u, 0.30 * u, 0.335 * u, 0.02 * u)     # keypad well
    cv.paint(det, rgba('20394A'))
    keys = cv.mask()
    for row in range(2):
        for col in range(4):
            x = -0.245 * u + col * 0.13 * u
            y = 0.236 * u + row * 0.052 * u
            cv.mrrect(keys, x, y, x + 0.1 * u, y + 0.034 * u, 0.01 * u)
    cv.paint(keys, rgba('BFE9FA'))
    timer = cv.mask(); cv.mrrect(timer, -0.25 * u, -0.17 * u, 0.06 * u, -0.12 * u, 0.012 * u)
    cv.paint(timer, rgba('FF4656'))
    return cv


def emblem_tdm():
    cv = emblem_base()
    u = R
    m = cv.mask()
    ring = cv.mask(); cv.mellipse(ring, 0, 0, 0.30 * u, 0.30 * u)
    inner = cv.mask(); cv.mellipse(inner, 0, 0, 0.235 * u, 0.235 * u)
    m = ImageChops.subtract(ring, inner)
    t = 0.035 * u
    for (x0, y0, x1, y1) in [(-0.44, -t / u, -0.15, t / u), (0.15, -t / u, 0.44, t / u), (-t / u, -0.44, t / u, -0.15), (-t / u, 0.15, t / u, 0.44)]:
        cv.mrrect(m, x0 * u, y0 * u, x1 * u, y1 * u, 0.012 * u)
    cv.mellipse(m, 0, 0, 0.055 * u, 0.055 * u)
    icon_glow(cv, m)
    return cv


def emblem_ffa():
    cv = emblem_base()
    u = R
    m = cv.mask()
    cv.mellipse(m, 0, -0.08 * u, 0.31 * u, 0.29 * u)                    # cranium
    cv.mrrect(m, -0.18 * u, 0.06 * u, 0.18 * u, 0.36 * u, 0.06 * u)       # jaw
    icon_glow(cv, m)
    det = cv.mask()
    cv.mellipse(det, -0.12 * u, -0.04 * u, 0.085 * u, 0.095 * u)
    cv.mellipse(det, 0.12 * u, -0.04 * u, 0.085 * u, 0.095 * u)
    cv.mpoly(det, [(0, 0.08 * u), (-0.045 * u, 0.16 * u), (0.045 * u, 0.16 * u)])
    for x in (-0.09, 0, 0.09):
        cv.mrrect(det, (x - 0.015) * u, 0.24 * u, (x + 0.015) * u, 0.36 * u, 0.008 * u)
    cv.paint(det, rgba('1C3442'))
    return cv


def pistol_mask(cv, angle, flip):
    """Pistol silhouette pointing right, rotated by angle (deg), optionally mirrored."""
    lay = Canvas(M, M / 2)
    m = lay.mask()
    u = R
    lay.mrrect(m, -0.30 * u, -0.11 * u, 0.36 * u, 0.0 * u, 0.02 * u)           # slide
    lay.mrrect(m, 0.30 * u, -0.14 * u, 0.33 * u, -0.10 * u, 0.005 * u)        # front sight
    lay.mrrect(m, -0.29 * u, -0.14 * u, -0.24 * u, -0.10 * u, 0.005 * u)      # rear sight
    lay.mrrect(m, -0.20 * u, -0.01 * u, 0.30 * u, 0.045 * u, 0.012 * u)         # frame / dust cover
    lay.mpoly(m, [(-0.29 * u, -0.01 * u), (-0.11 * u, -0.01 * u), (-0.17 * u, 0.30 * u), (-0.36 * u, 0.30 * u)])  # grip
    guard = lay.mask(); lay.mrrect(guard, -0.13 * u, 0.0 * u, 0.04 * u, 0.13 * u, 0.05 * u)
    hole = lay.mask(); lay.mrrect(hole, -0.10 * u, 0.04 * u, 0.01 * u, 0.10 * u, 0.03 * u)
    m = ImageChops.lighter(m, ImageChops.subtract(guard, hole))
    cuts = lay.mask()
    for x in (-0.25, -0.215, -0.18):
        lay.mrrect(cuts, x * u, -0.10 * u, (x + 0.014) * u, -0.02 * u, 0.004 * u)   # slide serrations
    lay.mrrect(cuts, 0.02 * u, -0.095 * u, 0.13 * u, -0.06 * u, 0.008 * u)          # ejection port
    m = ImageChops.subtract(m, cuts)
    if flip:
        m = m.transpose(Image.FLIP_LEFT_RIGHT)
    return m.rotate(angle, resample=Image.BICUBIC, center=(cv.c, cv.c))


def emblem_gf():
    cv = emblem_base()
    # muzzles up and outwards, grips at the bottom: an X crossing in the middle
    a = pistol_mask(cv, 40, False)
    b = pistol_mask(cv, -40, True)
    a = ImageChops.offset(a, round(0.11 * cv.u), round(0.06 * cv.u))
    b = ImageChops.offset(b, round(-0.11 * cv.u), round(0.06 * cv.u))
    both = ImageChops.lighter(a, b)
    cv.glow(both, rgba('9FE6FF', 120), 10, 1.0)
    cv.paint(a, rgba('C4DFEA'))  # back pistol a shade darker for depth
    # outline of the front pistol in the face colour so the two read separately
    edge = b.filter(ImageFilter.MaxFilter(9 * SS // 2 * 2 + 1))
    cv.paint(ImageChops.subtract(edge, b), rgba('22394A'))
    cv.paint(b, LIGHT)
    return cv


# =====================================================================
# HUD icons (square textures; the icon fills the height)
# =====================================================================
IM = 256


def icon_person():
    cv = Canvas(IM, IM / 2)
    m = cv.mask()
    cv.mellipse(m, 0, -0.55, 0.40, 0.40)
    cv.mrrect(m, -0.62, 0.02, 0.62, 1.2, 0.36)
    top = cv.mask(); cv.mrrect(top, -1, -1, 1, 1.0, 0)
    m = ImageChops.multiply(m, top)
    cv.paint(m, rgba('FFFFFF'))
    return cv


def icon_skull():
    cv = Canvas(IM, IM / 2)
    m = cv.mask()
    cv.mellipse(m, 0, -0.22, 0.62, 0.62)
    cv.mrrect(m, -0.38, 0.18, 0.38, 0.98, 0.14)
    cv.paint(m, rgba('FFFFFF'))
    holes = cv.mask()
    cv.mellipse(holes, -0.25, -0.12, 0.18, 0.2)
    cv.mellipse(holes, 0.25, -0.12, 0.18, 0.2)
    cv.mpoly(holes, [(0, 0.14), (-0.09, 0.32), (0.09, 0.32)])
    for x in (-0.18, 0.0, 0.18):
        cv.mrrect(holes, x - 0.035, 0.62, x + 0.035, 0.98, 0.02)
    cv.cut(holes)
    return cv


def icon_bomb():
    cv = Canvas(IM, IM / 2)
    m = cv.mask()
    cv.mrrect(m, -0.98, -0.52, 0.98, 0.86, 0.14)
    handle = cv.mask(); cv.mrrect(handle, -0.36, -0.86, 0.36, -0.40, 0.12)
    hh = cv.mask(); cv.mrrect(hh, -0.22, -0.72, 0.22, -0.52, 0.06)
    m = ImageChops.lighter(m, ImageChops.subtract(handle, hh))
    cv.paint(m, rgba('FFFFFF'))
    det = cv.mask()
    cv.mrrect(det, -0.80, -0.32, 0.22, 0.52, 0.06)
    cv.mellipse(det, 0.56, -0.12, 0.14, 0.14)
    cv.mrrect(det, 0.40, 0.20, 0.74, 0.40, 0.05)
    cv.paint(det, rgba('2A3640'))
    led = cv.mask(); cv.mrrect(led, -0.66, -0.06, -0.02, 0.10, 0.03)
    cv.paint(led, rgba('FF5A64'))
    return cv


def icon_site():
    cv = Canvas(IM, IM / 2)
    outer = cv.mask(); cv.mpoly(outer, diamond(0.94))
    cv.shadow(outer, 0, 0.04, 4, 120)
    cv.paint(outer, (rgba('FFFFFF'), rgba('DCE3E8')))
    inner = cv.mask(); cv.mpoly(inner, diamond(0.78))
    cv.paint(inner, (rgba('F04452'), rgba('B81E2C')))
    return cv


def icon_defend():
    cv = Canvas(IM, IM / 2)
    outer = cv.mask(); cv.mellipse(outer, 0, 0, 0.9, 0.9)
    cv.shadow(outer, 0, 0.04, 4, 120)
    cv.paint(outer, (rgba('FFFFFF'), rgba('DCE3E8')))
    inner = cv.mask(); cv.mellipse(inner, 0, 0, 0.76, 0.76)
    cv.paint(inner, (rgba('2AA6C2'), rgba('15708A')))
    return cv


if __name__ == '__main__':
    E = [64, 128, 256, 512]
    I = [16, 32, 64, 128]
    save(emblem_snd(), 'emblem_snd', E)
    save(emblem_tdm(), 'emblem_tdm', E)
    save(emblem_ffa(), 'emblem_ffa', E)
    save(emblem_gf(), 'emblem_gf', E)
    save(icon_person(), 'icon_person', I)
    save(icon_skull(), 'icon_skull', I)
    save(icon_bomb(), 'icon_bomb', I)
    save(icon_site(), 'icon_site', I)
    save(icon_defend(), 'icon_defend', I)
    print('done')
