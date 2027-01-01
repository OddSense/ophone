#!/usr/bin/env python3
"""Writes down the outlines of the digits that the clock on the lock screen is drawn with, at a few weights of each font, so the phone can draw every weight in between.
All of them are free fonts (SIL Open Font License).
Usage: digits.py <folder with inter.ttf, serif.ttf, slab.ttf, oswald.ttf, nunito.ttf, sansarabic.ttf, balooarabic.ttf, naskh.ttf, deva.ttf, baloo.ttf, serifdeva.ttf and their …-OFL.txt>. Needs fonttools."""
import json, math, os, sys
from fontTools import subset
from fontTools.pens.basePen import BasePen
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

FROM, OUT = sys.argv[1], os.path.join(os.path.dirname(os.path.abspath(__file__)), '../src/main/resources/assets/ophone')
LATIN, ARABIC, DEVANAGARI = 0x30, 0x660, 0x966
# The name here: the file, its weights from thin to thick, the other axes, and where its digits start.
FONTS = {
    'regular': ('inter', [100, 300, 500, 700, 900], {'opsz': 32}, LATIN),
    'round': ('nunito', [200, 500, 800, 1000], {}, LATIN),
    'serif': ('serif', [200, 400, 650, 900], {'opsz': 60}, LATIN),
    'slab': ('slab', None, {}, LATIN),
    'tall': ('oswald', [200, 400, 550, 700], {}, LATIN),
    'arabic': ('sansarabic', [100, 300, 500, 700, 900], {'wdth': 100}, ARABIC),
    'arabic_round': ('balooarabic', [400, 600, 800], {}, ARABIC),
    'arabic_serif': ('naskh', [400, 550, 700], {}, ARABIC),
    'devanagari': ('deva', [100, 300, 500, 700, 900], {'wdth': 100}, DEVANAGARI),
    'devanagari_round': ('baloo', [400, 600, 800], {}, DEVANAGARI),
    'devanagari_serif': ('serifdeva', [100, 300, 500, 700, 900], {'wdth': 100}, DEVANAGARI),
}


class Curves(BasePen):
    """Every contour as corners and the places between them that the line bends toward, one after the other."""

    def __init__(self, glyphs):
        super().__init__(glyphs)
        self.all = []

    def _moveTo(self, at):
        self.all.append([at])

    def _lineTo(self, at):
        last = self.all[-1][-1]
        self.all[-1] += [((last[0] + at[0]) / 2, (last[1] + at[1]) / 2), at]

    def _qCurveToOne(self, bend, at):
        self.all[-1] += [bend, at]

    def _closePath(self):
        one = self.all[-1]
        if one[0] != one[-1]: self._lineTo(one[0])


def cut(file, letters):
    """Only what's needed of a font, as all the rest would take minutes."""
    font = TTFont(os.path.join(FROM, file + '.ttf'))
    options = subset.Options(layout_features=['lnum', 'pnum'], hinting=False)
    only = subset.Subsetter(options)
    only.populate(unicodes=letters)
    only.subset(font)
    return font


def outline(font, letter):
    glyphs = font.getGlyphSet()
    name = font.getBestCmap()[letter]
    # Digits that are all as high as capital letters, and only as wide as they need to be.
    for feature in ('lnum', 'pnum') if 'GSUB' in font else ():
        table = font['GSUB'].table
        for at in {i for one in table.FeatureList.FeatureRecord if one.FeatureTag == feature for i in one.Feature.LookupListIndex}:
            for sub in table.LookupList.Lookup[at].SubTable:
                name = getattr(getattr(sub, 'ExtSubTable', sub), 'mapping', {}).get(name, name)
    pen = Curves(glyphs)
    glyphs[name].draw(pen)
    return pen.all, glyphs[name].width


def shape(contours):
    """How its points belong together, which is the same for every weight or they couldn't be mixed."""
    return [len(one) for one in contours]


def cuts(contours, at, axis):
    """Where a line crosses it, from one side to the other."""
    found = []
    for part in contours:
        flat = []
        for i in range(0, len(part) - 2, 2):
            a, b, c = part[i:i + 3]
            flat += [tuple((1 - t) ** 2 * a[k] + 2 * t * (1 - t) * b[k] + t * t * c[k] for k in (0, 1)) for t in (j / 12 for j in range(12))]
        for p, q in zip(flat, flat[1:] + flat[:1]):
            if (p[axis] <= at) != (q[axis] <= at): found.append(p[1 - axis] + (at - p[axis]) / (q[axis] - p[axis]) * (q[1 - axis] - p[1 - axis]))
    return sorted(found)


