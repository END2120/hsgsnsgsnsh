"""Paints the GWO PvP GUI textures (mode emblems + HUD icons) with anti-aliasing.

Every texture is painted on a 2x supersampled master, then saved in several sizes so the game can pick
the one closest to the on-screen size (Minecraft has no mipmaps for GUI textures).
"""
import math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageChops

OUT = sys.argv[1] if len(sys.argv) > 1 else 'src/main/resources/assets/gwopvp/textures/gui'
os.makedirs(OUT, exist_ok=True)

SS = 2          # supersampling of the master
M = 1024        # emblem master size (after supersampling)


def rgba(h, a=255):
    h = h.lstrip('#')
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


class Canvas:
    """Square canvas with coordinates in 'units' around the centre (unit = u pixels)."""

    def __init__(self, size, unit):
        w, h = size if isinstance(size, tuple) else (size, size)
        self.w, self.h = w * SS, h * SS
        self.n = self.h
        self.u = unit * SS
        self.c = self.h / 2
        self.cx = self.w / 2
        self.img = Image.new('RGBA', (self.w, self.h), (0, 0, 0, 0))

    def p(self, x, y):
        return (self.cx + x * self.u, self.c + y * self.u)

    def layer(self):
        return Image.new('RGBA', (self.w, self.h), (0, 0, 0, 0))

    def mask(self):
        return Image.new('L', (self.w, self.h), 0)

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
            grad = Image.new('RGBA', (1, self.h))
            for y in range(self.h):
                t = y / (self.h - 1)
                grad.putpixel((0, y), tuple(int(top[k] + (bot[k] - top[k]) * t) for k in range(4)))
            src = grad.resize((self.w, self.h))
        else:
            src = Image.new('RGBA', (self.w, self.h), color)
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
    """sizes are texture heights; width follows the canvas aspect."""
    master = canvas.img
    aspect = master.width / master.height
    for s in sizes:
        im = master.resize((max(1, round(s * aspect)), s), Image.LANCZOS)
        im = bleed(im)
        im.save(os.path.join(OUT, '%s_%d.png' % (name, s)), optimize=False)


# =====================================================================
# mode emblems (diamond badge, red chevrons, mode icon)
# =====================================================================
R = 0.86     # outer half-diagonal in units (unit = half the texture size)
LIGHT = rgba('E9F7FF')
DARK = rgba('1B3140')


def emblem_base():
    """Reference style: ice-blue rim, dark line, charcoal face with a thin inner line, red neon chevrons."""
    cv = Canvas(M, M / 2)
    outer = cv.mask(); cv.mpoly(outer, diamond(R))
    cv.shadow(outer, 0, 0.025, 12, 170)
    cv.paint(outer, (rgba('EEF9FD'), rgba('93BCCB')))
    line = cv.mask(); cv.mpoly(line, diamond(R * 0.93))
    cv.paint(line, rgba('0E1317'))
    face = cv.mask(); cv.mpoly(face, diamond(R * 0.905))
    cv.paint(face, (rgba('41494F'), rgba('1E2327')))
    # darker towards the corners (vignette on the face)
    vig = cv.mask(); cv.mellipse(vig, 0, 0, R * 0.55, R * 0.55)
    vig = ImageChops.subtract(face, vig.filter(ImageFilter.GaussianBlur(60 * SS)))
    cv.paint(vig, rgba('0E1114', 90))
    inner = cv.mask(); cv.mline(inner, diamond(R * 0.85) + [diamond(R * 0.85)[0]], 0.006)
    cv.paint(inner, rgba('A9D4E2', 80))
    # neon chevrons: glow, red tube, bright core
    tube = cv.mask(); core = cv.mask()
    specs = [(-90, R * 0.70, R * 0.12), (90, R * 0.70, R * 0.19), (180, R * 0.70, R * 0.19), (0, R * 0.70, R * 0.19)]
    for ang, d, size in specs:
        a = math.radians(ang)
        ax, ay = math.cos(a), math.sin(a)
        px, py = -ay, ax
        tipx, tipy = ax * d, ay * d
        pts = [(tipx - ax * size + px * size, tipy - ay * size + py * size), (tipx, tipy),
               (tipx - ax * size - px * size, tipy - ay * size - py * size)]
        cv.mline(tube, pts, R * 0.062)
        cv.mline(core, pts, R * 0.022)
    cv.glow(tube, rgba('FF1E34', 230), 16, 1.4)
    cv.paint(tube, rgba('E3142C'))
    cv.paint(core.filter(ImageFilter.GaussianBlur(1.2 * SS)), rgba('FF9AA6'))
    return cv


