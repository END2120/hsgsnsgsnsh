"""Builds the mod's GUI fonts from OFL sources (Montserrat, Roboto, Noto Sans CJK JP).

- static instances of the variable fonts (Montserrat Bold/Black, Roboto Condensed Medium/SemiBold/Bold)
- Japanese fallbacks: Noto Sans CJK JP subset to kana + the characters used in the language files,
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
    sizes['montserrat_black.ttf'] = static(GF + 'montserrat/Montserrat[wght].ttf', {'wght': 900}, 'GwoPvp Montserrat', 'Black', 'montserrat_black.ttf')
    for w, st in ((500, 'Medium'), (600, 'SemiBold'), (700, 'Bold')):
        fn = 'roboto_condensed_%s.ttf' % st.lower()
        sizes[fn] = static(GF + 'roboto/Roboto[wdth,wght].ttf', {'wdth': 75, 'wght': w}, 'GwoPvp Roboto Condensed', st, fn)
    jp = japanese_chars()
    for wf, st in (('NotoSansCJK-Medium.ttc', 'Medium'), ('NotoSansCJK-Bold.ttc', 'Bold'), ('NotoSansCJK-Black.ttc', 'Black')):
        fn = 'noto_jp_%s.ttf' % st.lower()
        sizes[fn] = noto(wf, 'GwoPvp JP Subset', st, fn, jp)
    for k, v in sizes.items():
        print('%-34s %7.1f KB' % (k, v / 1024))
    print('japanese chars:', len(jp))
