"""Builds the mod's GUI fonts from OFL sources (Montserrat, Roboto, Noto Sans CJK JP).

- static instances of the variable fonts (Montserrat Bold/Black, Roboto Condensed Medium/SemiBold/Bold)
- Japanese fallback: Noto Sans CJK JP Regular, subset to kana + the characters used in the language files,
  converted from CFF to TrueType outlines (Minecraft's stb_truetype loader)
Every output is renamed ("GwoPvp ...") because it is a modified version (OFL 1.1).

usage: python3 tools/make_fonts.py <repo root>
"""
import json, os, sys
from fontTools.ttLib import TTFont, TTCollection, newTable
from fontTools.varLib import instancer
from fontTools import subset
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.pens.ttGlyphPen import TTGlyphPen

ROOT = sys.argv[1] if len(sys.argv) > 1 else '.'
OUT = os.path.join(ROOT, 'src/main/resources/assets/gwopvp/font')
GF = '/usr/share/fonts/truetype/google-fonts/ofl/'
NOTO = '/usr/share/fonts/opentype/noto/'
GFREPO = os.environ.get('GOOGLE_FONTS', '/home/claude/google/fonts/ofl/')  # checkout of github.com/google/fonts

LATIN = set(range(0x20, 0x7F)) | set(range(0xA0, 0x100)) | {0x2013, 0x2014, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022, 0x2026, 0x00D7, 0x2192}


def rename(font, family, style):
    name = font['name']
    full = family + ' ' + style
    ps = (family + '-' + style).replace(' ', '')
    for rec in list(name.names):
        if rec.nameID in (1, 2, 3, 4, 6, 16, 17, 21, 22, 25):
            name.removeNames(nameID=rec.nameID)
    for nid, val in ((1, full), (2, 'Regular'), (3, ps + ';gwopvp'), (4, full), (6, ps)):
        name.setName(val, nid, 3, 1, 0x409)
        name.setName(val, nid, 1, 0, 0)


def do_subset(font, codepoints):
    opts = subset.Options()
    opts.layout_features = ['kern', 'liga', 'palt'] if False else ['kern']
    opts.name_IDs = ['*']
    opts.notdef_outline = True
    opts.glyph_names = False
    opts.hinting = False
    opts.drop_tables += ['GSUB', 'GPOS', 'DSIG', 'STAT', 'MVAR', 'HVAR', 'VVAR', 'avar', 'fvar', 'gvar']
    s = subset.Subsetter(opts)
    s.populate(unicodes=sorted(codepoints))
    s.subset(font)


def cff_to_glyf(font):
    """Replace CFF outlines with quadratic TrueType outlines."""
    glyph_order = font.getGlyphOrder()
    gs = font.getGlyphSet()
    glyf = newTable('glyf')
    glyf.glyphOrder = glyph_order
    glyf.glyphs = {}
    for gname in glyph_order:
        pen = TTGlyphPen(gs)
        try:
            gs[gname].draw(Cu2QuPen(pen, max_err=1.0, reverse_direction=True))
        except Exception:
            pass
        glyf.glyphs[gname] = pen.glyph()
    font['glyf'] = glyf
    font['loca'] = newTable('loca')
    maxp = font['maxp']
    maxp.tableVersion = 0x00010000
    for attr in ('maxZones', 'maxTwilightPoints', 'maxStorage', 'maxFunctionDefs', 'maxInstructionDefs',
                 'maxStackElements', 'maxSizeOfInstructions', 'maxComponentElements'):
        setattr(maxp, attr, 0)
    maxp.maxZones = 1
    maxp.maxPoints = maxp.maxContours = maxp.maxCompositePoints = maxp.maxCompositeContours = maxp.maxComponentDepth = 0
    for t in ('CFF ', 'VORG'):
        if t in font:
            del font[t]
    font['head'].glyphDataFormat = 0
    font['head'].indexToLocFormat = 0
    font.sfntVersion = '\x00\x01\x00\x00'
    post = font['post']
    post.formatType = 3.0