ICON_FILL = (rgba('EAF9FF'), rgba('9FCFE0'))
ICON_LINE = rgba('17232A')


def icon_paint(cv, m, details=None, light_details=None):
    """Ice-blue icon with a dark outline, like the reference; details are cut in dark, light_details on top."""
    edge = m.filter(ImageFilter.MaxFilter(13 * SS // 2 * 2 + 1))
    cv.glow(edge, rgba('9FE6FF', 70), 12, 1.0)
    cv.paint(edge, ICON_LINE)
    cv.paint(m, ICON_FILL)
    if details is not None:
        cv.paint(details, ICON_LINE)
    if light_details is not None:
        cv.paint(light_details, ICON_FILL)


def icon_glow(cv, m):
    icon_paint(cv, m)


def emblem_snd():
    """Open bomb case: lid with screen, buttons and dial; open tray in perspective."""
    cv = emblem_base()
    u = R
    m = cv.mask()
    cv.mrrect(m, -0.37 * u, -0.45 * u, 0.37 * u, 0.04 * u, 0.06 * u)                  # lid
    cv.mrrect(m, -0.31 * u, -0.50 * u, -0.17 * u, -0.40 * u, 0.02 * u)                 # lid tabs
    cv.mrrect(m, 0.17 * u, -0.50 * u, 0.31 * u, -0.40 * u, 0.02 * u)
    cv.mpoly(m, [(-0.36 * u, 0.10 * u), (0.36 * u, 0.10 * u), (0.47 * u, 0.40 * u), (-0.47 * u, 0.40 * u)])  # base
    cv.mrrect(m, -0.47 * u, 0.36 * u, 0.47 * u, 0.44 * u, 0.03 * u)
    det = cv.mask()
    cv.mrrect(det, -0.31 * u, -0.39 * u, 0.31 * u, -0.02 * u, 0.025 * u)               # lid panel
    cv.mpoly(det, [(-0.28 * u, 0.15 * u), (0.28 * u, 0.15 * u), (0.36 * u, 0.34 * u), (-0.36 * u, 0.34 * u)])  # tray
    cv.mrrect(det, -0.38 * u, 0.065 * u, 0.38 * u, 0.085 * u, 0.0)                    # hinge gap
    light = cv.mask()
    cv.mrrect(light, -0.27 * u, -0.35 * u, 0.08 * u, -0.15 * u, 0.015 * u)             # screen
    cv.mrrect(light, -0.27 * u, -0.12 * u, -0.10 * u, -0.05 * u, 0.01 * u)             # buttons
    cv.mrrect(light, -0.06 * u, -0.12 * u, 0.08 * u, -0.05 * u, 0.01 * u)
    cv.mellipse(light, 0.19 * u, -0.25 * u, 0.055 * u, 0.055 * u)                       # dial
    cv.mrrect(light, 0.13 * u, -0.12 * u, 0.26 * u, -0.05 * u, 0.01 * u)
    cv.mpoly(light, [(-0.13 * u, 0.21 * u), (0.13 * u, 0.21 * u), (0.17 * u, 0.30 * u), (-0.17 * u, 0.30 * u)])  # tray insert
    cross = cv.mask()
    cv.mline(cross, [(0.19 * u, -0.30 * u), (0.19 * u, -0.20 * u)], 0.012 * u)
    cv.mline(cross, [(0.14 * u, -0.25 * u), (0.24 * u, -0.25 * u)], 0.012 * u)
    icon_paint(cv, m, det, light)
    cv.paint(cross, ICON_LINE)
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
    det = cv.mask()
    cv.mellipse(det, -0.12 * u, -0.04 * u, 0.085 * u, 0.095 * u)
    cv.mellipse(det, 0.12 * u, -0.04 * u, 0.085 * u, 0.095 * u)
    cv.mpoly(det, [(0, 0.08 * u), (-0.045 * u, 0.16 * u), (0.045 * u, 0.16 * u)])
    for x in (-0.09, 0, 0.09):
        cv.mrrect(det, (x - 0.015) * u, 0.24 * u, (x + 0.015) * u, 0.36 * u, 0.008 * u)
    icon_paint(cv, m, det)
    return cv


def pistol_mask(cv, angle, flip):
    """Pistol silhouette pointing right, rotated by angle (deg), optionally mirrored."""
    lay = Canvas(M, M / 2)
    m = lay.mask()
    u = R * 0.8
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
    a = ImageChops.offset(a, round(0.085 * cv.u), round(0.0 * cv.u))
    b = ImageChops.offset(b, round(-0.085 * cv.u), round(0.0 * cv.u))
    # back pistol first, then the front one with its own outline so the two read separately
    icon_paint(cv, a)
    icon_paint(cv, b)
    return cv


# =====================================================================
# HUD icons (square textures; the icon fills the height)
# =====================================================================
IM = 256


def icon_person():
    """Pawn-like figure as in the reference: small round head over a rounded body."""
    cv = Canvas(IM, IM / 2)
    m = cv.mask()
    cv.mellipse(m, 0, -0.64, 0.30, 0.30)
    cv.mrrect(m, -0.42, -0.24, 0.42, 0.98, 0.26)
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


def icon_site(planted=False):
    """Flat crimson diamond (the letter is drawn with the font); planted: white slash along the upper-left edge."""
    cv = Canvas(IM, IM / 2)
    outer = cv.mask(); cv.mpoly(outer, diamond(0.86))
    cv.shadow(outer, 0, 0.03, 3, 90)
    cv.paint(outer, (rgba('9E1A2E'), rgba('8A1427')))
    inner = cv.mask(); cv.mpoly(inner, diamond(0.80))
    cv.paint(inner, (rgba('DB2A44'), rgba('B81F36')))
    if planted:
        sl = cv.mask()
        cv.mline(sl, [(-0.98, -0.10), (0.06, -1.0)], 0.075)
        cv.paint(sl, rgba('FFFFFF'))
    return cv


def icon_defend():
    """Flat teal disc."""
    cv = Canvas(IM, IM / 2)
    outer = cv.mask(); cv.mellipse(outer, 0, 0, 0.86, 0.86)
    cv.shadow(outer, 0, 0.03, 3, 90)
    cv.paint(outer, (rgba('1D7F86'), rgba('166A70')))
    inner = cv.mask(); cv.mellipse(inner, 0, 0, 0.81, 0.81)
    cv.paint(inner, (rgba('36B3BA'), rgba('24939A')))
    return cv


# =====================================================================
# mode intro bar (3-slice: left cap, middle, right cap) and the strip under it
# =====================================================================
BAR_TOP = (rgba('24282C', 232), rgba('131518', 232))
# cap geometry in units of half the bar height (bar height = 2 units, cap = 4 units wide)
CAP_MARGIN, STRIPE_W, GAP, SLANT = 0.06, 0.46, 0.18, 1.5
BAR_X = -2 + CAP_MARGIN + STRIPE_W + GAP        # top-left corner of the dark bar inside the cap


def intro_cap():
    cv = Canvas((4 * 64, 2 * 64), 64)
    bar = cv.mask()
    cv.mpoly(bar, [(BAR_X, -1), (2.2, -1), (2.2, 1), (BAR_X + SLANT, 1)])
    cv.paint(bar, BAR_TOP)
    hl = cv.mask(); cv.mpoly(hl, [(BAR_X + 0.02, -1), (2.2, -1), (2.2, -0.94), (BAR_X + 0.02 + SLANT * 0.03, -0.94)])
    cv.paint(hl, rgba('FFFFFF', 26))
    # cyan stripe parallel to the slanted end, brighter in the middle
    x0 = -2 + CAP_MARGIN
    st = cv.mask(); cv.mpoly(st, [(x0, -1), (x0 + STRIPE_W, -1), (x0 + STRIPE_W + SLANT, 1), (x0 + SLANT, 1)])
    cv.glow(st, rgba('39D5F2', 150), 3, 1.0)
    cv.paint(st, rgba('2EC7E8'))
    core = cv.mask(); cv.mpoly(core, [(x0 + 0.12, -0.92), (x0 + STRIPE_W - 0.12, -0.92), (x0 + STRIPE_W - 0.12 + SLANT * 0.96, 0.92), (x0 + 0.12 + SLANT * 0.96, 0.92)])
    core = core.filter(ImageFilter.GaussianBlur(4 * SS))
    cv.paint(core, rgba('A6F6FF', 200))
    # the canvas extends a little to the right so the edge matches the middle slice exactly; crop it
    cv.img = cv.img.crop((0, 0, cv.w, cv.h))
    return cv


def intro_mid():
    cv = Canvas((16, 128), 64)
    m = cv.mask(); cv.mrrect(m, -1, -1, 1, 1, 0)
    ImageDraw.Draw(m).rectangle([0, 0, cv.w, cv.h], fill=255)
    cv.paint(m, BAR_TOP)
    hl = cv.mask(); ImageDraw.Draw(hl).rectangle([0, 0, cv.w, round(0.03 * cv.h)], fill=255)
    cv.paint(hl, rgba('FFFFFF', 26))
    return cv


def intro_sub():
    """Translucent strip under the title bar; fades out at both ends."""
    cv = Canvas((512, 64), 32)
    m = cv.mask(); ImageDraw.Draw(m).rectangle([0, 0, cv.w, cv.h], fill=255)
    arr = np.asarray(m).astype(np.float32)
    xs = np.linspace(0, 1, cv.w)
    fade = np.clip(np.minimum(xs, 1 - xs) / 0.06, 0, 1)
    m = Image.fromarray((arr * fade[None, :]).astype(np.uint8))
    cv.paint(m, rgba('1E2124', 178))
    return cv


def top_band():
    """Soft dark band behind the top-centre icons."""
    cv = Canvas((512, 64), 32)
    xs = np.linspace(0, 1, cv.w)
    ys = np.linspace(-1, 1, cv.h)
    hx = np.clip(np.minimum(xs, 1 - xs) / 0.18, 0, 1)
    hx = hx * hx * (3 - 2 * hx)
    vy = np.exp(-(ys / 0.62) ** 4)
    a = (vy[:, None] * hx[None, :] * 255).astype(np.uint8)
    cv.paint(Image.fromarray(a), rgba('0A0D10', 120))
    return cv


def segment():
    """Slanted score segment (white, tinted in game)."""
    cv = Canvas((128, 32), 16)
    m = cv.mask()
    cv.mpoly(m, [(-3.0, -1), (4.0, -1), (3.0, 1), (-4.0, 1)])
    cv.paint(m, rgba('FFFFFF'))
    return cv


def soft_glow():
    """White radial glow (tinted in game) behind the result emblem and title."""
    n = 256
    ys, xs = np.mgrid[0:n, 0:n]
    r = np.hypot(xs - n / 2 + 0.5, ys - n / 2 + 0.5) / (n / 2)
    a = np.exp(-(r / 0.48) ** 2) * (r < 1)
    arr = np.zeros((n, n, 4), np.uint8)
    arr[..., :3] = 255
    arr[..., 3] = (a * 255).astype(np.uint8)
    cv = Canvas(n // SS, n // SS / 2)
    cv.img = Image.fromarray(arr, 'RGBA')
    return cv


def vignette():
    """Darkens the screen edges of the result screen (stretched to the screen)."""
    n = 256
    ys, xs = np.mgrid[0:n, 0:n]
    r = np.hypot((xs - n / 2 + 0.5) / (n / 2), (ys - n / 2 + 0.5) / (n / 2)) / 1.4142
    a = np.clip((r - 0.32) / 0.68, 0, 1) ** 1.6
    arr = np.zeros((n, n, 4), np.uint8)
    arr[..., 0], arr[..., 1], arr[..., 2] = 6, 10, 14
    arr[..., 3] = (a * 200).astype(np.uint8)
    cv = Canvas(n // SS, n // SS / 2)
    cv.img = Image.fromarray(arr, 'RGBA')
    return cv


def dots():
    """4x4 tile: one dark dot, tiled over the result screen."""
    im = Image.new('RGBA', (4, 4), (0, 0, 0, 0))
    im.putpixel((1, 1), (6, 10, 14, 70))
    return im


if __name__ == '__main__':
    E = [64, 128, 256, 512]
    I = [16, 32, 64, 128]
    cap = intro_cap()
    save(cap, 'intro_cap', [32, 64, 128])
    cap.img = cap.img.transpose(Image.FLIP_LEFT_RIGHT)
    save(cap, 'intro_cap_r', [32, 64, 128])
    save(intro_mid(), 'intro_mid', [32, 64, 128])
    save(intro_sub(), 'intro_sub', [16, 32, 64])
    save(top_band(), 'top_band', [32, 64])
    save(segment(), 'segment', [8, 16, 32])
    save(icon_site(True), 'icon_site_planted', I)
    dots().save(os.path.join(OUT, 'dots.png'))
    save(soft_glow(), 'glow', [64, 128])
    save(vignette(), 'vignette', [64, 128])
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
