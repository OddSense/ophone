#!/usr/bin/env python3
"""The phone's wallpapers that are drawn by a graphics chip: walls.py <names...>, or all of them without a name. Needs Pillow, and Chrome's own little program
for pictures (CHROME=<chrome-headless-shell>), which never opens a window. Each one is a small program in looks/, where '//// name' begins it and its family comes first.

Everything in them is made up here, the textures of the blocks and the shapes of the land too. Each one ends up as a large picture and a small one to choose from."""
import base64, io, json, os, re, subprocess, sys, tempfile, glob
from PIL import Image
HERE = os.path.dirname(os.path.abspath(__file__)); OUT = os.path.join(HERE, '../../src/main/resources/assets/ophone/textures/gui/wall')
CHROME = os.environ.get('CHROME') or os.path.expanduser('~/Library/Caches/blockworks/chrome-headless-shell-mac-arm64/chrome-headless-shell')
WIDE, HIGH, SMALL = 864, 1872, 240
# What they're called in the mod, and in looks/. The places have more to add up, so their edges and shadows are smooth.
NAMES = {'reef': 'hero_three', 'flow': 'hero_five', 'azure': 'hero_one', 'sunrise': 'hero_two', 'orbit': 'hero_four', 'dawn': 'dawnglass', 'spectrum': 'spectrum', 'graphite': 'graphite', 'curtain': 'curtain',
         'ember': 'orangeglow', 'deepblue': 'deepblueglow', 'silver': 'silverglow', 'horizon': 'horizon', 'nebula': 'nebula',
         'bluesilk': 'silkblue', 'firesilk': 'embers', 'greensilk': 'auroraveil', 'violetsilk': 'violetveil', 'emeraldsilk': 'emeraldveil', 'pearl': 'pearl',
         'cherryriver': 'cherrygrove', 'frozenriver': 'frozen', 'goldenforest': 'goldenwood', 'bluesteps': 'bluesteps', 'sunsetsteps': 'sunsteps', 'jadesteps': 'jade', 'whitetiles': 'whitetiles',
         'haze': 'haze', 'seaglass': 'seaglass', 'orchid': 'orchid', 'meadow': 'meadow', 'ripples': 'ripples', 'contours': 'contours', 'dots': 'dotwave', 'stripes': 'pinstripes'}
PLACES = {'cherryriver', 'frozenriver', 'goldenforest'}
read = lambda name: open(os.path.join(HERE, name)).read()

def programs():
    lib, all = read('lib.glsl'), {}
    for file in sorted(glob.glob(os.path.join(HERE, 'looks', '*.glsl'))):
        parts = re.split(r'^//// (\w+)[^\n]*\n', open(file).read(), flags=re.M); family = re.sub(r'^#include (\w+)', lambda m: read(m.group(1) + '.glsl'), parts[0], flags=re.M)
        for name, text in zip(parts[1::2], parts[2::2]):
            # Settings of one wallpaper (#define) come before the shared part of its family.
            all[name] = lib + ''.join(re.findall(r'^#define[^\n]*\n', text, flags=re.M)) + family + re.sub(r'^#define[^\n]*\n', '', text, flags=re.M)
    return all

def draw(program, samples):
    ask = json.dumps(dict(wide=WIDE, high=HIGH, samples=samples, tile=216, crop=[0, 0, 1], all=[dict(name='it', text=program)]))
    # Now and then the browser never answers. Then it's asked once more.
    for again in range(2):
        with tempfile.TemporaryDirectory() as folder:
            page = os.path.join(folder, 'p.html'); open(page, 'w').write(read('page.html').replace('ASK)', json.dumps(ask).replace('</', '<\\/') + ')', 1))
            try: got = subprocess.run([CHROME, '--use-angle=metal', f'--user-data-dir={folder}/u', '--dump-dom', 'file://' + page], capture_output=True, text=True, timeout=400).stdout
            except subprocess.TimeoutExpired: continue
        found = re.search(r'<pre id="it">data:[^,]*,([^ <]*)', got)
        if found: return Image.open(io.BytesIO(base64.b64decode(found.group(1)))).convert('RGB')
        sys.exit('It could not be drawn: ' + got[-900:])
    sys.exit('The browser never answered')

def put(picture, name, out=OUT):
    """The large one and the small one. Colors keep their full size in both, or edges between strong colors get dirty."""
    os.makedirs(os.path.join(out, 'small'), exist_ok=True)
    picture.save(os.path.join(out, name + '.jpg'), quality=93, subsampling=0, optimize=True)
    picture.resize((SMALL, round(SMALL * picture.height / picture.width)), Image.LANCZOS).save(os.path.join(out, 'small', name + '.jpg'), quality=93, subsampling=0, optimize=True)

if __name__ == '__main__':
    names = sys.argv[1:] or list(NAMES); all = programs()
    for name in names:
        if name not in NAMES: sys.exit(f'There is no {name}. There are {", ".join(NAMES)}')
    for name in names: put(draw(all[NAMES[name]], 64 if name in PLACES else 24), name); print(name)