def static(src, axes, family, style, out, codepoints=LATIN):
    f = TTFont(src)
    f = instancer.instantiateVariableFont(f, axes)
    do_subset(f, codepoints)
    rename(f, family, style)
    f.save(os.path.join(OUT, out))
    return os.path.getsize(os.path.join(OUT, out))


def respace(font, tracking=0, space=None):
    """Tighter / wider letter spacing (font units) and word space: Minecraft has no tracking of its own."""
    cm = font.getBestCmap()
    sp = {cm[c] for c in (0x20, 0xA0) if c in cm}
    for g, (adv, lsb) in list(font['hmtx'].metrics.items()):
        if g in sp:
            font['hmtx'].metrics[g] = (space if space is not None else adv, lsb)
        elif adv:
            font['hmtx'].metrics[g] = (max(0, adv + tracking), lsb)


def wide_digits(font, ratio, stem=0.155, bearing=0.04):
    """Widens the digits to ratio x cap height while keeping their stems; equal side bearings (all in cap heights)."""
    gs = font.getGlyphSet()
    cm = font.getBestCmap()
    glyf = font['glyf']
    cap = glyf[cm[ord('H')]].yMax
    for ch in '0123456789':
        name = cm[ord(ch)]
        pen = TTGlyphPen(None)
        gs[name].draw(DecomposeTo(gs, pen))
        gl = pen.glyph()
        gl.recalcBounds(glyf)
        x0, x1 = gl.xMin, gl.xMax
        extra = 0 if ch == '1' else max(0, ratio * cap - (x1 - x0))
        a, b, off = x0 + stem * cap, x1 - stem * cap, bearing * cap - x0
        for i, (x, y) in enumerate(gl.coordinates):
            k = 0.0 if x <= a else 1.0 if x >= b else (x - a) / (b - a)
            gl.coordinates[i] = (round(x + extra * k + off), y)
        gl.recalcBounds(glyf)
        glyf[name] = gl
        font['hmtx'].metrics[name] = (round(gl.xMax + bearing * cap), gl.xMin)


def slash_zero(font, thick=0.075):
    """Adds a diagonal stroke through the counter of the zero."""
    gs = font.getGlyphSet()
    name = font.getBestCmap()[ord('0')]
    from fontTools.pens.recordingPen import DecomposingRecordingPen
    from fontTools.pens.boundsPen import BoundsPen
    rec = DecomposingRecordingPen(gs); gs[name].draw(rec)
    bp = BoundsPen(gs); gs[name].draw(bp)
    x0, y0, x1, y1 = bp.bounds
    # counter = bounds of the smallest contour
    boxes, cur = [], []
    for op, args in rec.value:
        cur += [a for a in args if a is not None]
        if op in ('closePath', 'endPath'):
            xs = [q[0] for q in cur]; ys = [q[1] for q in cur]
            boxes.append((min(xs), min(ys), max(xs), max(ys))); cur = []
    ix0, iy0, ix1, iy1 = min(boxes, key=lambda b: (b[2] - b[0]) * (b[3] - b[1]))
    h = y1 - y0
    pad = h * 0.02
    a, b = (ix0 - pad, iy0 + h * 0.09), (ix1 + pad, iy1 - h * 0.09)
    dx, dy = b[0] - a[0], b[1] - a[1]
    ln = (dx * dx + dy * dy) ** 0.5
    nx, ny = -dy / ln * h * thick / 2, dx / ln * h * thick / 2
    pen = TTGlyphPen(None)
    gs[name].draw(DecomposeTo(gs, pen))
    quad = [(a[0] + nx, a[1] + ny), (b[0] + nx, b[1] + ny), (b[0] - nx, b[1] - ny), (a[0] - nx, a[1] - ny)]
    pen.moveTo(quad[0])
    for q in quad[1:]:
        pen.lineTo(q)
    pen.closePath()
    font['glyf'][name] = pen.glyph()


