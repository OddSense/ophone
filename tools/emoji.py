#!/usr/bin/env python3
"""Makes the emoji: what there is, what it's called, and pictures for computers that have none of Apple's.
Usage: emoji.py <folder>. The folder needs emoji-test.txt (unicode.org/Public/emoji/16.0), en.xml (words to find them by, from github.com/unicode-org/cldr,
common/annotations), noto.ttf and noto-LICENSE.txt (github.com/googlefonts/noto-emoji, 2D/fonts, SIL Open Font License), and names.txt: what Apple's font calls the
picture of each one, which only a Mac can say. Needs fonttools, Pillow, and uharfbuzz."""
import io, json, os, re, struct, sys, xml.etree.ElementTree as ET
import uharfbuzz as hb
from fontTools.ttLib import TTFont
from PIL import Image

FROM = sys.argv[1]; OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../src/main/resources/assets/ophone')
GROUPS = ['Smileys & Emotion', 'People & Body', 'Animals & Nature', 'Food & Drink', 'Activities', 'Travel & Places', 'Objects', 'Symbols', 'Flags']
SIZE, FIRST, WIDE = 72, 0xE000, 11
read = lambda name: open(os.path.join(FROM, name), encoding='utf-8').read()

apple = dict(line.split('\t') for line in read('names.txt').splitlines())
words = {}
for one in ET.fromstring(read('en.xml')).iter('annotation'):
    if one.get('type') != 'tts': words[one.get('cp').replace('\ufe0f', '')] = [w.strip() for w in one.text.split('|')]
all, tones, group = [], [], ''
for line in read('emoji-test.txt').splitlines():
    if line.startswith('# group: '): group = line[9:]
    found = re.match(r'^([0-9A-F ]+?)\s*; fully-qualified\s*# \S+ E[\d.]+ (.*)$', line)
    if not found: continue
    code, name = found.groups(); glyph = apple.get(code, ''); glyph = '' if re.search(r'[ !?]', glyph) else glyph
    if re.search('1F3F[B-F]', code):
        if glyph: tones.append((code, glyph))
        continue
    text = ''.join(chr(int(c, 16)) for c in code.split())
    more = [w for w in words.get(text.replace('\ufe0f', ''), []) if w.lower() not in name.lower()]
    all.append((GROUPS.index(group), code, glyph, name, more))

# ---------------------------------------------------------------- the free pictures
font, shaper = TTFont(os.path.join(FROM, 'noto.ttf')), hb.Font(hb.Face(open(os.path.join(FROM, 'noto.ttf'), 'rb').read()))
order, strike = font.getGlyphOrder(), font['CBDT'].strikeData[0]
def picture(code):
    text = hb.Buffer(); text.add_str(''.join(chr(int(c, 16)) for c in code.split())); text.guess_segment_properties(); hb.shape(shaper, text)
    glyphs = [order[one.codepoint] for one in text.glyph_infos if order[one.codepoint] in strike]
    if len(glyphs) != 1: return b''
    image = Image.open(io.BytesIO(strike[glyphs[0]].imageData)).convert('RGBA'); high = round(SIZE * image.height / image.width)
    square = Image.new('RGBA', (SIZE, SIZE)); square.paste(image.resize((SIZE, high), Image.LANCZOS), (0, (SIZE - high) // 2))
    out = io.BytesIO(); square.quantize(64, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.NONE).save(out, 'PNG', optimize=True)
    return out.getvalue()
pictures = [picture(code) for _, code, *_ in all] + [picture(code) for code, _ in tones]
print('without a free picture:', [one[3] for one, p in zip(all, pictures) if not p][:20])
os.makedirs(os.path.join(OUT, 'emoji'), exist_ok=True)
with open(os.path.join(OUT, 'emoji/pictures.bin'), 'wb') as file:
    file.write(struct.pack('>I', len(pictures))); at = 4 + 4 * (len(pictures) + 1)
    for one in pictures + [b'']: file.write(struct.pack('>I', at)); at += len(one)
    for one in pictures: file.write(one)
with open(os.path.join(OUT, 'emoji/list.txt'), 'w', encoding='utf-8') as file:
    for number, code, glyph, name, more in all: file.write('\t'.join([str(number), code, glyph, name, ' '.join(more)]) + '\n')
with open(os.path.join(OUT, 'emoji/tones.txt'), 'w', encoding='utf-8') as file:
    for code, glyph in tones: file.write(code + '\t' + glyph + '\n')
open(os.path.join(OUT, 'emoji/LICENSE.txt'), 'w').write('The pictures are from Noto Color Emoji by Google.\nThe names and words are from Unicode, Inc., https://www.unicode.org/license.txt\n\n' + read('noto-LICENSE.txt'))

# Each one is a letter of its own for the phone, which takes room but has nothing to draw, see Emoji.java.
folder = os.path.join(OUT, 'font')
json.dump({'providers': [{'type': 'space', 'advances': {chr(FIRST + i): WIDE for i in range(len(all) + len(tones))}}]}, open(os.path.join(folder, 'emoji.json'), 'w'))
for name in os.listdir(folder):
    if not name.endswith('.json') or name == 'emoji.json': continue
    path = os.path.join(folder, name); made = json.load(open(path)); link = {'type': 'reference', 'id': 'ophone:emoji'}
    if link not in made['providers']: made['providers'].insert(0, link)
    json.dump(made, open(path, 'w'), indent=2)
print(len(all), 'emoji,', len(tones), 'with other skins,', sum(map(len, pictures)) // 1000, 'KB of pictures')