def one(stem):
    """A one without a foot for the round font: an upright line and a shorter one that's a little thinner, both with round ends, where they meet as round as the first."""
    thin, slope, r = stem * (1 - 1.2 * stem / 1000), math.radians(31), stem / 2
    x = 270 + 0.1 * stem + thin / 2
    up = (-math.sin(slope) * (r - thin / 2), math.cos(slope) * (r - thin / 2))
    far = (x - thin / 2 + up[0]) / math.cos(slope)
    start = (x + up[0], 1000 - r + up[1])

    def line(a, b, half):
        # Half a circle around both ends, each of eight curves.
        angle, out = math.atan2(b[1] - a[1], b[0] - a[0]), []
        for middle, first in ((b, angle - math.pi / 2), (a, angle + math.pi / 2)):
            for i in range(4):
                turn = first + math.pi / 4 * i
                out += [(middle[0] + half * math.cos(turn), middle[1] + half * math.sin(turn)),
                        (middle[0] + half / math.cos(math.pi / 8) * math.cos(turn + math.pi / 8), middle[1] + half / math.cos(math.pi / 8) * math.sin(turn + math.pi / 8))]
            out += [(middle[0] + half * math.cos(first + math.pi), middle[1] + half * math.sin(first + math.pi)), None]
        out.append(out[0])
        for i, at in enumerate(out):
            if at is None: out[i] = tuple((out[i - 1][k] + out[i + 1][k]) / 2 for k in (0, 1))
        return out

    return [line((x, r), (x, 1000 - r), r), line(start, (start[0] - far * math.cos(slope), start[1] - far * math.sin(slope)), thin / 2)]


def thick(contours, part, axis, last):
    """How wide the first or the last line is that's crossed there."""
    all = [point[axis] for one in contours for point in one]
    found = cuts(contours, min(all) + (max(all) - min(all)) * part, axis)
    return round(found[-1] - found[-2] if last else found[1] - found[0])


all_fonts, licenses = {}, ''
for name, (file, weights, axes, first) in FONTS.items():
    steps = []
    for weight in weights or [None]:
        font = cut(file, [first + i for i in range(10)] + [ord(':')])
        if weight: font = instancer.instantiateVariableFont(font, dict(axes, wght=weight), overlap=instancer.OverlapMode.KEEP_AND_DONT_SET_FLAGS)
        # A digit of this font is 1000 high, without the little that round ones are higher and lower than flat ones.
        flat = [y for one in outline(font, first + 1)[0] for _, y in one]
        low, high = (0, max(flat)) if first == LATIN else (min(flat), max(flat))
        size = 1000 / (high - low)
        digits = []
        for letter in [first + i for i in range(10)] + [ord(':')]:
            contours, wide = outline(font, letter)
            digits.append(([[((x * size), (y - low) * size) for x, y in one] for one in contours], wide * size))
        if name == 'round': digits[1] = (one(thick(digits[1][0], 0.42, 1, True)), digits[1][1])
        if len({round(each[1]) for each in digits[:10]}) == 1:
            # All equally wide is for lists. In a clock there's as much room between two of them as between any others.
            for i, (contours, _) in enumerate(digits):
                left, right = min(x for part in contours for x, _ in part), max(x for part in contours for x, _ in part)
                digits[i] = ([[(x - left + 50, y) for x, y in part] for part in contours], right - left + 100)
        steps.append(digits)
    letters = []
    for i in range(11):
        ways = [step[i] for step in steps]
        assert all(shape(one[0]) == shape(ways[0][0]) for one in ways), (name, i)
        letters.append({'parts': shape(ways[0][0]), 'wide': [round(one[1]) for one in ways],
                        'at': [[round(k) for part in one[0] for point in part for k in point] for one in ways]})
    # How thick the upright and the flat lines are at each weight: of a one and a seven, or of a five and a zero that are both only a ring.
    upright, flat = [], []
    for step in steps:
        if first == LATIN: upright.append(thick(step[1][0], 0.42, 1, True)); flat.append(thick(step[7][0], 0.3, 0, True))
        else: ring = step[5 if first == ARABIC else 0][0]; upright.append(thick(ring, 0.5, 1, True)); flat.append(thick(ring, 0.5, 0, False))
    all_fonts[name] = {'weights': weights or [600], 'upright': upright, 'flat': flat, 'digits': letters}
    print(name, 'upright', upright, 'flat', flat)
for file in dict.fromkeys(one[0] for one in FONTS.values()):
    licenses += open(os.path.join(FROM, file + '-OFL.txt')).read().strip() + '\n\n' + '-' * 100 + '\n\n'
json.dump(all_fonts, open(os.path.join(OUT, 'digits.json'), 'w'), separators=(',', ':'))
open(os.path.join(OUT, 'DIGITS_LICENSE.txt'), 'w').write(licenses)
print(os.path.getsize(os.path.join(OUT, 'digits.json')), 'bytes')