def DecomposeTo(gs, pen):
    from fontTools.pens.basePen import DecomposingPen

    class P(DecomposingPen):
        skipMissingComponents = True

        def moveTo(self, *a): pen.moveTo(*a)
        def lineTo(self, *a): pen.lineTo(*a)
        def curveTo(self, *a): pen.curveTo(*a)
        def qCurveTo(self, *a): pen.qCurveTo(*a)
        def closePath(self): pen.closePath()
        def endPath(self): pen.endPath()
    return P(gs)


def shaped(src, axes, family, style, out, tracking=0, space=None, zero=False, digits=None):
    """Static instance with adjusted spacing (and a slashed zero)."""
    f = instancer.instantiateVariableFont(TTFont(src), axes)
    do_subset(f, LATIN)
    respace(f, tracking, space)
    if digits:
        wide_digits(f, digits)
    if zero:
        slash_zero(f)
    rename(f, family, style)
    f.save(os.path.join(OUT, out))
    return os.path.getsize(os.path.join(OUT, out))


def japanese_chars():
    chars = set(range(0x3041, 0x3097)) | set(range(0x30A0, 0x3100)) | set(range(0x3000, 0x3020)) | set(range(0xFF01, 0xFF5F))
    chars |= {0x30FC, 0x30FB, 0x2025, 0x2026, 0x00D7}
    lang = os.path.join(ROOT, 'src/main/resources/assets/gwopvp/lang')
    for fn in os.listdir(lang):
        for v in json.load(open(os.path.join(lang, fn), encoding='utf-8')).values():
            chars |= {ord(c) for c in v if ord(c) > 0x2E7F}
    return chars


def noto(weight_file, family, style, out, chars):
    col = TTCollection(NOTO + weight_file)
    f = col.fonts[0]  # Noto Sans CJK JP
    do_subset(f, chars)
    cff_to_glyf(f)
    rename(f, family, style)
    f.save(os.path.join(OUT, out))
    return os.path.getsize(os.path.join(OUT, out))


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    sizes = {}
    sizes['montserrat_bold.ttf'] = static(GF + 'montserrat/Montserrat[wght].ttf', {'wght': 700}, 'GwoPvp Montserrat', 'Bold', 'montserrat_bold.ttf')
    for w, st in ((500, 'Medium'), (600, 'SemiBold'), (700, 'Bold')):
        fn = 'roboto_condensed_%s.ttf' % st.lower()
        sizes[fn] = static(GF + 'roboto/Roboto[wdth,wght].ttf', {'wdth': 75, 'wght': w}, 'GwoPvp Roboto Condensed', st, fn)
    # result screen: wide heavy title, tall numbers with a slashed zero, narrow labels
    saira = GFREPO + 'saira/Saira[wdth,wght].ttf'
    if os.path.exists(saira):
        sizes['saira_title.ttf'] = shaped(saira, {'wdth': 116, 'wght': 800}, 'GwoPvp Saira', 'Title', 'saira_title.ttf', tracking=-50, space=185)
        sizes['saira_caption.ttf'] = shaped(saira, {'wdth': 87, 'wght': 500}, 'GwoPvp Saira', 'Caption', 'saira_caption.ttf', tracking=14)
        sizes['saira_label.ttf'] = shaped(saira, {'wdth': 75, 'wght': 600}, 'GwoPvp Saira', 'Label', 'saira_label.ttf')
        sizes['teko_score.ttf'] = shaped(GFREPO + 'teko/Teko[wght].ttf', {'wght': 420}, 'GwoPvp Teko', 'Score', 'teko_score.ttf', zero=True, digits=0.565)
    jp = japanese_chars()
    # Japanese is always regular weight (one file shared by every font id)
    sizes['noto_jp_regular.ttf'] = noto('NotoSansCJK-Regular.ttc', 'GwoPvp JP Subset', 'Regular', 'noto_jp_regular.ttf', jp)
    for k, v in sizes.items():
        print('%-34s %7.1f KB' % (k, v / 1024))
    print('japanese chars:', len(jp))
