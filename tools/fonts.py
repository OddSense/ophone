#!/usr/bin/env python3
"""Makes the extra fonts for the clock on the lock screen: free fonts (SIL Open Font License), cut down to the few letters a clock needs.
Usage: fonts.py <folder with nunito.ttf, serif.ttf, oswald.ttf, slab.ttf and their …-OFL.txt>. Needs fonttools."""
import json, os, sys
from fontTools import subset
from fontTools.pens.boundsPen import BoundsPen
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

FROM, OUT = sys.argv[1], os.path.join(os.path.dirname(os.path.abspath(__file__)), '../src/main/resources/assets/ophone/font')
FONTS = {'round': ('nunito', {'wght': 800}), 'serif': ('serif', {'wght': 600, 'opsz': 60}), 'tall': ('oswald', {'wght': 500}), 'slab': ('slab', None)}
SIZES = (2, 3, 4, 6, 8, 12, 20, 32)
licenses = ''
for name, (file, axes) in FONTS.items():
    font = TTFont(os.path.join(FROM, file + '.ttf'))
    if axes: font = instancer.instantiateVariableFont(font, axes)
    options = subset.Options(); options.layout_features = ['lnum', 'pnum', 'kern']; options.hinting = False; options.name_IDs = [0, 1, 2, 13, 14]
    cut = subset.Subsetter(options); cut.populate(text='0123456789: '); cut.subset(font)
    glyphs, pen = font.getGlyphSet(), BoundsPen(None)
    pen = BoundsPen(glyphs); glyphs[font.getBestCmap()[ord('1')]].draw(pen)
    high = pen.bounds[3] / font['head'].unitsPerEm
    font.save(os.path.join(OUT, name + '.ttf'))
    # Digits are 7 high, like the capital letters of the other ones.
    for size in SIZES:
        json.dump({'providers': [{'type': 'ttf', 'file': f'ophone:{name}.ttf', 'size': round(7 / high, 2), 'oversample': size, 'shift': [0.0, 0.0], 'skip': ''}, {'type': 'reference', 'id': 'minecraft:default'}]},
                  open(os.path.join(OUT, f'{name}_{size}.json'), 'w'), indent=2)
    licenses += open(os.path.join(FROM, file + '-OFL.txt')).read().strip() + '\n\n' + '-' * 100 + '\n\n'
    print(name, os.path.getsize(os.path.join(OUT, name + '.ttf')), 'bytes, size', round(7 / high, 2))
open(os.path.join(OUT, 'CLOCK_FONTS_LICENSE.txt'), 'w').write(licenses)
