#!/usr/bin/env python3
"""Draws the phone's pictures into the mod: app icons, small symbols, weather, and the wallpaper. They're vector shapes, so everything stays smooth
at any size. Needs Pillow and numpy, and Chrome's own little program for pictures (CHROME=<chrome-headless-shell>), which never opens a window.

The symbols are from Ionicons (MIT), the logos from Simple Icons (CC0) and the few letters from Inter (OFL), all next to this in art/. Some icons are
shaped after the real ones, by measuring those. Every other picture is an own design. Names of steps or apps after it draw only those:
art.py symbols walls, or art.py clock siri."""
import json, math, os, re, subprocess, sys, tempfile
from concurrent.futures import ProcessPoolExecutor
import numpy as np
from PIL import Image, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '../src/main/resources/assets/ophone/textures/gui')
CHROME = os.environ.get('CHROME', os.path.expanduser('~/Library/Caches/blockworks/chrome-headless-shell-mac-arm64/chrome-headless-shell'))

def shoot(body, width, height, scale=1):
    """What Chrome makes of some shapes."""
    with tempfile.TemporaryDirectory() as folder:
        page, picture = os.path.join(folder, 'art.html'), os.path.join(folder, 'art.png')
        open(page, 'w').write(f'<!doctype html><meta charset=utf-8><style>*{{margin:0}}body{{width:{width}px;height:{height}px;position:relative;overflow:hidden}}svg{{position:absolute}}</style>{body}')
        subprocess.run([CHROME, '--hide-scrollbars', '--default-background-color=00000000', f'--force-device-scale-factor={scale}', f'--window-size={width},{height}',
                        f'--user-data-dir={folder}/user', f'--screenshot={picture}', 'file://' + page], check=True, stderr=subprocess.DEVNULL, timeout=60)
        return Image.open(picture).convert('RGBA').copy()

def inside(folder, name):
    """The shapes of a file, without the frame around them."""
    text = open(os.path.join(HERE, 'art', folder, name + '.svg')).read()
    return re.sub(r'<title>.*?</title>', '', re.search(r'<svg[^>]*>(.*)</svg>', text, re.S).group(1), flags=re.S)

def ion(name, x, y, size, color, stroke=32, turn=0):
    return f'<g transform="translate({x} {y}) scale({size / 512}) rotate({turn} 256 256)" fill="{color}" stroke="none" style="--w:{stroke}">{shape(name, color, stroke)}</g>'

def shape(name, color, stroke):
    text = DRAWN[name] if name in DRAWN else inside('marks', name)
    # Their lines take the color around them, which only works inside a page.
    text = text.replace('currentColor', color).replace('#000', color)
    text = re.sub(r'class="([^"]*)"', lambda m: ('fill="none" ' if 'fill-none' in m.group(1) else '') + (f'stroke-width="{stroke}" stroke="{color}"' if 'stroke-width' in m.group(1) else ''), text)
    return text.replace('stroke-width="32"', f'stroke-width="{stroke}"').replace('stroke-width="48"', f'stroke-width="{max(stroke, 48)}"')

LETTERS = json.load(open(os.path.join(HERE, 'art/letters.json')))
def letters(text, x, y, tall, color, weight='semibold', tight=0):
    """Text as shapes with its middle at a place. Tall is how high a capital letter is."""
    scale = tall / 727.5; glyphs = [LETTERS[weight][c] for c in text]; at = -(sum(wide for wide, _ in glyphs) + tight * (len(text) - 1)) / 2; body = ''
    for wide, path in glyphs:
        body += f'<path transform="translate({at:.1f} 363.8)" d="{path}"/>'; at += wide + tight
    return f'<g transform="translate({x} {y}) scale({scale:.5f})" fill="{color}" stroke="none">{body}</g>'

# ---------------------------------------------------------------- the apps, without round corners, which the phone cuts itself

def fade(id, *stops, x2=0, y2=1): return f'<linearGradient id="{id}" x1="0" y1="0" x2="{x2}" y2="{y2}">' + ''.join(f'<stop offset="{at}" stop-color="{color}"/>' for at, color in stops) + '</linearGradient>'
def glyph(folder, name, size, color, x=0, y=0):
    """A logo in the middle, on its grid of 24."""
    return f'<g transform="translate({50 - size / 2 + x} {50 - size / 2 + y}) scale({size / 24})" fill="{color}">{inside(folder, name)}</g>'
FULL_G = [('#EA4335', 'M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z'),
          ('#4285F4', 'M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z'),
          ('#FBBC05', 'M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z'),
          ('#34A853', 'M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z')]
def plain(*stops): return fade('g', *stops), '<rect width="100" height="100" fill="url(#g)"/>'
PAPER = plain((0, '#ffffff'), (1, '#ffffff'))
GROUND = '<rect width="100" height="100" fill="url(#g)"/>'
# What's behind Apple's own, and behind everything that's made like those.
SILK, COAL = plain((0, '#ffffff'), (.08, '#fefefe'), (.5, '#f4f5f5'), (1, '#e9e9e9')), plain((0, '#323233'), (1, '#111111'))
def traced(name, *fills):
    """A logo whose outlines are measured on the real icon, where they belong on it. It has up to three parts, and one without a color is left out."""
    return ''.join(path.replace('<path ', f'<path fill="{fill}" ', 1) for path, fill in zip(re.findall(r'<path[^>]*/>', inside('shapes', name)), fills) if fill)
WHITE, GREEN = plain((0, '#ffffff'), (.5, '#fdfdfd'), (1, '#eeeeef')), plain((0, '#56f270'), (1, '#1ecf3c'))
CLOUD = 'M26.400 76.250A14.550 14.550 0 0 1 23 47.550A18.040 18.040 0 0 1 58.300 42.300A17.250 17.250 0 1 1 62.600 76.250z'
def milk(id, above, below): return f'<linearGradient id="{id}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity="{above}"/><stop offset="1" stop-color="#fff" stop-opacity="{below}"/></linearGradient>'
ARROW = 'M384 455c-11 0-19 7-23 17L261 730c-9 24 16 37 34 19l75-79c8-9 20-9 28 0l75 79c18 18 43 5 34-19L407 472c-4-10-12-17-23-17z'
def inlay(id, *stops, y=False): return f'<linearGradient id="{id}" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="{0 if y else 1000}" y2="{1000 if y else 0}">' + ''.join(f'<stop offset="{at}" stop-color="{color}" stop-opacity="{much}"/>' for at, color, much in stops) + '</linearGradient>'
def soft_(id, much): return f'<filter id="{id}" filterUnits="userSpaceOnUse" x="-100" y="-100" width="1200" height="1200" color-interpolation-filters="sRGB"><feGaussianBlur stdDeviation="{much}"/></filter>'
# The lens of the camera, on a grid of 1000: light from above, the same light once more from below, and a ring of glass around that.
LENS = (fade('ring', (0, '#8c8c8c'), (1, '#4c4c4e')) + inlay('in', (0, '#262433', 1), (.3, '#1c1f2f', 1), (.7, '#24263d', 1), (.95, '#33375a', 1), (1, '#33375a', 1), y=True) +
        '<radialGradient id="deep"><stop offset="0" stop-color="#17171f"/><stop offset=".62" stop-color="#15161f"/><stop offset=".78" stop-color="#181b28" stop-opacity=".8"/><stop offset="1" stop-color="#1c2036" stop-opacity="0"/></radialGradient>' +
        ''.join(f'<clipPath id="r{r}"><circle cx="500" cy="500" r="{r}"/></clipPath>' for r in (347, 318)) + soft_('b1', 22) + soft_('b2', 17) + soft_('b3', 11) + soft_('b4', 3) +
        inlay('up', (.25, '#7a5048', 1), (.33, '#a183a8', 1), (.42, '#9aa0f0', 1), (.55, '#92a8f8', 1), (.64, '#5d9cf0', 1), (.74, '#0d5cb0', 1)) +
        inlay('lo', (.22, '#0c3a70', 1), (.33, '#2f86e0', 1), (.46, '#98baff', 1), (.58, '#b4b4fa', 1), (.67, '#b49cc4', 1), (.76, '#80544e', 1), (.82, '#4a2f2c', 1)) +
        inlay('round', (.14, '#14406f', 0), (.2, '#1f5a9a', .9), (.3, '#5a92e6', 1), (.42, '#98b6ff', 1), (.55, '#a5baff', 1), (.68, '#b8a4dc', 1), (.78, '#8c6068', .95), (.86, '#4a2f38', 0)) +
        inlay('arc', (.16, '#77747e', 0), (.4, '#77747e', .8), (.6, '#77747e', .8), (.84, '#77747e', 0)) + inlay('v', (.6, '#000000', 1), (.78, '#ffffff', 1), y=True) + inlay('w', (.62, '#000000', 1), (.74, '#ffffff', 1), y=True) + ''.join(f'<mask id="{m}" maskUnits="userSpaceOnUse" x="0" y="0" width="1000" height="1000"><rect width="1000" height="1000" fill="url(#{g})"/></mask>' for m, g in (('mv', 'v'), ('mw', 'w'))))
LENS_IN = ('<g transform="translate(15.625 15.625) scale(.06875)"><circle cx="500" cy="500" r="497" fill="url(#in)"/><circle cx="500" cy="500" r="470" fill="url(#deep)"/>'
           '<g clip-path="url(#r347)"><path fill="url(#up)" filter="url(#b1)" d="M290 80H710L748 262C690 330 610 428 510 428C410 428 330 330 256 280z"/><path fill="#c4e0ff" filter="url(#b1)" d="M392 214H606C640 300 575 420 510 420C445 420 380 310 392 214z"/><ellipse cx="502" cy="330" rx="62" ry="78" fill="#d9f3ff" filter="url(#b1)"/></g>'
           '<path fill="none" stroke="#dbe8ff" stroke-opacity=".75" stroke-width="3" d="M279 259A327 327 0 0 1 721 259"/><circle cx="501" cy="306" r="36" fill="#f2ffff" filter="url(#b4)"/>'
           '<ellipse cx="500" cy="590" rx="120" ry="55" fill="#38405e" opacity=".75" filter="url(#b1)"/>'
           '<g clip-path="url(#r318)"><path fill="url(#lo)" filter="url(#b1)" d="M262 622C350 672 440 656 500 656C560 656 650 668 738 606L775 740L620 870H380L230 740z"/><path fill="#8ec4ff" filter="url(#b2)" d="M352 690C420 730 590 730 650 684C650 760 580 830 500 830C420 830 360 780 352 690z"/><path fill="#e2ffff" filter="url(#b3)" d="M396 712C450 738 560 738 616 706C606 762 552 780 500 780C448 780 408 764 396 712z"/></g>'
           '<g fill="none"><circle cx="500" cy="500" r="370" stroke="url(#round)" stroke-width="46" mask="url(#mv)"/><g mask="url(#mw)"><circle cx="500" cy="500" r="332.500" stroke="#444a72" stroke-width="29"/><circle cx="500" cy="500" r="331" stroke="#b4c6ff" stroke-width="3"/></g>'
           '<path stroke="url(#arc)" stroke-width="16" filter="url(#b4)" d="M140 176A485 485 0 0 1 860 176"/><path stroke="#565b86" stroke-opacity=".6" stroke-width="8" filter="url(#b4)" d="M860 824A485 485 0 0 1 140 824"/></g></g>')

# Two hooks around each other, the second one is the first turned around.
HEARD = ''.join(f'<path{more} d="M42.800 28.800L34.400 37.600A13.300 13.300 0 0 0 53.200 56.400L56.200 53.200"/>' for more in ('', ' transform="rotate(180 50 50)"'))
# A line somebody has drawn without lifting the pen.
SCRIBBLE = 'M23.250 60.700C27 48.500 34.200 34.500 41.600 34.500C51.300 34.500 43.800 54.200 51.300 54.200C58.300 54.200 57.800 39.500 65.400 39.500C73.500 39.500 68.800 53.100 74.700 53.100C79.800 53.100 80 42 88.700 41.100'
class Layer:
    """One piece of glass. What it darkens with is a color of what's below, as it lets some of that through."""
    def __init__(self, body, dark=None, defs='', frost=0, flat=False, shadow=1.0, wheel=False, edge=1.0, light=None): self.body, self.dark, self.defs, self.frost, self.flat, self.shadow, self.wheel, self.edge, self.light = body, dark, defs, frost, flat, shadow, wheel, edge, max(edge, .5) if light is None else light
def gear(tip, base, inner, teeth, spokes=False):
    """The wheel in Settings: teeth that get narrower, and three spokes with round corners between them."""
    step = 2 * math.pi / teeth; at = lambda r, a: f'{50 + r * math.cos(a):.3f} {50 + r * math.sin(a):.3f}'
    edge = 'M' + 'L'.join(at(r, i * step + k * step) for i in range(teeth) for r, k in ((base, -.36), (tip, -.17), (tip, .17), (base, .36))) + 'z'
    if not spokes: return f'<path fill-rule="evenodd" fill="#fff" stroke="none" d="{edge}M{50 - inner} 50a{inner} {inner} 0 1 0 {inner * 2} 0a{inner} {inner} 0 1 0 {-inner * 2} 0z"/>'
    round_, half = 3.6, 3.7; r, d = inner - round_, half + round_; off = math.asin(d / r); holes = ''
    for i in range(3):
        a = i * 2 * math.pi / 3; b = a + 2 * math.pi / 3
        holes += f'<path d="M{at(d / math.sin(math.pi / 3), (a + b) / 2)}L{at(r, a + off)}A{r} {r} 0 0 1 {at(r, b - off)}z"/>'
    return (f'<mask id="holes" maskUnits="userSpaceOnUse" x="0" y="0" width="100" height="100"><rect width="100" height="100" fill="#fff"/><g fill="#000" stroke="#000" stroke-width="{round_ * 2}" stroke-linejoin="round">{holes}</g><circle cx="50" cy="50" r="2.600" fill="#000"/></mask>'
            f'<path mask="url(#holes)" fill="url(#t)" d="{edge}"/>')
HANDSET = 'M18.500 25C18.500 21.500 23 18.500 26 18c2.500-.4 4 .2 5.200 2.200L38 31.200c1.400 2.300 1 4.300-.2 6.400L35 42.200c-1 1.800-.8 3.200.2 5.200 3.800 7.400 10.200 13.800 17.800 17.600 2 1 3.400 1.100 5 0l4.800-3.200c2-1.300 3.800-1.400 6-.0l10.800 7c2.200 1.400 2.600 3 2 5.200-1 3.400-5.100 7.500-10.100 7.500-9.500 0-23.500-6-35-17.500S18.500 36 18.500 25z'
NOTE = 'M400 217L733 152Q763 146 763 180V680C763 745 710 782 645 782C595 782 562 742 562 700C562 655 590 627 640 617L695 606Q723 600 723 570V342Q723 318 700 322L436 376Q412 381 412 408V752C412 815 360 853 292 853C245 853 211 815 211 772C211 727 240 698 290 688L345 677Q373 671 373 641V248Q373 222 400 217z'
def big(body): return f'<g transform="scale({100 / 1024})">{body}</g>'
BLACK = plain((0, '#29292c'), (1, '#060607'))
def spot(x, y, r, turn): return f'{x + r * math.sin(math.radians(turn)):.2f} {y - r * math.cos(math.radians(turn)):.2f}'
def arc(x, y, r, start, end): return f'M{spot(x, y, r, start)}A{r} {r} 0 {int(abs(end - start) > 180)} {int(end > start)} {spot(x, y, r, end)}'
# The face of a clock, whose lines end where a square with round corners would be. It has an own color for the numbers, and one for the minutes.
def rim(turn, half=44.44, r=21.5):
    x, y = sorted((abs(math.sin(math.radians(turn))), abs(math.cos(math.radians(turn))))); u = half - r
    if half * x / y <= u: return half / y
    b = u * (x + y); return b + math.sqrt(b * b - 2 * u * u + r * r)
def tick(i):
    end = rim(i * 6); long, wide, color = (6.2, 1.1, '{dim}') if i % 5 else (15.3, 1.5, '{ink}') if i % 15 else (9.3, 1.5, '{ink}')
    return f'<path stroke="{color}" stroke-width="{wide}" stroke-linecap="round" d="M{spot(50, 50, end - wide / 2, i * 6)}L{spot(50, 50, end - long + wide / 2, i * 6)}"/>'
DIAL = ''.join(tick(i) for i in range(60)) + ''.join(letters(text, x, y, 9.35, '{ink}', tight=-20) for text, x, y in (('12', 50, 22.85), ('3', 78.1, 50), ('6', 50, 76.8), ('9', 21.5, 50)))
# A compass that's turned halfway to the east. The O is the west, like on the real one.
def rose(ink='#ffffff', dim='#6f6f70', cross='#7a7a7b'):
    return (''.join(f'<path stroke="{dim if i % 4 != 2 else ink}" stroke-width="{1.15 if i % 4 != 2 else 1.5}" stroke-linecap="round" d="M{spot(50, 50, 34.500, i * 7.5)}L{spot(50, 50, 30.300, i * 7.5)}"/>' for i in range(48)) +
            f'<path stroke="{cross}" stroke-width="1.300" stroke-linecap="round" d="M50 28.300V71.700M28.300 50H71.700"/><ellipse cx="37.550" cy="37.650" rx="4.100" ry="4.500" fill="none" stroke="{ink}" stroke-width="1.700"/>' + ''.join(letters(c, x, y, 10.3, ink) for c, x, y in (('N', 62.2, 37.65), ('S', 37.55, 62.35), ('E', 62.45, 62.35))))
ROSE = '<circle cx="50" cy="50" r="41.800" fill="url(#in)"/><circle cx="50" cy="50" r="41.700" fill="none" stroke="url(#out)" stroke-width=".55"/>' + f'<g filter="url(#red)" fill="none" stroke="#ff4044"><path stroke-width="1.800" stroke-opacity=".5" d="{arc(50, 50, 40.8, 24, 66)}"/></g>' + rose()
TIP = '<path fill="#ff4044" stroke="#ff4044" stroke-width="2" stroke-linejoin="round" d="M87.400 12.700L85.900 18.600L81.500 14.200z"/>'
def wave(start, end, color): return f'<g fill="{color}">' + ''.join(f'<rect x="{50 + (i - 10) * 3.99 - .78:.2f}" y="{50 - WAVE[i] / 2:.2f}" width="1.560" height="{WAVE[i]}" rx=".780"/>' for i in range(start, end)) + '</g>'
WAVE = (4.7, 14.8, 9.9, 34.3, 26.4, 76.4, 51.4, 57.7, 24.2, 34.3, 0, 7.4, 20.2, 26.4, 11.6, 16.4, 4.7, 9.8, 4.7, 2.3, 4)
# The colors Apple's logo catches from below: where, how wide and high, and which.
GLOSS = ((12.5, 56, 5, 8, '#9d82f7'), (20, 63, 6, 5, '#a08cef'), (29, 65.5, 8, 6.5, '#84c4f8'), (39.5, 60, 5, 6, '#6fccae'), (52.5, 61.5, 4, 5.5, '#b2dd72'), (60.5, 66.5, 3.6, 4, '#eba566'), (72, 61, 4.5, 6.5, '#f68f89'), (80, 58, 3, 5, '#fcbccf'))
def play(x, y, r):
    """The triangle of a play button. Its weight is in the middle, not its frame."""
    return f'<path fill="url(#t)" stroke="url(#t)" stroke-width="{r * .36:.2f}" stroke-linejoin="round" d="M{x - r * .46:.2f} {y - r * .82:.2f}L{x + r * .92:.2f} {y}L{x - r * .46:.2f} {y + r * .82:.2f}z"/>'
PLAY = fade('t', (0, '#ffffff'), (1, '#e8e9f2'))
CLAP = 'transform="rotate(-12 20 38)"'    # the arm of a clapperboard, open

# ---------------------------------------------------------------- icons that follow the real ones: measured, but drawn as own shapes

def clip(id, body): return f'<clipPath id="{id}">{body}</clipPath>'
def across(id, x1, x2, *stops, y1=0, y2=0): return f'<linearGradient id="{id}" gradientUnits="userSpaceOnUse" x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}">' + ''.join(f'<stop offset="{at}" stop-color="{color}"' + (f' stop-opacity="{much[0]}"' if much else '') + '/>' for at, color, *much in stops) + '</linearGradient>'
def down(id, y1, y2, *stops): return across(id, 0, 0, *stops, y1=y1, y2=y2)
def round_(id, x, y, r, *stops): return f'<radialGradient id="{id}" gradientUnits="userSpaceOnUse" cx="{x}" cy="{y}" r="{r}">' + ''.join(f'<stop offset="{at}" stop-color="{color}"' + (f' stop-opacity="{much[0]}"' if much else '') + '/>' for at, color, *much in stops) + '</radialGradient>'
def mist(id, much, more=''): return f'<filter id="{id}" filterUnits="userSpaceOnUse" x="-50" y="-50" width="200" height="200"{more}><feGaussianBlur stdDeviation="{much}"/></filter>'
SRGB = ' color-interpolation-filters="sRGB"'
ROSE_IN = round_('in', 50, 50, 41.8, (0, '#ffffff', 0), (.72, '#ffffff', 0), (1, '#ffffff', .1)) + down('out', 8, 92, (0, '#8a8a8b'), (.5, '#555556'), (1, '#4a4a4b')) + mist('red', 1.1)
# A ruler with two scales, and the dots that the app draws between them, by where they are in the real one of 1024.
def bars(all, wide, color): return f'<g transform="scale({100 / 1024})" fill="{color}">' + ''.join(f'<rect x="{x - wide / 2}" y="{y1}" width="{wide}" height="{y2 - y1}" rx="{wide / 2}"/>' for x, y1, y2 in all) + '</g>'
SCALE = [(x, 200, y) for x, y in ((128, 408), (256, 344), (384, 344), (512, 344), (640, 408), (768, 344), (896, 352))] + [(x, y, 824) for x, y in ((110, 680), (311, 616), (512, 680), (713, 616), (914, 680))]
FINE = [(x, 202, 278) for x in range(192, 833, 128)] + [(110 + 201 * i + 40.2 * k, 746, 822) for i in range(4) for k in range(1, 5)]
def beads(xs, parts): return ''.join(f'<g transform="translate({x / 10.24:.3f} 50)">' + ''.join(f'<circle r="{r / 10.24:.3f}" fill="{paint}"/>' for r, paint in parts) + '</g>' for x in xs)
BEADS = (across('a', -2, 2, (0, '#ffff74'), (.42, '#ffff44'), (.58, '#ffe028'), (1, '#ffd420'), y1=-2, y2=2) + across('b', 0, 0, (0, '#ffd009'), (.5, '#efc20b'), (1, '#bf9c10'), y1=-2.93, y2=2.93) +
         across('c', -.45, .45, (0, '#ffff5c'), (.5, '#ffff4c'), (.52, '#ffda22'), (1, '#ffd41e'), y1=-.45, y2=.45) + across('d', 0, 0, (0, '#eec00e'), (1, '#d8b00e'), y1=-1.17, y2=1.17) +
         round_('e', 0, 0, 1.4, (0, '#ffd006', 1), (.72, '#ffd006', 1), (1, '#ffd614', 0)))
def flip(d, x=50): return f'<path d="{d}"/><path transform="translate({2 * x} 0) scale(-1 1)" d="{d}"/>'

# A star with four round tips. Its colors flow into each other like light does.
QUARTER = 'A1.720 1.720 0 0 1 86.830 51.770C69.220 56.850 56.850 69.220 51.770 86.830'
STAR = '<path d="M86.830 48.230' + QUARTER + ''.join(f'A1.720 1.720 0 0 1 {a} {b}C{c}' for a, b, c in (('48.230', '86.830', '43.150 69.220 30.780 56.850 13.170 51.770'), ('13.170', '48.230', '30.780 43.150 43.150 30.780 48.230 13.170'), ('51.770', '13.170', '56.850 30.780 69.220 43.150 86.830 48.230'))) + 'z"/>'
GEMINI = Layer('<g clip-path="url(#star)"><g filter="url(#flow)"><path fill="url(#u)" d="M-20 -20H120V120H-20z"/><path fill="url(#t)" d="M-20 -20H120V33.600L10 46.800H-20z"/><path fill="#26c268" d="M35.200 44L29.100 54L35.300 64L37.200 82V150H130V44z"/>'
               '<path fill="#338aff" d="M63.500 20L49.300 34.500L39.900 43.500L42.600 50L47.300 57.500L54.100 65.500L61.400 82H130V20z"/></g></g>', defs=clip('star', STAR) + mist('flow', 5.6) + across('t', 50, 34, (0, '#ff4a4c'), (.5, '#ff5034'), (1, '#ff6418'), y1=16, y2=44) + across('u', 30, 34, (0, '#fcda04'), (1, '#d2e41c'), y1=46, y2=60), shadow=0, edge=0, light=.65)
MAIL_LEGS = Layer('<path fill="url(#l)" d="M12.200 28.200L28.700 40V76.800A2.700 2.700 0 0 1 26 79.500H17.600A5.400 5.400 0 0 1 12.200 74.100z"/><path fill="url(#r)" d="M87.600 28.200L71.100 40V76.800A2.700 2.700 0 0 0 73.800 79.500H82.200A5.400 5.400 0 0 0 87.600 74.100z"/>',
                  defs=down('l', 30, 80, (0, '#ff4743'), (.4, '#fe423e'), (1, '#fe423e')) + down('r', 30, 78, (0, '#5cd67e'), (.22, '#31c567'), (.38, '#13be61'), (.44, '#0dba6e'), (.53, '#07b296'), (.635, '#02aabd'), (.74, '#1e9fdd'), (.845, '#3993fc'), (1, '#3c90ff')), shadow=0, edge=0)
MAIL_V = Layer('<path fill="url(#t)" d="M25.630 21.890L49.900 42.100L74.170 21.890A8.150 8.150 0 0 1 84.630 34.510L52.450 61.280A4 4 0 0 1 47.350 61.280L15.170 34.510A8.150 8.150 0 0 1 25.630 21.890z"/>',
               defs=across('t', 12, 88, (0, '#ff6aa8'), (.09, '#ff659f'), (.18, '#ff5779'), (.27, '#fe4952'), (.32, '#fe423f'), (.645, '#fe423e'), (.68, '#fe493c'), (.71, '#fe5736'), (.74, '#fe6b2e'), (.795, '#fe8f1d'), (.855, '#ffb40d'), (.915, '#ffd10a'), (1, '#ffe316')), shadow=0, edge=0)

# A receiver, and a quarter of a circle for what comes out of it. The light runs along the inside of their edges.
RECEIVER = 'M186 306A194 194 0 0 0 186 582L441 839A194 194 0 0 0 715 839A94 94 0 0 0 717 704L660 647A75 75 0 0 0 554 647L536 665A58 58 0 0 1 454 665L351 561A58 58 0 0 1 351 479L371 459A72 72 0 0 0 371 359L316 303A94 94 0 0 0 186 306z'
SPEAKER = 'M449 177A52 52 0 0 1 501 125A397 397 0 0 1 898 522A52 52 0 0 1 846 575H501A52 52 0 0 1 449 523z'
def edged(id, d): return big(f'<clipPath id="c{id}"><path d="{d}"/></clipPath><g clip-path="url(#c{id})" style="isolation:isolate"><path fill="url(#{id})" d="{d}"/><path fill="none" stroke="url(#li)" stroke-width="30" filter="url(#so)" style="mix-blend-mode:plus-lighter" d="{d}"/><path fill="none" stroke="url(#{id})" stroke-width="12" d="{d}"/></g>')
VOICE_IN = ('<filter id="so" filterUnits="userSpaceOnUse" x="0" y="0" width="1024" height="1024" color-interpolation-filters="sRGB"><feGaussianBlur stdDeviation="2"/></filter>' + across('li', 150, 850, (0, '#343434'), (.45, '#1a1a1a'), (1, '#080808'), y1=150, y2=850))
RECEIVER_ = Layer(edged('t', RECEIVER), flat=True, defs=VOICE_IN + across('t', 322, 510, (0, '#0dbd65'), (.08, '#06b55d'), (.17, '#04b35b'), (.3, '#0eb36a'), (.45, '#21b985'), (.64, '#3ec0ad'), (.82, '#55c5cd'), (.95, '#6eccef'), (1, '#74cefc'), y1=702, y2=514))
SPEAKER_ = Layer(edged('t', SPEAKER), flat=True, defs=VOICE_IN + round_('t', 500, 523, 400, (0, '#7cceff'), (.125, '#77cdec'), (.25, '#72ced4'), (.5, '#6ad2a5'), (.75, '#62d77a'), (.82, '#62d875'), (1, '#69de7c')))

SMILE = ('M82.240 44.050C83.950 43.910 87.970 44.270 89.040 45.830C89.530 46.550 89.510 47.510 89.490 48.340C89.390 52.240 87.400 55.730 84.570 58.300C84.050 58.770 83.270 59.540 82.520 59.560C81.810 59.570 81.430 59.010 81.520 58.350C81.680 57.160 85.900 51.310 84.930 48.960C84.120 46.990 76.590 48.720 75.250 48.730C74.510 48.740 73.960 48.350 73.970 47.750C74.010 46.150 78.510 44.650 79.790 44.370C80.610 44.180 81.420 44.110 82.240 44.050z'
         'M11.290 45.390C11.670 45.280 12.010 45.400 12.360 45.550C13.690 46.160 15.080 47.580 16.330 48.430C18.420 49.850 20.600 51.120 22.880 52.220C32.130 56.670 42.830 58.270 53.030 57.790C59.390 57.480 65.700 56.440 71.760 54.460C73.320 53.940 74.880 53.340 76.370 52.640C77.290 52.210 78.180 51.650 79.130 51.290C80.150 50.900 81.110 51.350 81.080 52.250C81.030 53.740 78.120 55.760 76.990 56.570C62.120 67.130 38.610 67.430 22.980 58.370C19.210 56.190 15.870 53.460 12.990 50.190C12.170 49.260 10.670 47.700 10.690 46.390C10.700 45.960 10.830 45.530 11.290 45.390z')
def parcel(ink, shade):
    """The tape on top of a parcel, with a corner that comes off, and a smile below."""
    return Layer(f'<path fill="{shade}" opacity=".16" filter="url(#s)" transform="translate(0 .500)" d="{SMILE}"/><path fill="{shade}" opacity=".3" filter="url(#s)" d="M34 -9H66V14L52 28.500H34z"/><path fill="{shade}" opacity=".6" filter="url(#f)" d="M52 29L67.300 14.300L64 13L51 26z"/>'
                 '<path fill="url(#t)" d="M33.300 -1H66.700V12.900L50 29.500H35.200A1.900 1.900 0 0 1 33.300 27.600z"/><path fill="url(#u)" d="M50 29.500V14.800A1.900 1.900 0 0 1 51.900 12.900H66.700z"/>' f'<path fill="{ink}" d="{SMILE}"/>', flat=True,
                 defs=mist('s', 2.2) + mist('f', 1.3) + down('t', 0, 30, (0, '#2bb2d4'), (1, '#1b9fc2')) + across('u', 50, 60, (0, '#6fd0e8'), (.45, '#a5e6f5'), (1, '#5cc3de'), y1=13, y2=23))

def person(circle, rim, inside, body, gleam=1):
    """Contacts: a card in front of three colored tabs, which show through its frosted edge."""
    return [Layer('<g mask="url(#m)"><g filter="url(#s)"><rect x="50" y="-60" width="90" height="93.300" fill="#4ebff6"/><rect x="50" y="33.300" width="90" height="33.300" fill="#ff8e00"/><rect x="50" y="66.600" width="90" height="93.300" fill="#30d951"/></g></g><g opacity="GLEAM"><rect x="66" width="21.500" height="100" fill="url(#w)"/><rect x="85.600" width="1.300" height="100" fill="#fff" fill-opacity=".17"/></g>'.replace('GLEAM', str(gleam)) +
                  '<rect x="87.500" width="12.500" height="33.350" fill="#4ebff6"/><rect x="87.500" y="33.350" width="12.500" height="33.250" fill="#ff8e00"/><rect x="87.500" y="66.600" width="12.500" height="33.400" fill="#30d951"/><rect x="87.500" width="5.500" height="100" fill="url(#d)"/>', flat=True,
                  defs=mist('s', 4, SRGB) + '<mask id="m" maskUnits="userSpaceOnUse" x="0" y="0" width="100" height="100"><rect x="66" width="21.500" height="100" fill="url(#k)"/></mask>' + across('k', 66, 87.5, (0, '#fff', 0), (.3, '#fff', .03), (.47, '#fff', .064), (.65, '#fff', .09), (1, '#fff', .115)) +
                  across('w', 66, 87.5, (0, '#fff', 0), (.5, '#fff', .02), (.7, '#fff', .06), (.93, '#fff', .15), (1, '#fff', .11)) + across('d', 87.5, 93, (0, '#000', .085), (.5, '#000', .035), (1, '#000', 0))),
            Layer(f'<circle cx="43.750" cy="50" r="31.600" fill="url(#c)"/><circle cx="43.750" cy="50" r="30.650" fill="none" stroke="url(#r)" stroke-width=".950" opacity="{gleam}"/>'
                  f'<path fill="{body}" d="M19.900 70.800A35.500 35.500 0 0 1 67.600 70.800A31.650 31.650 0 0 1 19.900 70.800z"/><ellipse cx="43.850" cy="42.500" rx="12.850" ry="13.400" fill="{body}"/>', flat=True,
                  defs=round_('c', 43.75, 50, 31.6, (.6, inside), (.8, circle), (1, rim)) + across('r', 22, 66, (0, '#fffef2', .9), (.3, '#fffef2', .75), (.6, '#fffef2', .28), (1, '#fffef2', .18), y1=28, y2=72))]

# Three closed rings, each as (radius, the color of its end, its colors around, and what it leaves on the ground).
RING, RINGS = 8.7, ((35.65, '#ff009c', ((0, '#ff2716'), (18, '#ff1f1c'), (30, '#ff1028'), (45, '#ff0033'), (90, '#ff0031'), (105, '#ff0038'), (120, '#ff0043'), (135, '#ff0052'), (150, '#ff005f'), (180, '#ff006e'), (195, '#ff0073'), (210, '#ff007f'), (225, '#ff008d'), (240, '#ff0097'), (255, '#ff009b'), (360, '#ff009b')), '#170004'),
                    (24.35, '#dcff00', ((0, '#97ff00'), (45, '#97ff00'), (80, '#92ff00'), (105, '#93ff00'), (120, '#97ff00'), (150, '#a4ff00'), (195, '#abff00'), (225, '#b5ff00'), (270, '#c2ff00'), (315, '#cdff00'), (360, '#daff00')), '#0c1200'),
                    (13.03, '#00ffab', ((0, '#00eaff'), (45, '#00f2ff'), (90, '#00faff'), (120, '#00fffa'), (165, '#00ffef'), (195, '#00ffe3'), (225, '#00ffd0'), (255, '#00ffbc'), (285, '#00ffae'), (315, '#00ffaa'), (360, '#00ffaa')), '#00140f'))
def ring(r, tip, colors, ground):
    """A ring and its end, which lies on its start and leaves a shadow there."""
    a, b, up = r + RING / 2, r - RING / 2, 50 - r; band = clip('b', f'<path clip-rule="evenodd" d="M{50 - a} 50a{a} {a} 0 1 0 {2 * a} 0a{a} {a} 0 1 0 {-2 * a} 0zM{50 - b} 50a{b} {b} 0 1 0 {2 * b} 0a{b} {b} 0 1 0 {-2 * b} 0z"/>')
    return [Layer(f'<g clip-path="url(#b)"><foreignObject width="100" height="100"><div style="width:100px;height:100px;background:conic-gradient({",".join(f"{c} {at}deg" for at, c in colors)})"></div></foreignObject></g>', defs=band, shadow=0, edge=0, light=.95),
            Layer(f'<g clip-path="url(#b)"><rect x="50" y="0" width="14" height="50" fill="url(#s)"/></g><path fill="{tip}" d="M49.900 {up - RING / 2}H50A{RING / 2} {RING / 2} 0 0 1 50 {up + RING / 2}H49.900z"/>'
                  f'<path fill="none" stroke="url(#e)" stroke-width=".8" d="M50 {up - 3.3}A3.300 3.300 0 0 1 50 {up + 3.3}"/>', flat=True, defs=band + across('s', 50, 62.5, (0, '#000', .42), (.34, '#000', .4), (.5, '#000', .24), (.75, '#000', .07), (1, '#000', 0)) + down('e', up - 3.6, up + 3.6, (0, '#fff', .3), (.35, '#fff', .12), (1, '#fff', .07)))]
def ground(much=1): return Layer(f'<g opacity="{much}" transform="translate(.700 1.400)">' + ''.join(f'<circle cx="50" cy="50" r="{r}" fill="none" stroke="{c}" stroke-width="{RING + 3}" filter="url(#s{i})"/>' for i, (r, _, _, c) in enumerate(RINGS)) + '</g>', flat=True, defs=''.join(mist(f's{i}', 1.8, SRGB) for i in range(3)))
FITNESS = [ground()] + [layer for r in RINGS for layer in ring(*r)]

# A corner of a crossword, and the white T.
def crossword(paper, line, ends):
    return Layer(f'<rect width="100" height="100" fill="{paper}"/><rect x="46" y="-1" width="35" height="31.500" fill="url(#a)"/><rect x="81" y="-1" width="20" height="31.500" fill="#4b87e1"/><rect x="-1" y="30.500" width="12" height="35" fill="url(#b)"/><rect x="11" y="30.500" width="35" height="35" fill="url(#c)"/><rect x="11" y="65.500" width="35" height="36" fill="url(#d)"/>'
                 f'<rect y="29.700" width="100" height="1.600" fill="{line}"/><rect x="80.450" width="1.500" height="30" fill="{line}"/><rect x="10.200" y="31" width="1.550" height="69" fill="{line}"/><rect y="64.850" width="46" height="1.550" fill="url(#h)"/><rect x="45.300" width="1.600" height="100" fill="url(#v)"/>', flat=True,
                 defs=across('a', 46.9, 80, (0, '#f5bd07'), (.22, '#eeb600'), (1, '#edb500')) + down('b', 31, 65, (0, '#4e8ae3'), (.35, '#4783db'), (1, '#4580d6')) + down('c', 31, 65, (0, '#40a140'), (.25, '#389938'), (1, '#349234')) + down('d', 66, 100, (0, '#dca700'), (.35, '#d8a300'), (1, '#ca9700')) +
                      down('v', 30, 100, (0, line), (1, ends)) + across('h', 0, 46, (0, line), (1, ends)))
TIMES = Layer('<g stroke="url(#t)" stroke-width=".100">' + glyph('brands', 'newyorktimes', 31.450, 'url(#t)', 25.300, 21.800) + '</g>', '#9a9a9a', fade('t', (0, '#ffffff'), (.45, '#fbfbfb'), (1, '#dcdcdc')), shadow=0, edge=.35)

# Somebody behind a book, of whom only the hair shows, with a ribbon in it.
HAIR = '<path d="M23.900 64.900A32.900 32.900 0 0 1 76.100 64.900C68 66.200 58 68.600 52.100 71.150H47.900C42 68.600 32 66.200 23.900 64.900z"/>'
RIBBON = '<path d="M60.150 45L65.300 47.250Q66.800 47.850 68.300 47.250L73.450 45V57.900C69.500 54.600 65.100 52.300 60.150 50.800z"/>'
PAGES = '<path d="M13.800 70.300C15.300 68.500 17 67.550 19.250 67.550C22 67.600 37.500 70.700 43 72.500C44.700 73.100 46.300 73.700 47.900 74.500H52.100C53.700 73.700 55.300 73.100 57 72.500C62.500 70.700 78 67.600 80.750 67.550C83 67.550 84.700 68.500 86.200 70.300L55.300 77H44.700z"/>'
def reader(hair, shade, much=.5):
    return [Layer(f'<g fill="{shade}" opacity="{much}" filter="url(#s)" transform="translate(0 1)">{HAIR}{RIBBON}{PAGES}<rect x="9.200" y="70.200" width="81.750" height="40" rx="4.500"/></g><g fill="{hair}">{HAIR}</g><g fill="#29cfc3">{RIBBON}</g><g fill="#fff">{PAGES}</g>'
                  '<path fill="#29cfc3" d="M13.700 70.200C14.400 70.200 15 70.300 15.700 70.450L44.700 75.850V101H9.200V74.700A4.500 4.500 0 0 1 13.700 70.200z"/><path fill="#23b0a7" d="M86.450 70.200C85.750 70.200 85.150 70.300 84.450 70.450L55.200 75.850V101H90.950V74.700A4.500 4.500 0 0 0 86.450 70.200z"/><path fill="#26bfb5" d="M44.650 75.850H55.300V101H44.650z"/>', flat=True, defs=mist('s', 2.4))]

# An owl from so near that only its eyes and beak fit.
OWL = 'M50 33.030C53.550 33 56.950 31.930 59.850 30.080C62.800 28.200 65.500 25 68 22.400C70.240 20.020 72.630 17.770 74.910 15.440C75.900 14.450 78.370 11.560 79.600 11.170C83.230 10.260 84.460 16.110 84.720 18.650C84.840 19.820 84.800 21.100 84.700 22.300C85.560 21.420 87.840 18.580 88.870 18.080C92.670 16.240 94.420 21.850 94.900 24.710C95.100 25.930 95.110 27.130 95.100 28.360C97.500 31 99.400 33.900 101 37V63C96 73.500 87 78.600 77.900 78.640C70.500 78.700 63 75 58.620 67.250H50z'
def eye(x, look, light, r): return f'<rect x="{x}" y="29.700" width="31.550" height="40.860" rx="15.770" fill="#fff"/><path fill="#4b4b4b" d="M{look + 14.960} 46.250V54.240A7.480 7.480 0 0 1 {look} 54.240V46.250A7.480 7.480 0 0 1 {look + 14.960} 46.250z"/><circle cx="{light}" cy="43.050" r="{r}" fill="#fff"/>'
def owl(face): return [Layer(f'<g fill="{face}">{flip(OWL)}</g>{eye(6.44, 17.170, 18.350, 4.800)}{eye(61.830, 67.680, 67.900, 5)}<path fill="#f48000" d="M41.450 66V68.450A8.550 8.550 0 0 0 58.550 68.450V66z"/>'
                             '<path fill="#ffc200" d="M50 69.150C48.700 69.150 40 67.400 38.180 67.070C38.500 61.300 43.500 56.880 50 56.880S61.500 61.300 61.820 67.070C60 67.400 51.300 69.150 50 69.150z"/><rect x="46" y="58.600" width="8.050" height="5" rx="2.500" fill="#ffde00"/>', flat=True)]

# A block with a face, jumping over a spike. Above a wide curve everything shines more, so what is behind it is drawn twice.
def hole(out, r):
    """The inside of the frame, or a bit more of it, with a badge in its corner."""
    a, b, c, d = 4.85 - out, 95.15 + out, 23.3 - out, 16.56 - out
    return f'M{c:.2f} {a:.2f}H{b - r:.2f}A{r} {r} 0 0 1 {b:.2f} {a + r:.2f}V{b - r:.2f}A{r} {r} 0 0 1 {b - r:.2f} {b:.2f}H{a + r:.2f}A{r} {r} 0 0 1 {a:.2f} {b - r:.2f}V{c:.2f}H6.74A{d:.2f} {d:.2f} 0 0 0 {c:.2f} 6.74z'
STAGE, BAND, EDGE = hole(0, 15.1), hole(1.85, 16.3), hole(2.7, 16.4)
SHINE = clip('high', '<circle cx="50" cy="-89" r="139"/>')
PANELS = ((-9, -9, 26.8, 67), (22, -9, 59.9, 31), (87.1, -9, 20, 42.6), (-9, 62.3, 27, 50), (22, 25.5, 59.9, 59.9), (86.1, 37, 20, 28.8), (85.4, 68.5, 20, 40), (22, 88.3, 44.1, 20), (69.7, 88.7, 12.5, 20))
def rhomb(x, y, r): return f'M{x} {y - r:.2f}L{x + r:.2f} {y}L{x} {y + r:.2f}L{x - r:.2f} {y}z'
EYES_, MOUTH = [rhomb(x, y, 8.25) for x, y in ((42.08, 40.92), (56.13, 26.84))], 'M71.290 28.740L79.010 36.460L51.710 63.760L43.990 56.040z'
LOOKS = [rhomb(x, y, 5.55) for x, y in ((42.04, 40.92), (56.13, 26.84))] + ['M71.300 32.050L75.750 36.500L51.700 60.500L47.250 56.050z']
CUBE = rhomb(57.75, 42.53, 39.33)
INITIAL = 'M128 95C160 89 200 90 224 95C256 101 272 122 271 147C270 167 261 181 247 188C264 204 273 228 275 246C274 257 258 261 236 260C217 260 209 252 204 236L193 209L190 238C188 255 172 262 150 261C122 262 106 256 104 236C102 200 101 150 104 116C106 101 112 97 128 95zM195 130C186 130 179 137 179 147S186 164 195 164H210C220 164 227 157 227 147S220 130 210 130z'
def both(shape): return shape.replace('(#', '(#low') + '<g clip-path="url(#high)">' + shape.replace('(#', '(#top') + '</g>'
def dash(frame, band, line, bars, wall, ink='#000', lamp=True):
    """The frame, its dark inside, the thin line between them, and the wall behind, each as the colors above the curve and the ones below."""
    tones = ''.join(down(f'{at}{id}', a, b, *stops) for id, pair in (('frame', frame), ('band', band), ('line', line), ('bars', bars), ('wall', wall)) for at, (a, b, stops) in zip(('top', 'low'), ((0, 46, pair[0]), (44, 100, pair[1]))))
    face = ''.join(f'<path fill="#ffee14" transform="translate(.350 1.350)" d="{d}"/><path fill="#000" d="{d}"/>' for d in (EYES_[0], EYES_[1], MOUTH))
    return Layer('<rect width="100" height="100" fill="url(#lowframe)"/><g clip-path="url(#high)"><rect width="100" height="100" fill="url(#topframe)"/></g>' + f'<circle cx="13" cy="12" r="16" fill="url(#lamp)"/>' * bool(lamp) +
                 both(f'<path fill="url(#line)" d="{EDGE}"/>') + both(f'<path fill="url(#band)" d="{BAND}"/>') + f'<path fill="url(#glint)" d="{BAND}"/><path fill="url(#spark)" d="{BAND}"/>'
                 '<g clip-path="url(#stage)">' + both('<rect width="100" height="100" fill="url(#bars)"/>' + ''.join(f'<path fill="#000" fill-opacity=".34" d="M{x} {y}h{w}v{h}h{-w}z"/><path fill="url(#wall)" d="M{x} {y}h{w - .4:.2f}v{h - .4:.2f}h{.4 - w:.2f}z"/>' for x, y, w, h in PANELS)) +
                 '<path fill="none" stroke="#10c8ff" stroke-width="3" filter="url(#s1)" d="M15.450 57.300L29.900 85.900H1z"/><rect x="29" y="86" width="63" height="1.200" fill="url(#ray)" opacity=".4" filter="url(#s1)"/><rect x="29" y="86.200" width="64" height=".800" fill="url(#ray)"/>'
                 '<path fill="url(#dusk)" d="M15.450 57.300L29.900 86H1z"/><path fill="#fff" fill-rule="evenodd" d="M15.450 55.200L31.200 86.900H-.300zM15.500 58.750L2.290 85.250H28.700z"/></g>'
                 f'<path fill="#000" stroke="#000" stroke-width="6.200" stroke-linejoin="round" opacity=".4" filter="url(#s2)" transform="translate(.700 1)" d="{rhomb(57.75, 42.53, 38.3)}"/><path fill="#000" stroke="#000" stroke-width="6.240" stroke-linejoin="round" d="{rhomb(57.75, 42.53, 38.3)}"/>'
                 f'<g clip-path="url(#cube)"><rect x="18" y="2" width="80" height="80" fill="url(#lowgold)"/><g clip-path="url(#high)"><rect x="18" y="2" width="80" height="80" fill="url(#topgold)"/><path fill="none" stroke="#feea06" stroke-width="1.900" d="{CUBE}"/></g></g>'
                 f'<g fill="#fff21e" opacity=".55" filter="url(#s3)"><path d="{rhomb(41.95, 41.2, 9)}"/><path d="{rhomb(56.1, 27.2, 9)}"/></g>{face}<path fill="url(#ice1)" d="{LOOKS[0]}"/><path fill="url(#ice2)" d="{LOOKS[1]}"/><path fill="url(#ice3)" d="{LOOKS[2]}"/>'
                 '<g transform="scale(.0614)">' + '<path fill="#ffff7a" stroke="#ffff7a" stroke-width="14" stroke-linejoin="round" filter="url(#s4)" d="LETTER"/>'.replace('LETTER', INITIAL) * bool(lamp) + f'<path fill="{ink}" fill-rule="evenodd" d="{INITIAL}"/></g>', flat=True,
                 defs=SHINE + clip('stage', f'<path d="{STAGE}"/>') + clip('cube', f'<path d="{CUBE}"/>') + tones + mist('s1', .55) + mist('s2', .8) + mist('s3', 1.6) + '<filter id="s4" filterUnits="userSpaceOnUse" x="0" y="0" width="400" height="400"><feGaussianBlur stdDeviation="6"/></filter>' +
                      round_('lamp', 13, 12, 16, (0, '#fff200'), (.5, '#ffee00', .7), (1, '#ffe000', 0)) + round_('glint', 92.3, 7.7, 9, (0, '#ffb04a'), (1, '#ff8a20', 0)) + round_('spark', 92.6, 91.8, 9, (0, '#ff8a38'), (1, '#ff6a10', 0)) +
                      across('ray', 29, 92, (0, '#fff'), (.6, '#eafcff'), (.8, '#5ff0ff', .85), (1, '#30d8ff', 0)) + down('dusk', 66, 85, (0, '#000'), (.25, '#000', .97), (.7, '#000', .55), (1, '#000', .1)) +
                      round_('topgold', 45, 30, 50, (0, '#ffec00'), (.2, '#ffe000'), (.4, '#fed300'), (.6, '#fec700'), (.8, '#feb900'), (1, '#fea900')) + round_('lowgold', 45, 30, 54, (.38, '#ffbc00'), (.56, '#ffb000'), (.75, '#ff9900'), (.94, '#ff8400'), (1, '#ff7f00')) +
                      round_('ice1', 41.95, 41.4, 5.6, (0, '#5effff'), (1, '#38fbfe')) + round_('ice2', 56.1, 27.4, 5.6, (0, '#5effff'), (1, '#38fbfe')) + round_('ice3', 62, 46, 20, (0, '#5effff'), (.35, '#42ffff'), (.6, '#26f6ff'), (1, '#0ca8ff')))
GEOMETRY = dash((((0, '#ffd000'), (.45, '#fec700'), (1, '#febd00')), ((0, '#ff9f00'), (.5, '#ff8c00'), (.85, '#ff7f00'), (1, '#ff7f00'))), (((0, '#e25700'), (1, '#e05500')), ((0, '#d34100'), (1, '#d54100'))), (((0, '#fefb89'), (.08, '#fef680'), (.5, '#fedf40'), (1, '#fecd18')), ((0, '#ffb000'), (.5, '#ffbf18'), (.85, '#ffe04a'), (1, '#fff161'))),
                (((.1, '#023140'), (.5, '#034a5f'), (1, '#076d8a')), ((0, '#065a73'), (.55, '#087fa3'), (.8, '#0a91ba'), (1, '#0a9ac6'))), (((.1, '#01222c'), (.35, '#023342'), (.63, '#03455a'), (1, '#065f7a')), ((0, '#05495e'), (.4, '#06627e'), (.75, '#077798'), (1, '#0884a9'))))

# An eye, from one corner to the other, and what it sees with.
# A cube, seen from above one of its corners. Each side is a pane with round corners and a little room around it.
def pane(side, top, bottom, r=37.5, gap=1.7, round_=3.6):
    turn = {'top': 0, 'right': 120, 'left': 240}[side]; w = r * 3 ** .5 / 2; inset = gap + round_
    middle = (0, -r / 2); points = [(0, 0), (-w, -r / 2), (0, -r), (w, -r / 2)]
    # Every edge moves in by the same, which for a rhombus is getting smaller around its middle.
    much = 1 - inset / (r * 3 ** .5 / 4); points = [(x * much, middle[1] + (y - middle[1]) * much) for x, y in points]
    a = math.radians(turn); points = [(50 + x * math.cos(a) - y * math.sin(a), 50 + x * math.sin(a) + y * math.cos(a)) for x, y in points]
    d = 'M' + 'L'.join(f'{x:.3f} {y:.3f}' for x, y in points) + 'z'; ys = [y for _, y in points]
    return Layer(f'<path fill="url(#t)" stroke="url(#t)" stroke-width="{2 * round_}" stroke-linejoin="round" d="{d}"/>', '#1c2f8f', down('t', min(ys) - round_, max(ys) + round_, (0, top), (1, bottom)), shadow=.9, edge=.5)

# A few words in handwriting below a bow of light, over water that gets brighter to the bottom.
WORDMARK = 'M22.26 65.54C22.18 65.85 22.15 66.31 21.96 66.59C21.4 67.37 20.17 66.91 19.86 66.16C19.66 65.66 19.66 65.05 19.59 64.52C17.85 63.67 12.2 60.43 13.35 57.97C14.15 56.27 18 55.45 19.67 55.16C19.7 54.41 19.81 50.41 20.52 50.12C20.67 50.06 20.82 50.17 20.94 50.26C22.03 51.05 22.02 53.7 22.07 54.9C24.37 54.91 27 55 29.04 56.21C29.67 56.59 30.3 57.18 30.4 57.94C30.73 60.41 27.04 60.85 27.38 59.73C27.42 59.61 27.66 59.54 27.75 59.48C28.11 59.25 28.31 59 28.6 58.68L27.98 58.25C26.72 57.59 23.54 57.29 22.09 57.21L22.23 63.61C25.46 64.09 29.25 64.19 32.06 62.23C33.02 61.56 33.73 60.63 34.03 59.49C34.42 57.96 33.82 56.45 33.03 55.15C29.26 48.92 18.16 45.02 11.23 46.12C10.87 46.18 10.55 46.35 10.21 46.44C10.27 46.45 10.24 46.57 10.29 46.61L10.45 46.65C10.66 46.74 10.91 46.66 11.1 46.81C12.03 47.56 9.29 47.85 9.02 46.95C8.91 46.55 9.15 46.11 9.36 45.78C10.55 43.97 15.17 44.01 17.09 44.17C18.26 44.28 19.43 44.51 20.58 44.78C26.06 46.1 31.62 48.9 34.98 53.59C36 55.02 36.84 56.7 36.85 58.5C36.85 59.66 36.47 60.76 35.86 61.74C33.61 65.35 28.68 66.38 24.71 65.98C23.88 65.9 23.07 65.72 22.26 65.54zM37.74 53C37.33 53.46 36.98 54.13 36.42 53.33C36.12 52.9 36.24 52.38 36.08 51.91C35.89 51.34 35.55 51.21 35.5 50.49C35.31 47.74 39.27 45.48 41.69 45.94C42.32 46.07 42.61 46.52 43.12 46.8C43.62 47.08 44.12 47.11 44.51 47.59C46.32 49.87 41.8 52.79 39.94 53.11C39.17 53.24 38.49 53.15 37.74 53zM36.88 50.49C36.92 50.44 37.01 50.47 37.06 50.44C37.24 50.33 37.82 49.47 38.01 49.25C38.33 48.89 38.83 48.57 39.1 48.18L39.19 47.99L38.61 48.09C38.02 48.27 36.82 49.28 36.78 49.94L36.77 50.28C36.79 50.35 36.89 50.41 36.88 50.49zM38.51 51.43C40.07 51.42 41.48 51.29 42.74 50.26C43.04 50.02 43.42 49.68 43.51 49.28C43.6 48.92 43.52 48.58 43.53 48.21C43.16 48.17 42.86 48.06 42.49 48.09C41.13 48.21 39.28 50.41 38.51 51.43zM53.34 58.44C53.19 59.38 53.14 60.28 53.11 61.23C53.1 61.9 53.14 63.07 52.83 63.67C52.3 64.67 51.24 63.98 51.05 63.14C50.78 61.95 51.07 54.96 53.01 55.3C54.09 55.49 55.94 59.54 56.65 60.23L56.84 60.45C56.91 60.49 57.04 60.45 57.09 60.52C57.07 60.36 57.2 60.22 57.22 60.06C57.27 59.53 56.89 58.14 56.77 57.56C56.61 56.81 55.81 54.35 55.85 53.81C56 51.82 58.78 55.07 59.15 58.3C59.31 59.68 59.37 62.91 57.74 63.51C57.3 63.68 56.86 63.61 56.47 63.36C55.73 62.88 55.23 61.85 54.8 61.11L53.34 58.44zM69.46 60.31L69.73 60.07C70.04 59.74 70.27 59.29 70.54 58.92C71.34 57.87 72.21 56.78 73.27 55.98C77.1 53.09 78.44 59.34 74.68 62.86C74.07 63.43 73.32 63.97 72.5 64.18C71.86 64.35 71.25 64.3 70.6 64.29C70.05 65.66 69.55 67.04 69.18 68.47C69.02 69.07 68.54 72.04 68.44 72.24C67.84 73.42 66.33 71.13 66.23 70.02C66.02 67.71 67.29 64.78 68.23 62.7C68.09 62.34 67.9 61.98 67.82 61.6C67.41 59.75 68.12 57.88 69.15 56.36C69.39 56 70.97 53.82 71.41 54.45C71.86 55.09 69.85 58.11 69.58 58.92C69.48 59.23 69.29 59.73 69.36 60.06C69.37 60.15 69.47 60.22 69.46 60.31zM42.61 57.31C42.7 57.33 42.71 57.46 42.78 57.51L43.07 57.58C43.6 57.75 45.85 57.91 46.58 58.01C47.45 58.11 48.45 58.22 49.19 58.72C49.76 59.1 50.11 59.77 50.21 60.45C50.77 64.43 45.62 64.85 43.03 63.52C42.3 63.14 41.34 62.51 41.21 61.62C40.74 58.29 47.5 59.83 47.6 60.66C47.63 60.93 47.38 61.05 47.19 61.16C45.34 62.27 44.4 60.65 42.87 60.73C42.39 60.75 42.09 61.01 41.66 61.22C41.95 61.43 42.2 61.7 42.52 61.87C43.82 62.54 46.83 62.02 48.05 61.23C48.36 61.02 48.57 60.75 48.84 60.49C48.57 60.29 48.31 60.05 48.01 59.89C46.35 59.02 42.13 59.49 41.1 58.61C40.67 58.24 40.62 57.74 40.72 57.21C41.26 54.34 46.99 54.19 49.11 54.71C49.42 54.79 50.19 54.93 50.34 55.24C50.62 55.78 50.16 56.23 49.66 56.38C48.27 56.82 45.52 56.58 43.85 56.85C43.64 56.88 42.87 56.99 42.73 57.11C42.68 57.16 42.69 57.29 42.61 57.31zM63.28 58.22C63.75 58.21 65.87 58.07 66.13 58.38C66.25 58.53 66.24 58.71 66.26 58.89C66.29 59.18 66.27 59.51 66.07 59.73C65.82 60 63.11 60.01 62.59 60.04L62.03 61.91C62.94 61.73 65.47 61.07 66.26 61.38C66.45 61.45 66.66 61.69 66.72 61.88C66.8 62.11 66.81 62.31 66.74 62.55C66.43 63.53 62.87 65.02 61.63 64.81C61.16 64.73 60.75 64.42 60.44 64.07C60.11 63.7 59.89 63.27 59.83 62.77C59.73 61.79 60.12 61.22 60.26 60.36C60.35 59.84 59.99 59.2 60.21 58.74C60.37 58.4 60.84 58.48 61.09 58.26C61.32 58.05 61.6 57.25 61.74 56.96C61.24 56.78 60.33 56.58 60.19 55.92C60.13 55.65 60.12 55.54 60.31 55.34C60.68 54.92 65.95 54.45 66.64 54.58C67.17 54.69 68.33 55.72 68.13 56.33C67.86 57.15 64.25 56.74 63.68 57.16C63.45 57.33 63.36 57.98 63.28 58.22zM38.49 55.01C38.97 54.67 39.41 55.21 39.57 55.63C39.92 56.55 40.35 63.16 40.01 63.94C39.88 64.24 39.67 64.39 39.35 64.44C38.87 64.52 38.36 64.37 38.09 63.95C37.51 63.06 37.68 55.59 38.49 55.01zM71.62 61.9C72.26 61.73 72.89 61.59 73.48 61.27C74.63 60.64 75.68 59.27 75.66 57.91C75.66 57.54 75.56 57.2 75.53 56.84C73.9 58.29 72.7 60 71.62 61.9zM13.7 58.72C15.13 60.78 17.24 61.94 19.54 62.86L19.56 57.34C18.12 57.44 15.71 57.63 14.42 58.28L13.7 58.72z'
BOW = 'M85.100 49.810H83.050C81.830 46.680 80.380 43.770 78.300 41.140C69.160 29.560 52.270 26.110 38.820 31.500C35.110 32.990 31.690 35.120 28.740 37.820L27.080 39.480A.450 .450 0 0 1 26.440 38.850C27.600 37.700 28.900 36.550 30.140 35.520C47.930 20.860 77.790 27.040 85.100 49.810z'
PLUS = 'M83.700 51.800H85.300Q85.600 51.800 85.650 52.100L86.150 57.050H90.900Q91.200 57.050 91.200 57.350V58.950Q91.200 59.250 90.900 59.250H86.150L85.650 64.200Q85.600 64.500 85.300 64.500H83.700Q83.350 64.500 83.400 64.200L84 59.250H79.150Q78.850 59.250 78.850 58.950V57.350Q78.850 57.050 79.150 57.050H84L83.400 52.100Q83.350 51.800 83.700 51.800z'
def chat(ink):
    """Twitch's own: a thick dark bubble with a white one on it, whose eyes are holes."""
    return [Layer(f'<path fill="{ink}" d="M32.400 17.600H80V52.600L58.400 74.300H48.300L35 87.500V74.300H20V30.200z"/>', flat=True),
            Layer('<path fill="#fff" fill-rule="evenodd" d="M35 22.600H75V50L66 59.200H55.900L45 70.200V59.200H35zM50 32.600V47.600H55V32.600zM62.500 32.600V47.600H67.500V32.600z"/>', flat=True)]


def signed(color): return Layer(f'<path fill="{color}" fill-rule="evenodd" d="{WORDMARK}{BOW}{PLUS}"/>', flat=True, defs=down('t', 27, 73, (0, '#e8feff'), (.5, '#7be6f0'), (1, '#1fb9cc')))
WATER = ('#053043 #052538 #032235 #03293b', '#094456 #073244 #06283b #052336', '#0b6374 #084658 #07384a #083648', '#0a8091 #0a5f70 #094759 #0a4355', '#05a2b3 #098293 #0e5d6e #0e5164', '#19c2d3 #06a8ba #039cad #09b6c0')
SEA = mist('s', 11, SRGB) + mist('l', 5.5, SRGB), '<g filter="url(#s)">' + ''.join(f'<path fill="{color}" d="M{x} {y}H{[25, 50, 75, 150][i]}V{[16.67, 33.33, 50, 66.67, 83.33, 150][j]}H{x}z"/>' for j, row in enumerate(WATER) for i, color in enumerate(row.split()) for x, y in ((i * 25 or -50, round(j * 16.667, 2) or -50),)) + '</g><path fill="#7ae8f0" filter="url(#l)" d="M-50 81L150 125V150H-50z"/>'

FEATHERS = (24.5, '#ffd922', '#ff8a02'), (37.22, '#fe5202', '#da0058'), (49.95, '#c816c9', '#834fff'), (62.67, '#6d67ff', '#00c6ff'), (75.4, '#01cb96', '#01a433')
PEACOCK = Layer('<path fill="#fff" fill-rule="evenodd" d="M29.630 66V79.640H19.290V47.360C19.290 42.850 19 38.290 20.370 33.930C22.220 28.060 26.700 23.360 32.480 21.240C47.560 15.720 63.490 26.100 61.780 42.680C60.110 58.850 43.440 64.300 29.630 66zM29.630 56.180C34.100 55.870 38.480 54.960 42.500 52.950C59.330 44.550 49.980 26.020 36.960 30.200C33.580 31.290 31.090 34.050 30.140 37.440C29.600 39.400 29.630 41.500 29.630 43.500z"/>' +
                ''.join(f'<circle cx="76" cy="{y}" r="4.750" fill="url(#f{i})"/>' for i, (y, _, _) in enumerate(FEATHERS)), flat=True, defs=''.join(fade(f'f{i}', (0, a), (1, b)) for i, (_, a, b) in enumerate(FEATHERS)))

# Four by four, and a piece that's about to land where it fits. A block is its light top, its left, its face, its right and its bottom.
BRICKS = {'r': ('#fc7a73 #ff918b', '#e6362d', '#dc2b1d #d0120f', '#b61b13', '#8c0e11 #94140c'), 'g': ('#5eea61 #72f873', '#38c841', '#2fc125 #14a734', '#1d922d', '#077328 #057926'),
          'b': ('#7eadff #8eb9ff', '#3b63fc', '#3c62e9 #2247e5', '#2048cc', '#1c3396 #233ba6'), 'y': ('#ffed7e #ffef90', '#ffce31', '#ffcc09 #ffba23', '#f6ad02', '#cf7f00 #d78800')}
BOARD, PIECE = {'b': ((0, 0), (0, 1), (0, 2)), 'r': ((1, 2), (0, 3), (1, 3), (2, 3)), 'g': ((3, 2), (3, 3))}, ((0, 0), (1, 0), (2, 0), (1, 1))
def brick(x, y, size, paint):
    """paint has what each of the five sides is filled with."""
    a, b, c, d = x, x + size, y, y + size; k = size * .148; top, left, face, right, low = paint
    return (f'<path {left} d="M{a:.2f} {c:.2f}L{a + k:.2f} {c + k:.2f}V{d - k:.2f}L{a:.2f} {d:.2f}z"/><path {right} d="M{b:.2f} {c:.2f}L{b - k:.2f} {c + k:.2f}V{d - k:.2f}L{b:.2f} {d:.2f}z"/><path {top} d="M{a:.2f} {c:.2f}H{b:.2f}L{b - k:.2f} {c + k:.2f}H{a + k:.2f}z"/><path {low} d="M{a:.2f} {d:.2f}H{b:.2f}L{b - k:.2f} {d - k:.2f}H{a + k:.2f}z"/>'
            f'<rect {face} x="{a + k - .05:.2f}" y="{c + k - .05:.2f}" width="{size - 2 * k + .1:.2f}" height="{size - 2 * k + .1:.2f}"/>')
def bricks(board, piece, grow=0): return ''.join(brick(x * 25 + .45, y * 25 + .45, 24.1, board(kind)) for kind, places in BOARD.items() for x, y in places), ''.join(brick(23.3 + x * 24.3, 14.9 + y * 24.3, 23.5, piece) for x, y in PIECE)
def puzzle(gap, back):
    paint = lambda kind: [f'fill="url(#{kind}{i})"' if ' ' in c else f'fill="{c}"' for i, c in enumerate(BRICKS[kind])]
    tones = ''.join(fade(f'{kind}{i}', (0, c.split()[0]), (1, c.split()[1])) for kind, all in BRICKS.items() for i, c in enumerate(all) if ' ' in c)
    under, over = bricks(paint, paint('y')); shape = 'M22.500 14.100H96.200V39.900H71.900V64.200H46.800V39.900H22.500z'
    return Layer(f'<rect width="100" height="100" fill="url(#board)"/><path stroke="{gap}" stroke-width=".9" stroke-opacity=".5" d="M0 25H100M0 50H100M0 75H100M25 0V100M50 0V100M75 0V100"/>' + ''.join(f'<rect x="{x * 25 - .4}" y="{y * 25 - .4}" width="25.800" height="25.800" fill="{gap}"/>' for places in BOARD.values() for x, y in places) + under +
                 f'<path fill="#ffd84a" opacity=".28" filter="url(#s1)" d="{shape}"/><path fill="#04062a" opacity=".62" filter="url(#s2)" transform="translate(1.500 4.600)" d="{shape}"/><path fill="{gap}" d="{shape}"/>{over}', flat=True, defs=tones + down('board', 0, 100, *back) + mist('s1', 1.8) + mist('s2', .9))
def pale(much): return [f'fill="#fff" fill-opacity="{v * much:.3f}"' for v in (1, .8, .62, .5, .36)]

# A silverfish in one color, with gaps for its lines. The corners get a little round.
FISH = ('<mask id="k" maskUnits="userSpaceOnUse" x="0" y="0" width="100" height="100">' + inside('own', 'silverfish') + '</mask>'
        '<filter id="sm" filterUnits="userSpaceOnUse" x="0" y="0" width="100" height="100"><feGaussianBlur stdDeviation=".7"/><feComponentTransfer><feFuncA type="linear" slope="14" intercept="-6.5"/></feComponentTransfer></filter>')
# A music disc from the game on a jukebox: how large it is, its label, and the hole in that.
DISC, LABEL, HOLE_ = 37, 14.43, 3.7
def slice_(turn): return 'M0 0L' + ''.join(f'{DISC * math.cos(math.radians(turn + by)):.2f} {DISC * math.sin(math.radians(turn + by)):.2f}' + (f'A{DISC} {DISC} 0 0 1 ' if by < 0 else 'z') for by in (-25, 25))
WAX = ('<g transform="translate(50 50)">' + f'<circle r="{DISC}" fill="url(#vinyl)"/>' + ''.join(f'<circle r="{DISC * q:.2f}" fill="none" stroke="#000" stroke-opacity=".38" stroke-width=".55"/>' for q in (.9, .81, .72, .63, .54)) +
       ''.join(f'<path fill="url(#sheen)" d="{slice_(turn)}"/>' for turn in (-90, 90)) + '</g>')
VINYL = round_('vinyl', 0, 0, 42, (0, '#44454f'), (.7, '#2b2c34'), (1, '#1a1b20')) + round_('sheen', 0, 0, 42, (0, '#fff', .05), (.55, '#fff', .28), (1, '#fff', .18))
def around(r): return f'M{50 - r} 50a{r} {r} 0 1 0 {2 * r} 0a{r} {r} 0 1 0 {-2 * r} 0z'

# Drawn after the ones in Apple's store, each as a background and the glass on it.
SOD = 'abcacbcb', 'bMbdbcMc', 'MsMMcMnb', 'oNopMnoM', 'NmMonpMm', 'pnmMsNon', 'nompOpNo', 'MnsnnOmp'    # a capital letter has a shadow at its top
def sod(dim=1, clear=None):
    """The squares in their own colors, darker ones, or as white glass: how bright each kind of them is."""
    colors = dict(a='#86d562', b='#52a535', c='#6cc349', d='#3c8527', m='#66412c', n='#805539', o='#976746', p='#ad7a54', s='#998f8b', M='#503120', N='#65402a', O='#764d34'); body = ''
    darker = lambda c: '#' + ''.join(f'{round(int(c[i:i + 2], 16) * dim):02x}' for i in (1, 3, 5))
    for i, row in enumerate(SOD):
        for j, kind in enumerate(row):
            for y, high, one in ((i * 12.5, .88, kind), (i * 12.5 + .88, 11.62, kind.lower())) if kind.isupper() else ((i * 12.5, 12.5, kind),):
                body += f'<rect x="{j * 12.5}" y="{y}" width="12.5" height="{high}" ' + (f'fill="#fff" fill-opacity="{clear[one.lower()] * (.6 if one.isupper() else 1):.2f}"/>' if clear else f'fill="{darker(colors[one])}"/>')
    return ('', f'<g shape-rendering="crispEdges">{body}</g>') if not clear else f'<g shape-rendering="crispEdges">{body}</g>'
APPS = {
    'youtube': (PAPER, [Layer(traced('youtube', '#ff0033'), flat=True), Layer(traced('youtube', None, '#ffffff'), flat=True)]),
    # The white is where both notes are on top of each other, which is why so much of the colors shows.
    'tiktok': (plain((0, '#000000'), (1, '#000000')), [Layer(glyph('brands', 'tiktok', 74.700, '#25f4ee', -3, -1.1), flat=True), Layer(glyph('brands', 'tiktok', 74.700, '#fe2c55', .35, 2.25), flat=True),
                       Layer('<g clip-path="url(#both)">' + glyph('brands', 'tiktok', 74.700, '#fff', -3, -1.1) + '</g>', flat=True, defs='<clipPath id="both">' + re.sub(r'</?g[^>]*>', '', glyph('brands', 'tiktok', 74.700, '#fff')).replace('<path', f'<path transform="translate({50 - 37.35 + .35} {50 - 37.35 + 2.25}) scale({74.7 / 24})"') + '</clipPath>')]),
    'instagram': (None, [Layer(glyph('brands', 'instagram', 74, 'url(#t)'), '#ff9fd0', milk('t', 1, .84))]),
    'discord': (plain((0, '#5662f6'), (1, '#5662f6')), [Layer(traced('discord', '#ffffff'), flat=True)]),
    'google': (WHITE, [Layer('<g transform="translate(12.400 12.300) scale(1.5707)">' + ''.join(f'<path fill="{color}" d="{path}"/>' for color, path in FULL_G) + '</g>', shadow=.45, wheel=True, edge=.2)]),
    'maps': ((fade('g', (0, '#f4f4f5'), (1, '#d6d6d8')), '<rect width="100" height="100" fill="url(#g)"/>'),
             [Layer(big('<path fill="#3fdb58" d="M0 0H228V190C228 222 206 236 176 216L0 97z"/><path fill="#3fdb58" d="M540 0H1024V776L590 492C552 468 540 445 540 412z"/>'), '#1fa83a', shadow=.6, edge=.5),
              Layer(big('<path fill="#fa7dc7" d="M0 398L228 548V1024H0z"/><path fill="#ffca00" d="M540 1024V836C540 790 572 776 612 804L942 1024z"/>'), '#c98a00', shadow=.6, edge=.5),
              Layer(big('<path fill="url(#n)" d="M276 0H492V640H276z"/>'), '#0060d0', fade('n', (0, '#1592ff'), (1, '#0074f2')), shadow=.6, edge=.5),
              Layer(big('<circle cx="1030" cy="-6" r="313" fill="none" stroke="#fff" stroke-width="184" stroke-opacity=".38"/>'), '#6fe886', frost=1, shadow=.5), Layer(big('<circle cx="1030" cy="-6" r="313" fill="none" stroke="#fff" stroke-width="56"/>'), flat=True),
              Layer(big('<circle cx="384" cy="624" r="298" fill="#fff" fill-opacity=".36"/>'), '#c3d4e6', frost=1, shadow=.7), Layer(big('<circle cx="384" cy="624" r="231" fill="#0a8aff"/>'), '#0066dd', shadow=1.2), Layer(big(f'<path fill="#fff" d="{ARROW}"/>'), flat=True)]),
    'photos': (WHITE, [Layer(f'<rect x="38.850" y="10.200" width="22.300" height="34.200" rx="11.150" fill="{color}" transform="rotate({turn} 50 50)"/>', dark)
                       for turn, color, dark in ((270, '#ff6bae', '#cf3f88'), (90, '#8dd00a', '#5f9a08'), (315, '#ff5559', '#d42c34'), (45, '#ffcc08', '#cf9500'), (225, '#9480e0', '#604bb4'), (135, '#0fcb78', '#0f9750'), (180, '#0a9af4', '#0a6cc4'), (0, '#ff8c08', '#df6400'))]),
    'settings': (plain((0, '#a6a6ab'), (1, '#77767c')), [Layer('<g opacity=".4">' + gear(23.7, 19.6, 15, 30) + '</g>', '#d0d0d4', shadow=.4, edge=.4), Layer(gear(39.8, 35, 29, 40, True), '#c4c4c9', milk('t', .94, .8), edge=.8)]),
    'calls': (GREEN, [Layer(f'<path fill="url(#t)" d="{HANDSET}"/>', '#8fe8a0', milk('t', .97, .8))]),
    'messages': (GREEN, [Layer(traced('messages', 'url(#t)'), '#a5efb3', milk('t', .97, .8))]),
    'camera': (plain((0, '#dadada'), (1, '#bababa')), [Layer('<circle cx="50" cy="50" r="39.800" fill="url(#ring)"/>', '#3a3a3c', LENS, shadow=1.1), Layer('<circle cx="50" cy="50" r="36.400" fill="#1c1c1f"/>', flat=True), Layer(LENS_IN, flat=True, defs=LENS),
                                                       Layer('<circle cx="50" cy="50" r="34.200" fill="none" stroke="#8f8fb0" stroke-opacity=".5" stroke-width=".5"/>', flat=True)]),
    'notes': (plain((0, '#ffffff'), (.35, '#f9f9f9'), (1, '#e9e9eb')), [Layer('<rect width="100" height="25" fill="url(#t)"/>', flat=True, defs=fade('t', (0, '#fcd545'), (1, '#ffcf14'))), Layer('<rect y="25" width="100" height="4" fill="url(#t)"/>', flat=True, defs='<linearGradient id="t" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffe9a0" stop-opacity=".55"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></linearGradient>'),
                                                       Layer('<g fill="#bfbdb9">' + ''.join(f'<circle cx="{6.25 * i}" cy="28.300" r="1.250"/>' for i in range(1, 16)) + '</g><g fill="#c1c1c1"><rect x="12.500" y="49" width="75" height="2.200" rx="1.100"/><rect x="12.500" y="73.900" width="75" height="2.200" rx="1.100"/></g>', flat=True)]),
    'calculator': (plain((0, '#d6d6d6'), (1, '#bcbcbc')), [Layer('<rect x="25.200" y="12.700" width="49.600" height="74.600" rx="7" fill="url(#t)"/>', '#0c0b0c', fade('t', (0, '#201f1f'), (1, '#383637')), shadow=1.1, edge=.6),
                                                           Layer('<rect x="31.400" y="18.900" width="37.200" height="18.400" rx="2" fill="url(#t)"/>', '#4a4a4a', fade('t', (0, '#7e7e7e'), (1, '#717171')), shadow=.5, edge=.7),
                                                           Layer('<g fill="url(#t)">' + ''.join(f'<circle cx="{x}" cy="{y}" r="4.900"/>' for x in (36.1, 50) for y in (48.6, 62.5, 76.4)) + '</g>', '#a6a4a1', fade('t', (0, '#e9e8e6'), (1, '#c9c8c6')), shadow=.7, edge=.5),
                                                           Layer('<g fill="url(#t)">' + ''.join(f'<circle cx="63.900" cy="{y}" r="4.900"/>' for y in (48.6, 62.5, 76.4)) + '</g>', '#c96a00', fade('t', (0, '#ff9608'), (1, '#f08c0c')), shadow=.7, edge=.5)]),
    'chatgpt': (plain((0, '#ffffff'), (.5, '#fdfdfd'), (1, '#ebebeb')), [Layer(glyph('brands', 'openai', 79.500, 'url(#t)'), '#000000', fade('t', (0, '#3a3a3a'), (.5, '#1c1c1c'), (1, '#4a4a4a')), shadow=.6, edge=.8)]),
    'claude': (plain((0, '#d97857'), (1, '#da643d')), [Layer(glyph('brands', 'claude', 72.700, '#faf9f5', 2, 0), flat=True)]),
    # The pink one stays, although Apple's own is black on white since iOS 27.2 (the user likes this one better).
    'applemusic': (plain((0, '#ff3a61'), (.12, '#ff355d'), (.5, '#ff1047'), (.7, '#ff003c'), (1, '#ff0030')), [Layer(big(f'<path fill="url(#t)" d="{NOTE}"/>'), '#ffb3c4', milk('t', 1, .8), edge=.7)]),
    # Three sticks of milky glass, so it's whiter where two of them cross.
    'store': (plain((0, '#0091f5'), (.5, '#0077ec'), (1, '#1a5fe4')), [Layer(f'<path fill="none" stroke="#fff" stroke-opacity=".8" stroke-width="8.700" stroke-linecap="round" d="{line}"/>', '#7cc0ff', shadow=.8, edge=.7)
                                                       for line in ('M18.900 61.900H81.100', 'M44.100 22.500L75.200 76.200', 'M55.900 22.500L24.800 76.200')]),
    'weather': (plain((0, '#36a0ff'), (1, '#1b70da')), [Layer('<circle cx="68.700" cy="39.400" r="19.300" fill="url(#s)"/>', '#e8a200', fade('s', (0, '#ffd300'), (1, '#ffb000'))),
                                                        Layer(f'<path fill="url(#t)" d="{CLOUD}"/>', '#9cc8fb', milk('t', .9, .36), frost=1)]),

    # ---- the phone's own, in the same glass. The phone writes the day on the calendar and draws the hands of the clock.
    'calendar': (SILK, []),
    'clock': (SILK, [Layer(DIAL.format(ink='#4e4e4e', dim='#c3c3c3'), flat=True)]),
    'compass': (COAL, [Layer(ROSE, flat=True, defs=ROSE_IN), Layer(TIP, '#c8252b', shadow=.8, edge=.3)]),
    'memos': (COAL, [Layer(wave(0, 10, '#eb4e3d'), flat=True), Layer(wave(11, 21, '#ffffff'), flat=True), Layer('<rect x="49.300" y="10.900" width="1.400" height="78.300" fill="#5f9ffb"/><circle cx="50" cy="10.900" r="2.900" fill="#5c9cfb"/><circle cx="50" cy="89.200" r="2.900" fill="#5c9cfb"/>', '#2f6fd6', shadow=.5, edge=.4)]),
    'contacts': (plain((0, '#d5d5c6'), (1, '#c9cabb')), person('#aaa79a', '#b1aea1', '#a8a699', '#ffffff')),
    'fitness': (plain((0, '#343434'), (1, '#111111')), FITNESS),

    # ---- logos as they come, on their own color
    'gmail': (PAPER, [MAIL_LEGS, MAIL_V]), 'googlevoice': (PAPER, [RECEIVER_, SPEAKER_]),
    'gemini': (PAPER, [GEMINI]),
    'snapchat': (plain((0, '#fffc00'), (1, '#fffc00')), [Layer(traced('snapchat', '#000000'), flat=True), Layer(traced('snapchat', None, '#ffffff'), flat=True)]),
    'amazon': (plain((0, '#ecbc83'), (1, '#ecbc83')), [parcel('#000000', '#7a4a10')]),
    'twitch': (plain((0, '#9146ff'), (1, '#9146ff')), chat('#000')),
    'spotify': (plain((0, '#000000'), (1, '#000000')), [Layer(traced('spotify', 'url(#t)'), '#02b64c', fade('t', (0, '#00e058'), (1, '#00d74f')), shadow=0, edge=.45)]),
    'ytmusic': (PAPER, [Layer('<circle cx="50" cy="50" r="38.180" fill="#ff0033"/>', flat=True), Layer('<circle cx="50" cy="50" r="22.780" fill="none" stroke="#fff" stroke-width="2.200"/><path fill="#fff" d="M42.600 38.700L62.150 50L42.600 61.300z"/>', flat=True)]),
    'uber': (plain((0, '#000000'), (1, '#000000')), [Layer(traced('uber', '#ffffff'), flat=True)]),
    'ubereats': (plain((0, '#06c167'), (1, '#06c167')), [Layer(traced('ubereats', '#000000'), flat=True)]),
    'doordash': (SILK, [Layer(traced('doordash', '#ff320a'), '#ff7a4e', shadow=.9, edge=.4)]),
    'netflix': (plain((0, '#0a0a0a'), (1, '#0a0a0a')), [Layer('<path fill="#b60c15" d="M31 15.500H44.300V82.900Q37.500 83.300 31 84.500zM55.700 15.500H68.800V84.500L55.700 82.900z"/>', '#7c060d', shadow=0, edge=.35),
                                                                   Layer('<g clip-path="url(#n)"><path fill="#4a0308" fill-opacity=".6" filter="url(#s1)" d="M31 15.500H44.500L68.800 84.500Q62.300 83.300 55.300 82.900z"/></g>', flat=True, defs=mist('s1', 1.8) + clip('n', '<path d="M31.300 15.800H44V84H31.300zM56 15.800H68.500V84H56z"/>')),
                                                                   Layer('<path fill="#e80d18" d="M31 15.500H44.500L68.800 84.500Q62.300 83.300 55.300 82.900z"/>', '#a10810', shadow=0, edge=.35)]),
    'prime': (plain((0, '#0578ff'), (1, '#0578ff')), [Layer(traced('prime', '#ffffff'), flat=True)]),
    'hulu': (('<linearGradient id="g" x1="1" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#173848"/><stop offset=".5" stop-color="#0e1e27"/><stop offset="1" stop-color="#040608"/></linearGradient>', GROUND), [Layer(traced('hulu', '#1ce783'), flat=True)]),
    'max': ((round_('g', 50, 42, 66, (0, '#1b242f'), (.35, '#171f29'), (.7, '#0f151d'), (1, '#080b12')), GROUND), [Layer(traced('max', 'url(#t)') + traced('max', 'url(#u)'), '#8f8c96', across('t', 19, 85, (0, '#f3f1f3'), (.4, '#e2dce5'), (.75, '#cdd4de'), (1, '#acbac2')) + down('u', 26, 73, (.3, '#1a1a22', 0), (1, '#1a1a22', .27)), shadow=.6, edge=.35)]),
    'paramount': (plain((0, '#0064ff'), (1, '#0064ff')), [Layer(traced('paramount', '#ffffff'), flat=True)]),
    'appletv': (COAL, [Layer('<g clip-path="url(#tv)"><rect width="100" height="100" fill="#f8f8f9"/><g filter="url(#s1)">' + ''.join(f'<ellipse cx="{x}" cy="{y}" rx="{w}" ry="{h}" fill="{color}"/>' for x, y, w, h, color in GLOSS) + '</g></g>', '#b9b9c2', clip('tv', traced('appletv', '#fff')) + mist('s1', 2.6), shadow=.25, edge=.3)]),
    'crunchyroll': (plain((0, '#ff5e00'), (1, '#ff5e00')), [Layer(traced('crunchyroll', '#ffffff'), flat=True)]),
    'tubi': (('<linearGradient id="g" x1=".615" y1="0" x2=".391" y2=".975">' + ''.join(f'<stop offset="{at}" stop-color="{color}"/>' for at, color in ((0, '#8a31e5'), (.2, '#782bd0'), (.35, '#6926c1'), (.65, '#4c1d9f'), (.82, '#3d188d'), (1, '#391586'))) + '</linearGradient>', GROUND), [Layer(traced('tubi', '#f5f514'), flat=True)]),
    'chess': (('', '<rect width="100" height="100" fill="#312e2b"/><path fill="#3c3936" d="M0 0H50V50H0zM50 50H100V100H50z"/>'), [Layer('<g transform="translate(1.300 1.600)">' + traced('chess', '#1c1b18') + '</g>', flat=True), Layer(traced('chess', '#6bb851'), flat=True), Layer(traced('chess', None, '#9cdf5a'), flat=True), Layer(traced('chess', None, None, '#c0fa87'), flat=True)]),
    'nytgames': (plain((0, '#000000'), (1, '#000000')), [crossword('#000000', '#fefefe', '#d6d4ce'), TIMES]),
    'roblox': (plain((0, '#335fff'), (1, '#335fff')), [Layer(traced('roblox', '#ffffff'), flat=True)]),

    # ---- own symbols for what an app does, where there's no free logo
    'duolingo': (plain((0, '#58cc02'), (1, '#58cc02')), owl('#89e219')),
    'libby': (plain((0, '#4f162b'), (1, '#6e1034')), reader('#a61c49', '#3a0018')),
    'disney': (SEA, [signed('#fff')]),
    'peacock': ((round_('g', 108, -2, 135, (.06, '#404040'), (.15, '#3b3b3b'), (.24, '#333333'), (.33, '#2c2c2c'), (.42, '#262626'), (.5, '#212121'), (.6, '#1d1d1d'), (.68, '#191919'), (.77, '#151515'), (.87, '#121212'), (1, '#0c0c0c')), '<rect width="100" height="100" fill="url(#g)"/>'), [PEACOCK]),
    'pluto': (plain((0, '#fff200'), (1, '#fff200')), [Layer(traced('pluto', '#0d0d0d'), flat=True)]),
    # In the middle, without the banner that's below it for a few days every New Year.
    'capcut': (PAPER, [Layer('<g transform="translate(-1.620 7.740)">' + traced('capcut', '#000000') + '</g>', flat=True)]),
    'geometry': (plain((0, '#ffcd00'), (1, '#ff7f00')), [GEOMETRY]),
    'clips': (plain((0, '#ff9a62'), (.5, '#f7566f'), (1, '#c92a86')), [Layer(f'<rect x="17" y="24.500" width="66" height="14" rx="4.500" fill="url(#t)" {CLAP}/>', '#12040f', fade('t', (0, '#55294a'), (1, '#331430')), shadow=1, edge=.6),
                                                                     Layer(f'<g {CLAP}><g clip-path="url(#arm)" fill="url(#t)">' + ''.join(f'<path d="M{x} 24.500h9l-7.500 14h-9z"/>' for x in (28, 46, 64, 82)) + '</g></g>', flat=True, defs='<clipPath id="arm"><rect x="17" y="24.500" width="66" height="14" rx="4.500"/></clipPath>' + PLAY),
                                                                     Layer('<rect x="17" y="42" width="66" height="42" rx="9" fill="url(#t)"/>', '#e3a3b8', PLAY, shadow=1.1, edge=.5), Layer(play(48.500, 63, 12.500), flat=True, defs=fade('t', (0, '#ff7a5e'), (1, '#d93282')))]),
    'blocks': (plain((0, '#0b0f4c'), (1, '#3f2282')), [puzzle('#30095f', ((0, '#0b0f4c'), (.26, '#161456'), (.5, '#251a64'), (.75, '#341f74'), (1, '#432688')))]),
    # The side of a block of grass in eight by eight squares, in the colors of the one in the store, with its thin shadows.
    'minecraft': (sod(), []),
    'debugger': (plain((0, '#6be58d'), (1, '#0fa24b')), [Layer('<g filter="url(#sm)"><rect width="100" height="100" fill="#fff" mask="url(#k)"/></g>', defs=FISH)]),
    'jukebox': (plain((0, '#c58860'), (1, '#7d4a2f')), [Layer(WAX, defs=VINYL, edge=.6, light=1.0, shadow=2.0), Layer(f'<path fill="url(#l)" fill-rule="evenodd" d="{around(LABEL)}{around(HOLE_)}"/>', defs=down('l', 50 - LABEL, 50 + LABEL, (0, '#7dff4d'), (1, '#22c51f')))]),
    # Royal blue, with a cube of three panes of glass.
    'cubit': (plain((0, '#6d92ff'), (.5, '#4169e1'), (1, '#2743b4')), [pane('left', '#cfdbff', '#9fb5ff'), pane('right', '#8fa8ff', '#5f7df2'), pane('top', '#ffffff', '#eaf0ff')]),
    # Four of Apple's, measured on the ones in the store at the end of 2026.
    'findmy': (plain((0, '#dadada'), (1, '#bababa')), [
        Layer('<circle cx="50" cy="50" r="40" fill="url(#t)"/>', '#00a81c', fade('t', (0, '#00d42c'), (1, '#00d42c')), shadow=1.1, edge=.8), Layer('<circle cx="50" cy="50" r="26.300" fill="#00f531"/>', '#00d62a', shadow=0, edge=.8),
        Layer(f'<path fill="url(#t)" d="M50 50L{spot(50, 50, 40, -29)}A40 40 0 0 1 {spot(50, 50, 40, 29)}z"/>', '#0a9fae', down('t', 10, 40, (0, '#12bf85'), (1, '#0c9dd4')), shadow=0, edge=.9),
        Layer('<circle cx="50" cy="50" r="12.200" fill="url(#t)"/>', '#cfe9d6', fade('t', (0, '#ffffff'), (1, '#e4f8e6')), shadow=.6, edge=.4), Layer('<circle cx="50" cy="50" r="8.400" fill="#007aff"/>', flat=True)]),
    'reminders': (WHITE, [part for y, out, light, dark in ((24.8, '#0091ff', '#c2e8ff', '#0073d6'), (50, '#f53b3b', '#ffd0d0', '#cf1f1f'), (75, '#ff9702', '#ffe2b0', '#d97a00')) for part in
                          (Layer(f'<circle cx="20.400" cy="{y}" r="8.800" fill="{out}"/>', dark, shadow=.8, edge=.7), Layer(f'<circle cx="20.400" cy="{y}" r="4.700" fill="{light}"/>', dark, shadow=.2, edge=.8))] +
                         [Layer('<g fill="#c7c8c8">' + ''.join(f'<rect x="37.200" y="{y - 1}" width="50.800" height="2" rx="1"/>' for y in (24.9, 50, 75)) + '</g>', flat=True)]),
    'wallet': (plain((0, '#333333'), (1, '#121212')), [
        Layer('<rect x="12.600" y="21.900" width="74.800" height="56" rx="8.200" fill="#e4dfd3"/>', '#0a0a0a', shadow=1.2, edge=1.0),
        Layer('<rect x="17.200" y="26.600" width="65.600" height="40" rx="4" fill="url(#t)"/>', '#0074c8', down('t', 26, 34, (0, '#00b4ff'), (1, '#009fe8')), shadow=.4, edge=.7), Layer('<rect x="17.200" y="33.800" width="65.600" height="36" rx="4" fill="#ffc600"/>', '#d99b00', shadow=.4, edge=.8),
        Layer('<rect x="17.200" y="41.500" width="65.600" height="32" rx="4" fill="url(#t)"/>', '#c22c14', down('t', 41, 62, (0, '#ff6a4c'), (1, '#fb3c1c')), shadow=.4, edge=.7),
        Layer('<path fill="url(#t)" d="M12.600 50H31.200C41.400 50 41.200 61.300 50 61.300S58.600 50 68.800 50H87.400V69.700A8.200 8.200 0 0 1 79.200 77.900H20.800A8.200 8.200 0 0 1 12.600 69.700z"/>', '#a2897f', down('t', 50, 78, (0, '#e5d6cb'), (1, '#cdb0a6')), shadow=0, edge=1.0)]),
    'shazam': (WHITE, [Layer('<circle cx="50" cy="50" r="40" fill="url(#t)"/>', '#0a78e0', fade('t', (0, '#52a8ff'), (.75, '#148dff'), (1, '#2b9bff')), shadow=.8, edge=.6), Layer(f'<g fill="none" stroke="url(#t)" stroke-width="8.700" stroke-linecap="round">{HEARD}</g>', '#8fc4f5', down('t', 24, 76, (0, '#ffffff'), (1, '#e2f2ff')), shadow=.6, edge=.5)]),
    'measure': (plain((0, '#313131'), (1, '#131313')), [
        Layer(bars(FINE, 12, '#777777'), shadow=.5, edge=0, light=0), Layer(bars(SCALE, 16, '#ffffff'), shadow=.9, edge=0, light=0),
        Layer('<g filter="url(#s)" transform="translate(.8 1)" opacity=".3">' + beads((110, 914), ((31, '#000'),)) + beads(range(192, 833, 64), ((12, '#000'),)) + '</g>', flat=True, defs=mist('s', 1)),
        Layer(beads((110, 914), ((30, 'url(#b)'), (24, 'url(#a)'), (14.3, 'url(#e)'))) + beads(range(192, 833, 64), ((12, 'url(#d)'), (6.2, 'url(#c)'))), flat=True, defs=BEADS)]),
    # Two pieces of clear glass on top of each other, and a line that shines.
    'freeform': (plain((0, '#00638a'), (.45, '#005069'), (.8, '#003f4d'), (1, '#003846')), [
        Layer('<rect x="31.900" y="12.700" width="55.200" height="56" rx="13.200" fill="url(#t)"/>', '#0b8ba4', down('t', 12, 69, (0, '#12a4be', .8), (1, '#23a0b2', .8)), shadow=.7, edge=.5, light=.75),
        Layer('<circle cx="41.500" cy="58" r="29.300" fill="url(#t)"/>', '#009fb6', '<linearGradient id="t" gradientUnits="userSpaceOnUse" x1="24" y1="34" x2="56" y2="86"><stop offset="0" stop-color="#00c2d8" stop-opacity=".88"/><stop offset="1" stop-color="#009db4" stop-opacity=".88"/></linearGradient>', shadow=.8, edge=.5, light=.8),
        Layer(f'<clipPath id="c"><circle cx="41.500" cy="58" r="28.600"/></clipPath><rect clip-path="url(#c)" x="32.600" y="13.400" width="53.800" height="54.600" rx="12.500" fill="#58e0ee" fill-opacity=".2"/>', flat=True),
        Layer(f'<path fill="none" stroke="url(#t)" stroke-width="6.500" stroke-linecap="round" stroke-linejoin="round" d="{SCRIBBLE}"/>', '#86eef2', down('t', 31, 64, (0, '#a6ffff'), (1, '#d2ffff')), shadow=.9, edge=.35, light=1.0)]),
}

# ---------------------------------------------------------------- the two other looks of every app: on black, and as white glass

NIGHT = plain((0, '#313131'), (1, '#141414'))
# glass() treats colors above .9 as white, so a fade stays on one side of that, or a step shows.
# In the dark, a white glyph takes the color that was behind it: one color for all layers, or one for each (None stays as it is). Something else than colors
# is a whole other picture, like in APPS.
EVENING = {
    'minecraft': (sod(.84), None),
    # A black disc would get lost on black, so its brown only gets darker.
    'debugger': ('#6df094', '#1fbf5a'), 'jukebox': (plain((0, '#6b4531'), (1, '#3b2418')), [None, None]),
    'findmy': (plain((0, '#3a3a3c'), (1, '#1c1c1e')), None), 'reminders': (NIGHT, [None, None, None, None, None, None, ('#6b6b70', '#6b6b70')]), 'wallet': (plain((0, '#262626'), (1, '#070707')), None), 'shazam': (NIGHT, None),
    'measure': (plain((0, '#262626'), (1, '#070707')), None),
    'freeform': (plain((0, '#12323d'), (1, '#06181f')), None),
    'youtube': [None, ('#ffffff', '#f1f1f3')], 'discord': ('#8d96ff', '#5b67f5'), 'settings': ('#c9c9ce', '#8e8e94'), 'calls': ('#5ff57a', '#25d244'), 'messages': ('#5ff57a', '#25d244'), 'chatgpt': ('#ffffff', '#e9e9ed'), 'claude': ('#e58a68', '#d9643d'),
    'applemusic': ('#ff5474', '#ff1540'), 'store': ('#4fdcff', '#2f8dff'), 'instagram': 'dawn', 'calculator': [('#5a5a5e', '#444447'), None, None, None], 'maps': (plain((0, '#48484b'), (1, '#2c2c2e')), None),
    'notes': (NIGHT, [None, None, ('#6b6b70', '#6b6b70')]), 'tiktok': (plain((0, '#1a1a1a'), (1, '#000000')), None),
    'clock': (NIGHT, [Layer(DIAL.format(ink='#f2f2f4', dim='#6b6b70'), flat=True)]),
    'contacts': (plain((0, '#3c3c3e'), (1, '#1d1d1f')), person('#6e6e73', '#7a7a80', '#68686d', '#f2f2f7', .35)), 'fitness': (plain((0, '#1f1f1f'), (1, '#050505')), None), 'libby': (NIGHT, reader('#c2215a', '#000000')), 'duolingo': (NIGHT, owl('#7bd80f')), 'disney': (NIGHT, [signed('url(#t)')]), 'peacock': (NIGHT, None), 'nytgames': (plain((0, '#000000'), (1, '#000000')), [crossword('#0a0a0b', '#8e8e93', '#6e6e73'), TIMES]),
    'geometry': (NIGHT, [dash((((0, '#3a3a3c'), (1, '#2c2c2e')), ((0, '#1f1f21'), (1, '#121213'))), (((0, '#e05500'), (1, '#d85000')), ((0, '#c23a00'), (1, '#b83600'))), (((0, '#fee070'), (1, '#fec020')), ((0, '#ffa000'), (1, '#ffc040'))), (((.1, '#02202b'), (1, '#05475b')), ((0, '#043a4b'), (1, '#077396'))), (((.1, '#01151c'), (1, '#033848')), ((0, '#032c3a'), (1, '#055a75'))), '#ffc21a', False)]),
    'blocks': (NIGHT, [puzzle('#050506', ((0, '#222224'), (1, '#0f0f10')))]),
    'snapchat': (NIGHT, [Layer(traced('snapchat', None, '#fffc00'), flat=True)]), 'amazon': (NIGHT, [parcel('#ffa31a', '#000000')]), 'twitch': (NIGHT, chat('#9146ff')), 'prime': ('#4cb5ff', '#1a86f5'), 'paramount': ('#4f9bff', '#1a6cff'),
    'crunchyroll': ('#ff983f', '#fa6d0a'), 'roblox': ('#6796ff', '#2f66ff'), 'cubit': [('#7f9bff', '#5b7bf5'), ('#4f6fe8', '#3450c4'), ('#c3d0ff', '#9db2ff')],
    'clips': [('#ffffff', '#e9eaee'), ('#3a3a3d', '#2c2c2f'), ('#ff9468', '#e23a86'), ('#ffffff', '#f4f4f6')], 'capcut': ('#ffffff', '#f0f0f3'), 'uber': ('#ffffff', '#f2f2f4'), 'spotify': ('#2be86c', '#17c653'), 'ubereats': ('#0fd077', '#06c167'), 'pluto': ('#fff200', '#fff200'),
}
# White glass that's more than one number for each layer.
def cut(id, holes): return f'<mask id="{id}" maskUnits="userSpaceOnUse" x="-10" y="-10" width="120" height="120"><rect x="-10" y="-10" width="120" height="120" fill="#fff"/><g fill="#000">{holes}</g></mask>'
RINGS_CLEAR = ''.join(across(f'e{i}', 50, 60, (0, '#000', .85), (.42, '#000', .8), (1, '#000', 0)) + cut(f'm{i}', f'<rect x="50" y="{50 - r - 5}" width="11" height="10" fill="url(#e{i})"/>') +
                      f'<g fill="#fff" stroke="#fff" opacity="{much}"><circle mask="url(#m{i})" cx="50" cy="50" r="{r}" fill="none" stroke-width="{RING}"/><path stroke="none" d="M50 {50 - r - RING / 2}A{RING / 2} {RING / 2} 0 0 1 50 {50 - r + RING / 2}z"/></g>' for i, ((r, *_), much) in enumerate(zip(RINGS, (1, .82, .64))))
CROSS_CLEAR = ('<g fill="#fff"><rect x="46.900" width="33.550" height="29.700" fill-opacity=".66"/><rect x="81.950" width="19" height="29.700" fill-opacity=".34"/><rect y="31.300" width="10.200" height="33.550" fill-opacity=".34"/><rect x="11.750" y="31.300" width="33.550" height="33.550" fill-opacity=".48"/><rect x="11.750" y="66.400" width="33.550" height="34" fill-opacity=".66"/>'
               '<path d="M0 29.700H45.300V0H46.900V29.700H80.450V0H81.950V29.700H100V31.300H46.900V100H45.300V66.400H11.750V100H10.200V66.400H0V64.850H10.200V31.300H0zM11.750 31.300V64.850H45.300V31.300z" fill-rule="evenodd"/></g>' + glyph('brands', 'newyorktimes', 31.450, '#fff', 25.300, 21.800))
PARCEL_CLEAR = f'<g fill="#fff"><path fill-opacity=".55" d="M33.300 -1H66.700V12.900H51.900A1.900 1.900 0 0 0 50 14.800V29.500H35.200A1.900 1.900 0 0 1 33.300 27.600z"/><path fill-opacity=".9" d="M50 29.500V14.800A1.900 1.900 0 0 1 51.900 12.900H66.700z"/><path d="{SMILE}"/></g>'
PUPILS = ''.join(f'<rect x="{x}" y="38.770" width="14.960" height="22.950" rx="7.480"/><circle cx="{light}" cy="43.050" r="{r}" fill="#fff"/>' for x, light, r in ((17.17, 18.35, 4.8), (67.68, 67.9, 5)))
EYES = ''.join(f'<rect x="{x}" y="29.700" width="31.550" height="40.860" rx="15.770"/>' for x in (6.44, 61.83))
BEAK = '<path d="M50 69.150C48.700 69.150 40 67.400 38.180 67.070C38.500 61.300 43.500 56.880 50 56.880S61.500 61.300 61.820 67.070C60 67.400 51.300 69.150 50 69.150z"/>', '<path d="M41.450 67.700L50 69.150L58.550 67.700V68.450A8.550 8.550 0 0 1 41.450 68.450z"/>'
OWL_CLEAR = cut('a', EYES + ''.join(BEAK)) + cut('b', PUPILS) + f'<g fill="#fff"><g mask="url(#a)"><g opacity=".42">{flip(OWL)}</g></g><g mask="url(#b)">{EYES}</g><g opacity=".95">{BEAK[0]}</g><g opacity=".66">{BEAK[1]}</g></g>'
READER_CLEAR = (cut('a', '<path d="M9 75L16 70.300L44.700 75.850H55.300L84.200 70.300L91 75V110H9z"/>') + f'<g fill="#fff"><g opacity=".6">{HAIR}</g><g opacity=".85">{RIBBON}</g><g mask="url(#a)">{PAGES}</g>'
                '<path fill-opacity=".72" d="M13.700 70.200C14.400 70.200 15 70.300 15.700 70.450L44.650 75.850V101H9.200V74.700A4.500 4.500 0 0 1 13.700 70.200z"/><path fill-opacity=".46" d="M86.450 70.200C85.750 70.200 85.150 70.300 84.450 70.450L55.300 75.850V101H90.950V74.700A4.500 4.500 0 0 0 86.450 70.200z"/><path fill-opacity=".58" d="M44.650 75.850H55.300V101H44.650z"/></g>')
PEACOCK_CLEAR = re.sub(r'<circle[^>]*/>', '', PEACOCK.body) + ''.join(f'<circle cx="76" cy="{y}" r="4.750" fill="#fff" fill-opacity="{much}"/>' for (y, _, _), much in zip(FEATHERS, (.95, .82, .7, .6, .5)))
DASH_CLEAR = (cut('a', f'<path stroke="#000" stroke-width="8" stroke-linejoin="round" d="{CUBE}"/>') + cut('b', ''.join(f'<path d="{d}"/>' for d in (*EYES_, MOUTH))) + clip('c', f'<path d="{STAGE}"/>') +
              f'<g fill="#fff"><g mask="url(#a)"><path fill-opacity=".5" fill-rule="evenodd" d="M0 0H100V100H0z{STAGE}"/><g clip-path="url(#c)"><path fill-rule="evenodd" d="M15.450 55.200L31.200 86.900H-.300zM15.500 58.750L2.290 85.250H28.700z"/><rect x="29" y="86" width="64" height=".950" fill-opacity=".8"/></g></g>'
              f'<path mask="url(#b)" d="{CUBE}"/><path fill-opacity=".8" d="{" ".join(LOOKS)}"/></g>')

# How bright each layer is as white glass: 0 cuts a hole, None leaves it out, and light on light gets brighter in '+' ones. One number is for all layers.
CLEAR = {
    'jukebox': cut('dd', f'<circle cx="50" cy="50" r="{LABEL + 1.5}"/>') + f'<circle cx="50" cy="50" r="{DISC}" fill="#fff" fill-opacity=".72" mask="url(#dd)"/><path fill="#fff" fill-rule="evenodd" d="{around(LABEL)}{around(HOLE_)}"/>',
    'findmy': '<g fill="#fff"><path fill-opacity=".42" fill-rule="evenodd" d="M10 50a40 40 0 1 0 80 0a40 40 0 1 0 -80 0zM23.700 50a26.300 26.300 0 1 1 52.600 0a26.300 26.300 0 1 1 -52.600 0z"/><path fill-opacity=".62" fill-rule="evenodd" d="M23.700 50a26.300 26.300 0 1 0 52.600 0a26.300 26.300 0 1 0 -52.600 0zM37.800 50a12.200 12.200 0 1 1 24.400 0a12.200 12.200 0 1 1 -24.400 0z"/>' + f'<path fill-opacity=".5" d="M{spot(50, 50, 12.2, -29)}L{spot(50, 50, 40, -29)}A40 40 0 0 1 {spot(50, 50, 40, 29)}L{spot(50, 50, 12.2, 29)}A12.200 12.200 0 0 0 {spot(50, 50, 12.2, -29)}z"/>' + '<circle cx="50" cy="50" r="9"/></g>',
    'minecraft': sod(clear=dict(a=.96, c=.88, b=.76, d=.62, s=.66, p=.5, o=.42, n=.34, m=.22)), 'measure': [.5, 1, None, .8], 'freeform': [.36, .52, .7, 1], 'reminders': [.9, 0, .9, 0, .9, 0, .55], 'wallet': [.4, .55, .7, .85, .95], 'shazam': [.5, 1],
    'snapchat': [None, 1], 'cubit': [.62, .36, 1], 'clips': [1, .3, .97, 0], 'youtube': [.95, 0], 'tiktok': [.5, .5, 1], 'photos': '+.52', 'store': '+.68', 'settings': [.5, 1], 'weather': [.62, .97], 'maps': [.34, .34, .62, .3, .62, .42, .95, 0], 'notes': [.95, None, .75], 'calculator': [.95, .28, .06, .4],
    'camera': '<circle cx="50" cy="50" r="37.500" fill="none" stroke="#fff" stroke-width="5"/><circle cx="50" cy="50" r="31" fill="#fff" fill-opacity=".3"/><circle cx="50" cy="50" r="15" fill="#fff" fill-opacity=".62"/><path d="M31 44A20 20 0 0 1 44 31" fill="none" stroke="#fff" stroke-width="4.500" stroke-linecap="round"/>',
    'clock': DIAL.format(ink='#fff', dim='rgba(255,255,255,.62)'), 'compass': '<circle cx="50" cy="50" r="41.700" fill="#fff" fill-opacity=".1" stroke="#fff" stroke-opacity=".4" stroke-width=".6"/>' + rose('#fff', 'rgba(255,255,255,.45)', 'rgba(255,255,255,.5)') + TIP.replace('#ff4044', '#fff'), 'memos': [.62, 1, .85], 'contacts': '<circle cx="43.750" cy="50" r="31.600" fill="#fff" fill-opacity=".38"/><path fill="#fff" d="M19.900 70.800A35.500 35.500 0 0 1 67.600 70.800A31.650 31.650 0 0 1 19.900 70.800z"/><ellipse cx="43.850" cy="42.500" rx="12.850" ry="13.400" fill="#fff"/><path fill="#fff" fill-opacity=".9" d="M87.500 0H100V33.350H87.500z"/><path fill="#fff" fill-opacity=".62" d="M87.500 33.350H100V66.600H87.500z"/><path fill="#fff" fill-opacity=".38" d="M87.500 66.600H100V100H87.500z"/>',
    'gmail': [.62, 1], 'googlevoice': big(f'<g fill="#fff"><path d="{RECEIVER}"/><path fill-opacity=".55" d="{SPEAKER}"/></g>'), 'ytmusic': [.5, 1], 'twitch': [.45, 1], 'fitness': RINGS_CLEAR, 'nytgames': CROSS_CLEAR, 'amazon': PARCEL_CLEAR, 'gemini': down('t', 12, 88, (0, '#fff'), (1, '#fff', .72)) + f'<g fill="url(#t)">{STAR}</g>',
    'duolingo': OWL_CLEAR, 'libby': READER_CLEAR, 'peacock': PEACOCK_CLEAR, 'chess': [None, .5, .9, 1], 'netflix': [.55, None, 1], 'geometry': DASH_CLEAR, 'blocks': '<mask id="m" maskUnits="userSpaceOnUse" x="0" y="0" width="100" height="100"><rect width="100" height="100" fill="#fff"/><path fill="#000" d="M22 13.600H96.700V40.400H72.400V64.700H46.300V40.400H22z"/></mask>' + '<g mask="url(#m)">{}</g>{}'.format(*bricks(lambda kind: pale(.62), pale(1.150))),
}

def blur(a, size): return np.asarray(Image.fromarray(np.clip(a * 255 + .5, 0, 255).astype('uint8')).filter(ImageFilter.GaussianBlur(size))).astype(float) / 255
def color(text): return np.array([int(text[i:i + 2], 16) for i in (1, 3, 5)]) / 255
def lay(under, over, alpha): return under + (over - under) * alpha[..., None]

# How deep inside of a shape a place is, by how much a blurred copy of the shape has lost there.
DEEP = np.linspace(-3, 3, 601); LOST = np.array([.5 * (1 + math.erf(d / 2 ** .5)) for d in DEEP])
WHEEL = [(0, '#fe4848'), (15, '#fe4b50'), (30, '#f94f5d'), (60, '#f94f5d'), (72, '#3286ff'), (108, '#3286ff'), (120, '#2c8bf3'), (135, '#139bcc'), (150, '#09ab9d'), (165, '#0fb66e'), (180, '#11bb5f'), (195, '#13bb5d'), (210, '#30be40'), (225, '#6cc20f'), (240, '#bec702'), (255, '#f9cc06'),
         (270, '#ffcf10'), (285, '#ffce0b'), (300, '#ffb60c'), (315, '#ff7c26'), (330, '#fd523b'), (345, '#fe4844'), (360, '#fe4848')]

def paint(layer, how):
    """Other colors for a layer, from its top to its bottom."""
    if how == 'dawn': own = dawn(layer.shape[0])
    else:
        rows = np.flatnonzero(layer[..., 3].max(1) > .02); at = np.clip((np.arange(layer.shape[0]) - rows[0]) / max(rows[-1] - rows[0], 1), 0, 1)
        own = np.broadcast_to(lay(color(how[0]), color(how[1]), at)[:, None], layer[..., :3].shape)
    a = layer[..., 3]
    return np.dstack([own, np.clip(a * 2, 0, 1) if a.max() > .9 else a])    # milky glass would only get dirty on black

def glass(picture, layer, how, multiply, night=False):
    """One layer of glass: a line around it, light that's caught right behind that line on two sides, a shade inside at the top, and a soft shadow of its own color."""
    n = picture.shape[0]; per = n / 100; a = layer[..., 3]; own = layer[..., :3]
    if how.wheel:
        y, x = np.mgrid[0:n, 0:n] / n - .5
        turn = np.where(np.hypot(x, y) < .21, 90, np.degrees(np.arctan2(x, -y)) % 360)
        own = np.stack([np.interp(turn, [at for at, _ in WHEEL], [color(c)[i] for _, c in WHEEL]) for i in range(3)], -1)
    if how.flat: return lay(picture, own, a)
    solid = np.clip(a / max(a.max(), .01) * 1.02, 0, 1) if a.max() < .98 else np.clip(a * 2.6, 0, 1)
    deep = color(how.dark) if how.dark else own * .62
    down = lambda x, by: np.pad(x, ((round(by), 0), (0, 0)))[:n]
    if how.shadow:
        wide = blur(solid, per * 2.4); spread = np.stack([blur(own[..., i] * solid, per * 2.4) for i in range(3)], -1) / np.maximum(wide, .02)[..., None]
        shadow = np.where(spread.mean(-1, keepdims=True) > .9, picture * .6, spread * .8)
        picture = lay(picture, shadow, down(wide, per * 1.5) * (1 - solid) * .34 * how.shadow + down(wide, per * 1.5) * solid * .1 * how.shadow)
    if how.frost: picture = lay(picture, np.stack([blur(picture[..., i], per * 2.4) for i in range(3)], -1), solid)
    soft = blur(solid, per * 1.2); far = np.interp(soft, LOST, DEEP) * 1.2
    gy, gx = np.gradient(blur(solid, per * 1.5)); long = np.hypot(gx, gy) + 1e-6
    out = (gx * .66 + gy * .75) / long    # 1 where the light comes from, -1 on the other side
    line = np.clip((.75 - far) / .25, 0, 1); light = np.exp(-((far - 1.15) / .5) ** 2) * np.where(out > 0, np.abs(out) ** 1.3, .5 * np.abs(out) ** 1.3)
    shade = np.clip(1 - down(blur(solid, per * 3), per * 1.8), 0, 1) ** 1.4
    pale = own.mean(-1, keepdims=True) > .9
    body = lay(own, np.broadcast_to(deep, own.shape), shade * np.where(pale[..., 0], .3, .5) * how.edge)
    body = lay(body, np.where(pale, body, np.broadcast_to(deep, own.shape)), line * .45 * how.edge)
    body = np.clip(body + light[..., None] * np.where(pale, .5, .34) * how.light, 0, 1)
    if multiply:
        # Like colored glass on colored glass, but not on the paper below. On black it gets lighter instead.
        both = np.clip((1 - picture.min(-1)) * 3.2 - .35, 0, 1) if not night else np.clip((picture.max(-1) - picture.min(-1)) * 3.2 - .6, 0, 1)
        body = lay(body, np.clip(picture * body * 1.02, 0, 1) if not night else 1 - (1 - picture * .6) * (1 - body * .8), both)
    # Where light is caught, nothing shines through.
    return lay(picture, body, np.clip(a + solid * (light * .6 + line * .25) * (1 - a), 0, 1))

def dawn(n):
    """Instagram's colors, which don't follow any line."""
    rows = ['#6a0eff #ca00d9 #e601c0', '#a402f4 #f000b4 #f6009c', '#ff1f45 #ff1470 #f8015b', '#ff6512 #ff7a08 #ff3440', '#f79b00 #fbcc00 #ff3f3c']
    grid = np.array([[color(c) for c in row.split()] for row in rows])
    small = Image.fromarray((np.pad(grid, ((1, 1), (1, 1), (0, 0)), 'edge') * 255 + .5).astype('uint8'))
    big = small.resize((n * 5 // 3, n * 7 // 5), Image.BICUBIC); w, h = big.size
    return np.asarray(big.crop(((w - n) // 2, (h - n) // 2, (w - n) // 2 + n, (h - n) // 2 + n)).filter(ImageFilter.GaussianBlur(n * .05))).astype(float) / 255

# ---------------------------------------------------------------- small symbols, white so the phone can color them, in the order of Canvas.Mark

# Own ones, where the others don't look like the ones on a phone. Lines take the width of the symbol, on a grid of 512.
def line(d, more=''): return f'<path fill="none" stroke="#000" stroke-width="32" stroke-linecap="round" stroke-linejoin="round" d="{d}"{more}/>'
UTURN = line('M170 96L84 182L170 268M84 182H318A106 106 0 0 1 318 394H196')
def head(x, y, r, turn, way):
    """The tip of an arrow that goes around a circle, to the right or the left."""
    return f'<path stroke="#000" stroke-width="16" stroke-linejoin="round" transform="translate({spot(x, y, r, turn)}) rotate({turn if way > 0 else turn + 180})" d="M-28 -56L58 0L-28 56z"/>'
TEN = line(arc(256, 272, 188, 10, 318)) + head(256, 272, 188, 2, -1)
CELL_ = '<path fill-rule="evenodd" d="M96 140H372A68 68 0 0 1 440 208V304A68 68 0 0 1 372 372H96A68 68 0 0 1 28 304V208A68 68 0 0 1 96 140zM98 172A38 38 0 0 0 60 210V302A38 38 0 0 0 98 340H370A38 38 0 0 0 408 302V210A38 38 0 0 0 370 172z"/><path d="M460 208C480 214 492 233 492 256S480 298 460 304z"/>'
DRAWN = {
    # Seen from the front: two eyepieces, two barrels, and what holds them together.
    'binoculars': (lambda half: half + '<g transform="translate(512 0) scale(-1 1)">' + half + '</g><path d="M214 196H298V304H214z"/>')('<path d="M148 70H198A22 22 0 0 1 220 92V122H126V92A22 22 0 0 1 148 70z"/><path d="M122 146H220V318H36L86 172A38 38 0 0 1 122 146z"/><path d="M32 342H220V398A42 42 0 0 1 178 440H74A42 42 0 0 1 32 398z"/>'),
    # The three keys of the camera's Siri, measured on Apple's: a question, Siri itself, and looking something up.
    'ask': '<g transform="translate(-256.400 -272.500) scale(1.830)"><path d="M203 183H357A36 36 0 0 1 393 219V317A36 36 0 0 1 357 353H271L230 393A4 4 0 0 1 223 390V353H203A36 36 0 0 1 167 317V219A36 36 0 0 1 203 183z" fill="none" stroke="#000" stroke-width="20" stroke-linejoin="round"/><path d="M224 245H334M224 291H298" fill="none" stroke="#000" stroke-width="12.500" stroke-linecap="round"/></g>',
    'siri-ring': '<g transform="translate(-116.300 -116.300) scale(1.311)"><path fill-rule="evenodd" d="M284 101A183 183 0 1 1 284 467A183 183 0 1 1 284 101zM135 255C135 185 200 133 282 133C365 133 430 190 430 250C430 290 410 317 380 317C330 317 290 271 230 271C190 271 170 290 152 290C141 290 135 275 135 255zM170 352C170 322 195 302 226 302C275 302 320 345 385 346C398 346 403 355 403 366C398 405 345 437 282 437C215 437 170 400 170 352z"/></g>',
    'look-up': '<mask id="gap" maskUnits="userSpaceOnUse" x="0" y="0" width="560" height="560"><rect width="560" height="560" fill="white"/><circle cx="363" cy="340" r="63" fill="black"/><path d="M363 340L425 402" stroke="black" stroke-width="42" stroke-linecap="round"/></mask><g transform="translate(-228 -236) scale(1.660)"><g mask="url(#gap)"><rect x="159" y="189" width="244" height="188" rx="24" fill="none" stroke="#000" stroke-width="18"/><circle cx="234" cy="258" r="26.500"/><path d="M160 344L203 307Q214 298 225 307L248 327L304 283Q318 272 332 283L403 340V377H160z"/></g><circle cx="363" cy="340" r="42" fill="none" stroke="#000" stroke-width="14.500"/><path d="M393 370L429 406" fill="none" stroke="#000" stroke-width="18.500" stroke-linecap="round"/></g>',
    'more': ''.join(f'<circle cx="{x}" cy="256" r="50"/>' for x in (92, 256, 420)),
    'undo': UTURN, 'redo': f'<g transform="translate(512 0) scale(-1 1)">{UTURN}</g>',
    'flashlight': '<rect x="152" y="24" width="208" height="58" rx="24"/><path fill-rule="evenodd" d="M152 106H360V128C360 184 316 196 316 252V452A36 36 0 0 1 280 488H232A36 36 0 0 1 196 452V252C196 196 152 184 152 128zM256 232A24 24 0 0 0 232 256V304A24 24 0 0 0 280 304V256A24 24 0 0 0 256 232z"/>',
    'wifi': line(arc(256, 408, 312, -43, 43)) + line(arc(256, 408, 200, -43, 43)) + '<path stroke="#000" stroke-width="24" stroke-linejoin="round" d="M256 410L190 340A97 97 0 0 1 322 340z"/>',
    'bluetooth': line('M154 162L358 350L256 446V66L358 162L154 350'),
    'cellular': ''.join(f'<rect x="{x}" y="{440 - tall}" width="80" height="{tall}" rx="24"/>' for x, tall in ((42, 112), (158, 192), (274, 280), (390, 368))),
    'airdrop': ''.join(line(arc(256, 262, r, -136, 136)) for r in (206, 134)) + '<circle cx="256" cy="262" r="58"/>',
    'rotation': line(arc(256, 262, 206, 40, 326)) + head(256, 262, 206, 334, 1) + '<rect x="166" y="246" width="180" height="134" rx="28"/>' + line('M206 252V210A50 50 0 0 1 306 210V252'),
    'timer': line('M256 62V146M256 62A194 194 0 1 1 116 122') + '<path stroke="#000" stroke-width="14" stroke-linejoin="round" d="M160 168L286 242A32 32 0 1 1 242 286z"/>',
    'steps': '<g transform="translate(-46 -46) scale(1.18)"><g transform="rotate(-8 170 200)"><path d="M170 60C214 60 232 110 226 160C222 196 212 214 206 240H138C130 214 112 190 112 150C112 100 132 60 170 60z"/><path d="M140 268H204C206 310 198 338 172 338S138 310 140 268z"/></g><g transform="rotate(8 342 320)"><path d="M342 168C298 168 280 218 286 268C290 304 300 322 306 348H374C382 322 400 298 400 258C400 208 380 168 342 168z"/><path d="M372 376H308C306 418 314 446 340 446S374 418 372 376z"/></g></g>',
    'expand': line('M296 216L440 72M320 72H440V192M216 296L72 440M192 440H72V320'), 'contract': line('M440 72L296 216M296 96V216H416M72 440L216 296M96 296H216V416'),
    'record': '<circle cx="256" cy="256" r="206" fill="none" stroke="#000" stroke-width="32"/><circle cx="256" cy="256" r="138"/>',
    'waveform': line(''.join(f'M{x} {256 - tall / 2}V{256 + tall / 2}' for x, tall in zip(range(40, 480, 72), (56, 176, 330, 210, 400, 200, 80)))),
    'battery': CELL_ + '<rect x="84" y="196" width="300" height="120" rx="20"/>', 'low-power': CELL_ + '<path d="M104 196H216V316H104A20 20 0 0 1 84 296V216A20 20 0 0 1 104 196z"/>',
    'dark-mode': '<circle cx="256" cy="256" r="206" fill="none" stroke="#000" stroke-width="32"/><path d="M256 60A196 196 0 0 1 256 452V368A112 112 0 0 0 256 144z"/><path d="M256 144A112 112 0 0 0 256 368z"/>',
    'text-size': letters('A', 128, 326, 164, '#000') + letters('A', 344, 262, 292, '#000'), 'aa': letters('AA', 256, 256, 232, '#000', tight=-10),
    'split': '<rect x="28" y="150" width="168" height="212" rx="46"/><rect x="316" y="150" width="168" height="212" rx="46"/>' + line('M256 72V440', ' style="stroke-width:38"'),
    'hide-list': line('M60 108H452M60 220H452M256 316V446M192 388L256 450L320 388'),
    'jump': '<circle cx="256" cy="66" r="48"/>' + line('M256 178L142 104M256 178L370 104', ' style="stroke-width:44"') + line('M256 188V282', ' style="stroke-width:92"') + line('M238 304L176 344L204 420M274 304L336 344L308 420', ' style="stroke-width:46"') + line('M150 488H362'),
    'sword': '<g transform="rotate(45 256 256)" stroke="#000" stroke-width="14" stroke-linejoin="round"><path d="M256 -46L292 4V322H220V4z"/><rect x="156" y="340" width="200" height="40" rx="14"/><rect x="234" y="380" width="44" height="98"/><circle cx="256" cy="506" r="30"/></g>',
    'pickaxe': '<g transform="translate(-14 14) rotate(45 256 256)" stroke="#000" stroke-linejoin="round"><path stroke-width="16" d="M24 152C94 34 418 34 488 152C420 108 350 92 256 92S92 108 24 152z"/><path stroke-width="16" d="M232 60H280V136H232z"/><path stroke-width="16" d="M236 136H276V524A20 20 0 0 1 236 524z"/></g>',
    'orb': '<circle cx="256" cy="256" r="206" fill="none" stroke="#000" stroke-width="32"/>' + line('M126 256C168 144 214 144 256 256S344 368 386 256') + line('M126 256C168 322 214 322 256 256S344 190 386 256', ' stroke-opacity=".6"'),
    'stand': '<circle cx="256" cy="62" r="48"/><path d="M212 134H300A56 56 0 0 1 356 190V300A20 20 0 0 1 316 300V200H308V470A25 25 0 0 1 260 470V330H252V470A25 25 0 0 1 204 470V200H196V300A20 20 0 0 1 156 300V190A56 56 0 0 1 212 134z"/>',
    'quote': ''.join(f'<path transform="translate({x} 0)" d="M172 118C90 146 36 212 36 306A84 84 0 1 0 120 222C116 222 112 222 108 223C116 194 140 168 178 152A18 18 0 0 0 172 118z"/>' for x in (0, 226)),
    'back-10': TEN + letters('10', 256, 278, 128, '#000'), 'forward-10': f'<g transform="translate(512 0) scale(-1 1)">{TEN}</g>' + letters('10', 256, 278, 128, '#000'),
}
# The two that posts have next to the heart, with lines as thin as its own.
DRAWN |= {
    'plane': line('M446 70L64 212C50 218 50 238 64 244L222 302L280 460C286 474 306 474 312 460L460 84C464 74 456 66 446 70zM222 302L336 188'),
    'comment': line('M256 74C148 74 64 148 64 242C64 294 90 338 130 370C132 398 120 424 102 442C142 442 180 426 208 404C223 408 239 410 256 410C364 410 448 336 448 242S364 74 256 74z'),
}
DRAWN |= {
    'chest': '<path fill-rule="evenodd" d="M132 84H380A84 84 0 0 1 464 168V232H308V212A24 24 0 0 0 284 188H228A24 24 0 0 0 204 212V232H48V168A84 84 0 0 1 132 84zM48 264H204V292A24 24 0 0 0 228 316H284A24 24 0 0 0 308 292V264H464V392A36 36 0 0 1 428 428H84A36 36 0 0 1 48 392zM236 220H276V284H236z"/>',
    'heard': f'<g transform="scale(5.12) translate(50 50) scale(1.75) translate(-50 -50)" fill="none" stroke="#000" stroke-width="8.700" stroke-linecap="round">{HEARD}</g>',
    'slow': ''.join(f'<circle cx="{256 + 200 * math.sin(math.radians(i * 15)):.1f}" cy="{256 - 200 * math.cos(math.radians(i * 15)):.1f}" r="{13 if i % 2 else 17}"/>' for i in range(24)) + '<circle cx="256" cy="256" r="122" fill="none" stroke="#000" stroke-width="32"/>',
    'pano': line('M52 128C180 172 332 172 460 128V384C332 340 180 340 52 384z') + line('M150 256H362M306 200L362 256L306 312'),
    'portrait': line('M64 176V112A48 48 0 0 1 112 64H176M336 64H400A48 48 0 0 1 448 112V176M448 336V400A48 48 0 0 1 400 448H336M176 448H112A48 48 0 0 1 64 400V336') + '<circle cx="256" cy="206" r="62"/><path d="M256 286C326 286 368 322 368 366C368 380 358 388 344 388H168C154 388 144 380 144 366C144 322 186 286 256 286z"/>',
    'depth': '<circle cx="256" cy="256" r="206" fill="none" stroke="#000" stroke-width="32"/>' + '<path d="M352 128C300 118 268 150 258 206L254 228H212V262H248L228 372C222 404 208 414 184 408L176 440C226 452 258 430 268 376L289 262H336V228H295L299 206C305 170 318 156 346 162z"/>',
    'sos': ''.join(f'<path transform="translate({x} 0)" fill="none" stroke="#000" stroke-width="38" stroke-linecap="round" d="M138 196C130 172 108 160 84 162C52 165 34 188 40 214C52 258 136 246 144 298C150 330 122 352 88 352C60 352 38 338 32 312"/>' for x in (0, 336)) + '<ellipse cx="256" cy="257" rx="62" ry="94" fill="none" stroke="#000" stroke-width="38"/>',
    'radar': ''.join(line(arc(256, 300, r, -52, 52)) for r in (230, 150)) + '<circle cx="256" cy="300" r="58"/>',
    'trade': line('M60 176H420M332 88L420 176L332 264') + line('M452 336H92M180 248L92 336L180 424'),
}
# What a Live Photo can do: rings around a moment, and its three ways to play. A line through the first one takes a gap with it.
def rings(): return '<circle cx="256" cy="256" r="50"/><circle cx="256" cy="256" r="118" fill="none" stroke="#000" stroke-width="32"/>' + ''.join(f'<circle cx="{256 + 206 * math.sin(math.radians(i * 10)):.1f}" cy="{256 - 206 * math.cos(math.radians(i * 10)):.1f}" r="11.500"/>' for i in range(36))
DRAWN |= {
    'live': rings(),
    'live-off': '<mask id="cut" maskUnits="userSpaceOnUse" x="0" y="0" width="512" height="512"><rect width="512" height="512" fill="white"/><path d="M86 62L470 446" stroke="black" stroke-width="44"/></mask><g mask="url(#cut)">' + rings() + '</g>' + line('M64 64L448 448'),
    'loop': line('M256 256C214 196 176 158 128 158A98 98 0 0 0 128 354C176 354 214 316 256 256C298 196 336 158 384 158A98 98 0 0 1 384 354C336 354 298 316 256 256z'),
    'bounce': line('M72 256H440M168 160L72 256L168 352M344 160L440 256L344 352'),
    'exposure': line(arc(256, 256, 206, -62, 74)) + line(arc(256, 256, 206, 118, 232)) + line(arc(256, 256, 124, 20, 172)) + line(arc(256, 256, 124, 214, 318)) + '<circle cx="256" cy="256" r="48"/>',
    'sticker': line('M288 448H160A96 96 0 0 1 64 352V160A96 96 0 0 1 160 64H352A96 96 0 0 1 448 160V288') + line('M288 448C288 448 288 404 288 372A84 84 0 0 1 372 288H448C448 330 330 448 288 448z'),
}
MARKS = [('chevron-back', 0, 56), ('chevron-forward', 0, 56), ('volume-high', 0, 40), ('volume-mute', 0, 40), ('add', 0, 52), ('close', 0, 52), ('checkmark', 0, 56), ('search', 0, 44), ('arrow-up', 0, 60), ('call', 0, 32),
         ('call', 135, 32), ('mic', 0, 40), ('mic-off', 0, 40), ('location', 0, 32), ('navigate', 0, 32), ('sync', 0, 40), ('trash-outline', 0, 36), ('moon', 0, 32), ('notifications', 0, 32), ('refresh', 0, 44),
         ('skull', 0, 32), ('home', 0, 32), ('share-outline', 0, 36), ('create-outline', 0, 36), ('time', 0, 32), ('person', 0, 32), ('arrow-forward', 135, 56), ('arrow-forward', -45, 56), ('list', 0, 44), ('arrow-forward', 0, 52),
         ('lock-closed', 0, 32), ('camera', 0, 32), ('people', 0, 32), ('sunny', 0, 40), ('cloudy', 0, 32), ('water', 0, 32), ('thermometer', 0, 32), ('umbrella', 0, 32), ('calendar-outline', 0, 36), ('contrast', 0, 32), ('videocam', 0, 32), ('videocam-off', 0, 32), ('chatbubble', 0, 32),
         ('pin', 0, 32), ('more', 0, 32), ('text', 0, 32), ('checkmark-circle-outline', 0, 36), ('ellipse-outline', 0, 28), ('checkmark-circle', 0, 32), ('remove', 0, 72), ('images', 0, 32), ('apps', 0, 32), ('undo', 0, 40),
         ('backspace-outline', 0, 34), ('time-outline', 0, 34),
         ('play', 0, 32), ('pause', 0, 32), ('play-forward', 0, 32), ('play-back', 0, 32), ('star', 0, 32), ('star-outline', 0, 32), ('shuffle', 0, 40), ('repeat', 0, 40), ('musical-note', 0, 32), ('albums', 0, 32), ('volume-off', 0, 32),
         ('flashlight', 0, 32), ('flash', 0, 32), ('airplane', 0, 32), ('wifi', 0, 54), ('bluetooth', 0, 38), ('cellular', 0, 32), ('airdrop', 0, 34), ('rotation', 0, 36), ('calculator', 0, 32), ('timer', 0, 38), ('stopwatch', 0, 32), ('alarm', 0, 32),
         ('globe-outline', 0, 32), ('heart', 0, 32), ('heart-outline', 0, 36), ('options', 0, 40), ('cut', 0, 36), ('grid', 0, 32), ('lock-open', 0, 32), ('stop', 0, 32), ('folder', 0, 32), ('information-circle-outline', 0, 34), ('copy-outline', 0, 36), ('happy-outline', 0, 34),
         ('flame', 0, 32), ('walk', 0, 32), ('trophy', 0, 32), ('steps', 0, 32), ('compass-outline', 0, 34), ('mail', 0, 32), ('color-palette', 0, 32), ('expand', 0, 42), ('contract', 0, 42), ('cloud-download-outline', 0, 36), ('sparkles', 0, 32), ('person-add', 0, 32),
         ('speedometer', 0, 32), ('power', 0, 44), ('crop', 0, 40), ('color-wand', 0, 32), ('barbell', 0, 32), ('notifications-off', 0, 32), ('phone-portrait-outline', 0, 34), ('image', 0, 32), ('game-controller', 0, 32), ('today', 0, 32), ('rocket', 0, 32), ('layers', 0, 32),
         ('keypad', 0, 32), ('record', 0, 34), ('eye', 0, 32), ('eye-off', 0, 32), ('pencil', 0, 32), ('document-text', 0, 32), ('hourglass', 0, 32), ('bed', 0, 32), ('redo', 0, 40), ('chevron-down', 0, 56), ('chevron-up', 0, 56), ('download-outline', 0, 38),
         ('waveform', 0, 34), ('battery', 0, 30), ('low-power', 0, 30), ('dark-mode', 0, 34), ('text-size', 0, 32), ('link', 0, 40), ('key', 0, 32), ('book', 0, 32), ('cart', 0, 32), ('tv', 0, 32), ('brush', 0, 32), ('film', 0, 32), ('person-circle', 0, 32), ('camera-reverse', 0, 32),
         ('map', 0, 32), ('split', 0, 32), ('settings-sharp', 0, 32), ('shield-checkmark', 0, 32), ('filter', 0, 42), ('swap-vertical', 0, 42), ('hide-list', 0, 40), ('jump', 0, 42), ('sword', 0, 32), ('pickaxe', 0, 32), ('gift', 0, 32), ('newspaper', 0, 32), ('briefcase', 0, 32),
         ('orb', 0, 32), ('flash-off', 0, 32), ('stand', 0, 32), ('aa', 0, 32), ('quote', 0, 32), ('back-10', 0, 34), ('forward-10', 0, 34),
         ('paw', 0, 32), ('fast-food', 0, 32), ('football', 0, 32), ('car', 0, 32), ('bulb', 0, 32), ('flag', 0, 32),
         ('plane', 0, 34), ('comment', 0, 34), ('ask', 0, 32), ('siri-ring', 0, 32), ('look-up', 0, 32),
         ('swap-horizontal', 0, 40), ('card', 0, 32), ('cube', 0, 32), ('warning', 0, 32), ('medkit', 0, 32), ('ear', 0, 32), ('recording', 0, 32), ('aperture', 0, 32), ('flask', 0, 32), ('leaf', 0, 32), ('locate', 0, 32), ('musical-notes', 0, 32), ('receipt', 0, 32), ('fish', 0, 32), ('bag', 0, 32),
         ('pulse', 0, 36), ('stats-chart', 0, 32), ('wallet', 0, 32), ('exit', 0, 32), ('hand-left', 0, 32), ('storefront', 0, 32), ('egg', 0, 32), ('scan', 0, 36), ('radio', 0, 32), ('boat', 0, 32), ('play-circle', 0, 32), ('bonfire', 0, 32), ('construct', 0, 32), ('checkbox', 0, 32), ('cash', 0, 32),
         ('chest', 0, 32), ('heard', 0, 32), ('slow', 0, 32), ('pano', 0, 34), ('portrait', 0, 36), ('depth', 0, 32), ('sos', 0, 32), ('radar', 0, 36), ('trade', 0, 44),
         ('live', 0, 32), ('live-off', 0, 32), ('loop', 0, 40), ('bounce', 0, 40), ('exposure', 0, 34), ('sticker', 0, 36), ('eight-ball', 0, 0), ('pawn', 0, 0), ('four', 0, 0), ('binoculars', 0, 32)]

def cloud(x, y, size, top='#ffffff', bottom='#d9e6f4', id='c'):
    return fade(id, (0, top), (1, bottom)), f'<g transform="translate({x} {y}) scale({size / 60})"><path fill="url(#{id})" d="M14 38a13 13 0 0 1-.9-25.970A18 18 0 0 1 47.500 9.500 14.500 14.500 0 0 1 47 38z"/></g>'
SUN = fade('s', (0, '#ffe25a'), (1, '#ffb91a'))
def sun(x, y, r, rays=True):
    beams = ''.join(f'<rect x="{x - 2.6}" y="{y - r * 1.72}" width="5.2" height="{r * .4}" rx="2.6" transform="rotate({i * 45} {x} {y})"/>' for i in range(8)) if rays else ''
    return f'<g fill="url(#s)"><circle cx="{x}" cy="{y}" r="{r}"/>{beams}</g>'
MOON = fade('m', (0, '#fdf4d2'), (1, '#e6d49a'))
def moon(x, y, r): return f'<path fill="url(#m)" d="M{x + r * .2} {y - r}A{r} {r} 0 1 0 {x + r} {y + r * .25}A{r * .82} {r * .82} 0 0 1 {x + r * .2} {y - r}z"/>'
def star(x, y, r): return f'<path fill="#fff" d="M{x} {y - r}Q{x} {y} {x + r} {y}Q{x} {y} {x} {y + r}Q{x} {y} {x - r} {y}Q{x} {y} {x} {y - r}z"/>'
def fall(color, xs, y, long): return ''.join(f'<rect x="{x}" y="{y + (i % 2) * 5}" width="5" height="{long}" rx="2.500" fill="{color}" transform="rotate(18 {x} {y})"/>' for i, x in enumerate(xs))
FULL, GRAY = cloud(12, 25, 78), cloud(12, 12, 78, '#f2f5f9', '#b9c5d3')
SMALL = cloud(20, 38, 72)
DARK = cloud(12, 10, 78, '#c9d1dc', '#8d9aaa')
FLAKE = lambda x, y: f'<g stroke="#fff" stroke-width="3.4" stroke-linecap="round" transform="translate({x} {y})">' + ''.join(f'<path d="M0 -7V7" transform="rotate({i * 60})"/>' for i in range(3)) + '</g>'
SKIES = {
    'sun': (SUN, sun(50, 50, 21)), 'moon': (MOON, moon(47, 52, 27) + star(75, 26, 9) + star(86, 46, 6)),
    'cloud': (FULL[0], FULL[1]), 'cloud_sun': (SUN + SMALL[0], sun(38, 37, 16) + SMALL[1]), 'cloud_moon': (MOON + SMALL[0], moon(36, 36, 21) + SMALL[1]),
    'rain': (GRAY[0], GRAY[1] + fall('#5ac8fa', (30, 46, 62, 76), 66, 17)), 'thunder': (DARK[0], DARK[1] + '<path fill="#ffd60a" d="M53 54L36 78h12l-5 18 21-27H51l8-15z"/>'),
    'snow': (GRAY[0], GRAY[1] + FLAKE(30, 74) + FLAKE(50, 84) + FLAKE(71, 74)),
    'sunrise': (SUN, '<clipPath id="h"><path d="M0 0H100V66H0z"/></clipPath><g clip-path="url(#h)">' + sun(50, 66, 21) + '</g><rect x="10" y="71" width="80" height="6" rx="3" fill="#fff"/><path d="M50 98V84M41 91l9-8 9 8" transform="translate(0 -1)" stroke="#fff" stroke-width="5" fill="none" stroke-linecap="round" stroke-linejoin="round"/>'),
    'sunset': (SUN, '<clipPath id="h"><path d="M0 0H100V66H0z"/></clipPath><g clip-path="url(#h)">' + sun(50, 66, 21) + '</g><rect x="10" y="71" width="80" height="6" rx="3" fill="#fff"/><path d="M50 83V97M41 90l9 8 9-8" stroke="#fff" stroke-width="5" fill="none" stroke-linecap="round" stroke-linejoin="round"/>'),
}

def own(id, text):
    """Names inside of a shape count for the whole page."""
    return re.sub(r'id="(\w+)"', rf'id="\1{id}"', re.sub(r'url\(#(\w+)\)', rf'url(#\1{id})', text))
def svg(x, y, size, defs, body, id): return own(id, f'<svg x="0" style="left:{x}px;top:{y}px" width="{size}" height="{size}" viewBox="0 0 100 100"><defs>{defs}</defs>{body}</svg>')

BIG = 768
def cells(all, down=5):
    """Each shape on its own, on nothing, as numbers from 0 to 255. What Chrome can draw at once has an end, so it's a few sheets."""
    across, half, made = 8, BIG // 2, []
    for k in range(0, len(all), across * down):
        some = all[k:k + across * down]
        sheet = shoot(''.join(svg(i % across * half, i // across * half, half, defs, body, f'a{k + i}') for i, (defs, body) in enumerate(some)), across * half, -(-len(some) // across) * half, 2)
        made += [np.asarray(sheet.crop((x, y, x + BIG, y + BIG))) for x, y in ((i % across * BIG, i // across * BIG) for i in range(len(some)))]
    return made
def plainly(app): back, layers = APPS[app]; return ([back] if back else []) + [(how.defs, how.body) for how in layers]

def looks(app):
    """What an app is made of: its background and layers, the same in the dark with the colors of each layer, and as white glass."""
    back, layers = APPS[app]; dark = EVENING.get(app); mono = CLEAR.get(app, 1); night, over, colors = NIGHT, layers, None
    if isinstance(dark, list) or dark == 'dawn' or dark and isinstance(dark[0], str): colors = dark
    elif dark:
        night = dark[0]
        if dark[1] and isinstance(dark[1][0], Layer): over = dark[1]
        else: colors = dark[1]
    colors = colors if isinstance(colors, list) else [colors] * len(over)
    return back, layers, night, over, colors, mono

def save(picture, name): Image.fromarray(np.clip(picture * 255 + .5, 0, 255).astype('uint8')).resize((256, 256), Image.LANCZOS).save(os.path.join(OUT, name + '.png'), optimize=True)
def finish(app, made, out):
    """The three pictures of one app, from its shapes."""
    global OUT; OUT = out
    back, layers, night, over, colors, mono = looks(app); made = [m.astype(float) / 255 for m in made]; take = iter(made)
    paper = next(take)[..., :3] if back else dawn(BIG); shapes = [next(take) for _ in layers]
    picture = paper
    for how, shape in zip(layers, shapes): picture = glass(picture, shape, how, app == 'photos')
    save(picture, app)
    picture = next(take)[..., :3]; shapes_ = [next(take) for _ in over] if over is not layers else shapes
    for how, shape, tint in zip(over, shapes_, colors): picture = glass(picture, paint(shape, tint) if tint else shape, how, app == 'photos', True)
    save(picture, app + '_dark')
    if isinstance(mono, str) and mono[0] == '<': light = next(take)[..., 3]
    else:
        light = np.zeros((BIG, BIG)); add = isinstance(mono, str); much = [float(mono)] * len(layers) if not isinstance(mono, list) else mono
        for shape, bright in zip(shapes, much):
            if bright is None: continue
            a = shape[..., 3]; solid = np.clip(a / max(a.max(), .01), 0, 1)
            light = 1 - (1 - light) * (1 - solid * bright) if add else light + (bright - light) * solid
    alpha = Image.fromarray(np.clip(light * 255 + .5, 0, 255).astype('uint8')).resize((256, 256), Image.LANCZOS)
    Image.merge('LA', (Image.new('L', (256, 256), 255), alpha)).save(os.path.join(OUT, app + '_mono.png'), optimize=True)

# These were there first and stay exactly as they are. Chrome's edges change a little with the size of a sheet, so they always share the same one.
FIRST = list(APPS)[:list(APPS).index('calendar')]
def apps(names=None):
    names = list(names or APPS); more, parts, made = [], {}, {app: [] for app in names}
    if any(app in FIRST for app in names):
        take = iter(cells([cell for app in FIRST for cell in plainly(app)], 99))
        for app in FIRST:
            shapes = [next(take) for _ in plainly(app)]
            if app in made: made[app] = shapes
    for app in names:
        back, layers, night, over, _, mono = looks(app); start = len(more)
        more += ([] if app in FIRST else plainly(app)) + [night] + ([(how.defs, how.body) for how in over] if over is not layers else []) + ([('', mono)] if isinstance(mono, str) and mono[0] == '<' else [])
        parts[app] = (start, len(more))
    rest = cells(more)
    for app, (start, end) in parts.items(): made[app] = made[app] + rest[start:end]
    with ProcessPoolExecutor() as pool:
        for job in [pool.submit(finish, app, made[app], OUT) for app in names]: job.result()
    print(len(names), 'apps')

CELL, ACROSS, ROOM = 128, 8, 14
# How far a symbol goes to where its weight is in the middle, if not all the way, because it'd look wrong or it's read like text.
CALM = {'list': .4, 'checkmark': .6, 'text': 0, 'aa': 0, 'text-size': .4, 'chevron-back': .5, 'chevron-forward': .5, 'chevron-up': .6, 'chevron-down': .6, 'person': .55, 'person-add': .55, 'home': .55, 'lock-closed': .55, 'lock-open': .55, 'moon': .6, 'share-outline': .6,
        'download-outline': .6, 'cloudy': .7, 'water': .6, 'pin': .5, 'play': .85, 'play-forward': .65, 'play-back': .65, 'cellular': .5, 'wifi': .65, 'heart': .7, 'heart-outline': .7, 'sparkles': .5, 'airplane': .5, 'keypad': .6, 'star': .75, 'star-outline': .75,
        'flashlight': .7, 'back-10': .5, 'forward-10': .5, 'trophy': .7, 'filter': .7}
def heart_of(a):
    """The middle of the weight of a shape: of the shape a rubber band around it would have."""
    ys, xs = np.nonzero(a > .5); points = sorted({(int(f(xs[ys == y])), int(y)) for y in np.unique(ys) for f in (np.min, np.max)}); hull = []
    for way in (points, points[::-1]):
        start = len(hull)
        for p in way:
            while len(hull) - start > 1 and (hull[-1][0] - hull[-2][0]) * (p[1] - hull[-2][1]) <= (hull[-1][1] - hull[-2][1]) * (p[0] - hull[-2][0]): hull.pop()
            hull.append(p)
        hull.pop()
    x, y = np.array(hull, float).T; x1, y1 = np.roll(x, -1), np.roll(y, -1); cross = x * y1 - x1 * y
    return ((x + x1) * cross).sum() / cross.sum() / 3 + .5, ((y + y1) * cross).sum() / cross.sum() / 3 + .5
def middle(name, a, scale):
    """How far to move a symbol so it looks centered in a round button, in pixels of the sheet. It stays 5 away from the edge of its cell."""
    n = a.shape[0]; x, y = heart_of(a); much = CALM.get(name, 1); ys, xs = np.nonzero(a > .1); edge = 5 * scale
    dx = min(max((n / 2 - x) * much, min(edge - xs.min(), 0)), max(n - edge - 1 - xs.max(), 0)); dy = min(max((n / 2 - y) * much, min(edge - ys.min(), 0)), max(n - edge - 1 - ys.max(), 0))
    return tuple(0 if abs(d) < .3 * scale else round(float(d) / scale, 2) for d in (dx, dy))

def marks(moves=None):
    body = ''
    for i, (name, turn, stroke) in enumerate(MARKS):
        size = 440 if turn == 135 and name == 'call' else 512    # lies on its side, where it's wider
        dx, dy = moves[i] if moves else (0, 0)
        body += f'<svg style="left:{i % ACROSS * CELL + ROOM + dx}px;top:{i // ACROSS * CELL + ROOM + dy}px;overflow:visible" width="{CELL - 2 * ROOM}" height="{CELL - 2 * ROOM}" viewBox="0 0 512 512">{ion(name, (512 - size) / 2, (512 - size) / 2, size, "#fff", stroke, turn)}</svg>'
    return body
def symbols():
    all = len(MARKS) + len(SKIES); rows = -(-all // ACROSS); scale = 4
    first = np.asarray(shoot(marks(), CELL * ACROSS, CELL * rows, scale))[..., 3] / 255; n = CELL * scale
    moves = [middle(name, first[i // ACROSS * n:(i // ACROSS + 1) * n, i % ACROSS * n:(i % ACROSS + 1) * n], scale) for i, (name, _, _) in enumerate(MARKS)]
    sheet = shoot(marks(moves), CELL * ACROSS, CELL * rows, 1)
    # The weather keeps the place it was drawn at first, so not one pixel of it changes, and then goes behind the marks.
    where = lambda i: (i % ACROSS * CELL, i // ACROSS * CELL); old = 66
    sky_ = shoot(''.join(svg(where(old + j)[0] + ROOM, where(old + j)[1] + ROOM, CELL - 2 * ROOM, *SKIES[name], f'w{j}') for j, name in enumerate(SKIES)), CELL * ACROSS, CELL * 10, 1)
    for j in range(len(SKIES)): x, y = where(old + j); sheet.paste(sky_.crop((x, y, x + CELL, y + CELL)), where(len(MARKS) + j))
    sheet.save(os.path.join(OUT, 'marks.png'), optimize=True)
    print(all, 'symbols in', rows, 'rows')
    return moves

# ---------------------------------------------------------------- the wallpapers that were there first (the others are drawn in walls/), and the sky of the weather app

def noise(image, much, seed):
    """Without it, slow changes of color show steps."""
    a = np.asarray(image.convert('RGB')).astype(float) + np.random.default_rng(seed).normal(0, much, (image.height, image.width, 1))
    return Image.fromarray(np.clip(a + .5, 0, 255).astype('uint8'))

# Calm at the top, where the clock is, on a canvas of 432 x 936.
W, H = 432, 936
def smooth(seed, count, lo=0, hi=1, long=W, soft=1.0):
    """A line that goes up and down softly, one number for each pixel."""
    rng = np.random.default_rng(seed); at = np.linspace(0, count - 1, long); points = rng.uniform(lo, hi, count + 1); i = np.minimum(at.astype(int), count - 1); f = at - i; f = f * f * (3 - 2 * f) if soft else f
    return points[i] * (1 - f) + points[i + 1] * f
def ridge(seed, y, tall, parts=((3, 1), (7, .35), (17, .1))):
    """The outline of hills, as a shape down to the lower edge."""
    line_ = y + tall * (sum(smooth(seed + k, n, -.5, .5, W // 4 + 3) * much for k, (n, much) in enumerate(parts)))
    return 'M-4 ' + str(H + 9) + ''.join(f'L{x * 4 - 4} {v:.1f}' for x, v in enumerate(line_)) + f'L{W + 9} {H + 9}z', line_
def glow_(id, color, *stops): return f'<radialGradient id="{id}">' + ''.join(f'<stop offset="{at}" stop-color="{color}" stop-opacity="{much}"/>' for at, much in stops) + '</radialGradient>'
def soft_(id, much): return f'<filter id="{id}" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="{much}"/></filter>'
def scene(defs, body, back='<rect width="432" height="936" fill="url(#sky)"/>'):
    return np.asarray(shoot(f'<svg width="{W}" height="{H}" viewBox="0 0 {W} {H}"><defs>{defs}</defs>{back}{body}</svg>', W, H, 2).resize((W, H), Image.LANCZOS)).astype(float) / 255
def over(under, top): return lay(under[..., :3], top[..., :3], top[..., 3])
def stars(seed, count, low, small=.5, large=1.3, much=.9):
    rng = np.random.default_rng(seed)
    return ''.join(f'<circle cx="{rng.uniform(0, W):.1f}" cy="{rng.uniform(0, 1) ** 1.3 * low:.1f}" r="{rng.uniform(small, large):.2f}" fill="#fff" opacity="{rng.uniform(.2, much):.2f}"/>' for _ in range(count))
def spruce(x, y, tall, color):
    """A tree of three soft tiers."""
    tiers = ''.join(f'M{x} {y - tall * top}L{x + tall * wide} {y - tall * low}Q{x} {y - tall * (low - .05)} {x - tall * wide} {y - tall * low}z' for top, low, wide in ((1, .62, .15), (.8, .36, .21), (.56, .1, .27)))
    return f'<path fill="{color}" stroke="{color}" stroke-width="{tall * .025:.1f}" stroke-linejoin="round" d="{tiers}M{x - tall * .03} {y - tall * .14}h{tall * .06}V{y + 4}h{-tall * .06}z"/>'

def aurora():
    sky = scene(fade('sky', (0, '#060a26'), (.4, '#0b2147'), (.66, '#14506a'), (.8, '#1f6f78')), stars(3, 90, 520))[..., :3]
    y, x = np.mgrid[0:H, 0:W].astype(float); light = np.zeros((H, W, 3))
    for k, (foot, sway, tall, low, high, much) in enumerate(((560, 130, 330, '#37f7a8', '#4a5bff', .85), (650, 90, 260, '#5dffd0', '#a04dff', .6), (470, 150, 250, '#2ae0a0', '#e04dd8', .42))):
        edge = foot + sway * (smooth(20 + k, 4) - .5) + 14 * np.sin(np.arange(W) / (34 + k * 9) + k); up = np.clip((edge[None] - y) / tall, -1, 3)
        rays = .55 + .45 * smooth(40 + k, 46) * smooth(60 + k, 9, .5, 1.2); fall_ = np.where(up > 0, np.exp(-up * 2.1) * (1 - np.exp(-up * 34)), 0) * rays * smooth(80 + k, 5, .35, 1.1)
        mix = np.clip(up * 1.3, 0, 1)[..., None]; light += (color(low) * (1 - mix) + color(high) * mix) * fall_[..., None] * much
    light = np.stack([blur(np.clip(light[..., i], 0, 1), 2.2) + .35 * blur(np.clip(light[..., i], 0, 1), 26) for i in range(3)], -1)
    body = ''; trees = np.random.default_rng(8)
    for i, (y0, tall, top, bottom) in enumerate(((690, 90, '#2f6f8d', '#1c4668'), (752, 80, '#204f77', '#12305a'), (826, 70, '#d5ecf7', '#4f7fae'))):
        path, line_ = ridge(100 + i * 9, y0, tall, ((3, 1), (6, .3)))
        body += f'<linearGradient id="h{i}" gradientUnits="userSpaceOnUse" x1="0" y1="{y0 - tall / 2}" x2="0" y2="{y0 + 170}"><stop offset="0" stop-color="{top}"/><stop offset="1" stop-color="{bottom}"/></linearGradient>'
        if i: body += ''.join(spruce(px, line_[int(px / 4) + 1] + 5, trees.uniform(34, 62) * (.7 + i * .35), ('', '#143a5e', '#0c2342')[i]) for px in sorted(trees.uniform(6, W - 6, 9 if i == 1 else 6)))
        body += f'<path d="{path}" fill="url(#h{i})"/>'
    return over(1 - (1 - sky) * (1 - np.clip(light, 0, 1)), scene('', body, ''))

def nether():
    defs = fade('sky', (0, '#1c0509'), (.38, '#4a0c12'), (.66, '#a32416'), (.8, '#f06a1c')) + fade('far', (0, '#7c1a18'), (1, '#a83018')) + fade('mid', (0, '#4d0f14'), (1, '#6e1a14')) + fade('near', (0, '#26070c'), (1, '#120306')) + fade('lava', (0, '#ffd45a'), (.3, '#ff8a1f'), (1, '#e23a0c')) + \
        fade('fall', (0, '#ffb340'), (1, '#ff7a1a')) + glow_('g', '#ff8a2a', (0, .8), (.4, .3), (1, 0)) + soft_('b', 9) + soft_('s', 2)
    top = lambda seed, y, tall: re.sub(r'^M-4 \S+', 'M-4 -9', ridge(seed, y, tall)[0]).replace(f'L{W + 9} {H + 9}z', f'L{W + 9} -9z')
    rng = np.random.default_rng(5); cliff, _ = ridge(230, 640, 170); defs += f'<clipPath id="rock"><path d="{cliff}"/></clipPath>'
    body = '<ellipse cx="230" cy="740" rx="380" ry="260" fill="url(#g)"/>' + f'<path d="{top(210, 118, 110)}" fill="#360a10" opacity=".85"/><path d="{top(220, 46, 90)}" fill="#1d060b"/>' + f'<path d="{cliff}" fill="url(#far)" opacity=".8"/>'
    for x, y0, wide in ((72, 560, 30), (306, 600, 20)):
        flow = f'M{x} {y0}C{x + 5} 660 {x - 5} 710 {x - 8} 850H{x + wide + 9}C{x + wide + 4} 720 {x + wide - 5} 660 {x + wide} {y0}z'
        body += f'<g clip-path="url(#rock)"><path d="{flow}" fill="#ff7a1a" opacity=".7" filter="url(#b)"/><path d="{flow}" fill="url(#fall)"/><path d="M{x + wide * .35} {y0}C{x + wide * .5} 670 {x + wide * .2} 720 {x + wide * .3} 850" fill="none" stroke="#ffe79a" stroke-width="{wide * .16:.1f}" stroke-opacity=".8"/></g>'
    body += f'<path d="{ridge(244, 772, 46)[0]}" fill="url(#mid)"/>'
    body += '<path d="M-4 800C90 788 150 806 240 797S380 790 441 800V945H-4z" fill="url(#lava)"/>' + ''.join(f'<ellipse cx="{x}" cy="{y}" rx="{r}" ry="{r * .07:.1f}" fill="#fff0a8" opacity="{o}" filter="url(#s)"/>' for x, y, r, o in ((90, 812, 80, .7), (310, 818, 100, .55), (200, 838, 90, .4), (390, 852, 70, .3)))
    body += f'<path d="{ridge(262, 872, 130)[0]}" fill="#0f0205" opacity=".5" filter="url(#b)"/><path d="{ridge(262, 878, 130)[0]}" fill="url(#near)"/>'
    body += ''.join(f'<circle cx="{rng.uniform(0, W):.1f}" cy="{rng.uniform(360, 800):.1f}" r="{rng.uniform(.8, 2.4):.1f}" fill="#ffc46a" opacity="{rng.uniform(.3, .9):.2f}"/>' for _ in range(34))
    return scene(defs, body)

def theend():
    defs = fade('sky', (0, '#07040f'), (.45, '#180d2e'), (.75, '#2b1650'), (1, '#120822')) + glow_('g', '#8a4dff', (0, .6), (.45, .2), (1, 0)) + soft_('b', 20) + fade('top', (0, '#f6f2c4'), (1, '#d9d49a')) + fade('under', (0, '#b9b080'), (.5, '#6d5f6e'), (1, '#2c1d45'))
    def island(x, y, r, o=1):
        under = f'M{x - r} {y}C{x - r * .8} {y + r * .34} {x - r * .52} {y + r * .3} {x - r * .4} {y + r * .56}S{x - r * .1} {y + r * .74} {x + r * .02} {y + r * .98}S{x + r * .3} {y + r * .56} {x + r * .48} {y + r * .48}S{x + r * .84} {y + r * .3} {x + r} {y}z'
        return f'<g opacity="{o}"><ellipse cx="{x}" cy="{y + r * .5}" rx="{r * .9:.1f}" ry="{r * .5:.1f}" fill="#8a4dff" opacity=".2" filter="url(#b)"/><path d="{under}" fill="url(#under)"/><ellipse cx="{x}" cy="{y}" rx="{r}" ry="{r * .15}" fill="url(#top)"/><path d="M{x - r} {y}A{r} {r * .15} 0 0 0 {x + r} {y}" fill="none" stroke="#fffde0" stroke-opacity=".55" stroke-width="1.4"/></g>'
    body = '<ellipse cx="216" cy="640" rx="330" ry="300" fill="url(#g)"/>' + stars(12, 120, H, .4, 1.2, .7) + island(352, 402, 34, .55) + island(78, 474, 46, .7) + island(300, 566, 70, .88) + island(150, 716, 128) + island(392, 800, 62, .92)
    return scene(defs, body)

def ocean():
    defs = fade('sky', (0, '#2aa3d8'), (.3, '#1477bd'), (.65, '#0a3f86'), (1, '#051a45')) + ''.join(f'<linearGradient id="r{i}" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="0" y2="{long}"><stop offset="0" stop-color="#d6fbff" stop-opacity="{much}"/><stop offset="1" stop-color="#8fe4ff" stop-opacity="0"/></linearGradient>' for i, (long, much) in enumerate(((640, .34), (760, .26), (560, .3), (700, .2)))) + soft_('b', 9) + soft_('s', 3) + fade('d0', (0, '#0d4a86'), (1, '#08306a')) + fade('d1', (0, '#08315f'), (1, '#041a42')) + fade('d2', (0, '#04203f'), (1, '#020e26'))
    body = '<g filter="url(#b)">' + ''.join(f'<path fill="url(#r{i})" d="M{a} -20L{b} -20L{c} 800L{d} 800z"/>' for i, (a, b, c, d) in enumerate(((60, 112, 60, -110), (170, 205, 250, 130), (262, 330, 470, 320), (380, 404, 640, 540)))) + '</g>'
    kelp = np.random.default_rng(31)
    def weed(x, y, tall, color, wide):
        points = [(x + math.sin(k * .9 + x) * (4 + k * 1.3), y - tall * k / 8) for k in range(9)]
        stem = f'M{points[0][0]:.1f} {points[0][1]:.1f}' + ''.join(f'S{(a[0] + b[0]) / 2 + 2:.1f} {(a[1] + b[1]) / 2:.1f} {b[0]:.1f} {b[1]:.1f}' for a, b in zip(points, points[1:]))
        leaves = ''.join(f'<ellipse cx="{px + side * wide * 2.4:.1f}" cy="{py:.1f}" rx="{wide * 2.7:.1f}" ry="{wide * .9:.1f}" transform="rotate({-32 * side} {px:.1f} {py:.1f})"/>' for k, (px, py) in enumerate(points[1:-1]) for side in ((1, -1)[k % 2],))
        return f'<g fill="{color}"><path d="{stem}" fill="none" stroke="{color}" stroke-width="{wide}" stroke-linecap="round"/>{leaves}</g>'
    for i, (y0, tall) in enumerate(((760, 60), (822, 70), (884, 60))):
        path, line_ = ridge(300 + i * 11, y0, tall, ((3, 1), (6, .25)))
        body += ''.join(weed(px, line_[int(px / 4) + 1] + 8, kelp.uniform(90, 190), ('#0c4c80', '#07375f', '#03203c')[i], 3.4 + i) for px in ((60, 190, 214, 372), (24, 118, 330, 356, 412), (70, 262))[i]) + f'<path d="{path}" fill="url(#d{i})"/>'
    body += ''.join(f'<circle cx="{x}" cy="{y}" r="{r}" fill="#dffaff" fill-opacity=".14" stroke="#dffaff" stroke-opacity=".5" stroke-width="1"/><circle cx="{x - r * .35:.1f}" cy="{y - r * .35:.1f}" r="{r * .2:.1f}" fill="#fff" opacity=".7"/>' for x, y, r in ((300, 610, 9), (318, 570, 5.5), (292, 534, 4), (312, 488, 7), (302, 440, 3.4), (92, 560, 6), (104, 520, 3.6), (90, 470, 4.6)))
    return scene(defs, body)

def cherry():
    defs = fade('sky', (0, '#d9648f'), (.32, '#ee8fae'), (.6, '#fbc3cf'), (.78, '#ffe3dc')) + glow_('g', '#fff4e4', (0, .95), (.3, .5), (1, 0)) + fade('h0', (0, '#e9a9c4'), (1, '#d98db2')) + fade('h1', (0, '#c978a4'), (1, '#a65a92')) + fade('h2', (0, '#8d4a86'), (1, '#5a2c68')) + soft_('b', 12) + fade('leaf', (0, '#ffc9dc'), (1, '#ee86b0')) + fade('leaf2', (0, '#ff9fc2'), (1, '#cf5f98'))
    def tree(x, y, size, fill, trunk):
        puffs = ((0, -1.42, .5), (-.5, -1.2, .42), (.5, -1.22, .44), (-.86, -.98, .3), (.9, -1, .32), (0, -1.1, .46), (.26, -1.68, .32), (-.3, -1.62, .3)); ball = lambda cx, cy, r: f'M{cx - r:.1f} {cy:.1f}a{r:.1f} {r:.1f} 0 1 0 {2 * r:.1f} 0a{r:.1f} {r:.1f} 0 1 0 {-2 * r:.1f} 0z'
        return f'<path d="M{x - size * .07} {y + 6}C{x - size * .03} {y - size * .4} {x - size * .1} {y - size * .6} {x - size * .32} {y - size * .9}L{x - size * .2} {y - size * .94}C{x - size * .06} {y - size * .72} {x} {y - size * .7} {x + size * .02} {y - size * .66}C{x + size * .1} {y - size * .76} {x + size * .2} {y - size * .84} {x + size * .3} {y - size * .96}L{x + size * .4} {y - size * .88}C{x + size * .12} {y - size * .58} {x + size * .1} {y - size * .3} {x + size * .12} {y + 6}z" fill="{trunk}"/><path fill="url(#{fill})" d="' + ''.join(ball(x + dx * size, y + dy * size, r * size) for dx, dy, r in puffs) + '"/><path fill="#fff" fill-opacity=".13" d="' + ''.join(ball(x + dx * size, y + dy * size, r * size) for dx, dy, r in ((-.2, -1.52, .2), (.34, -1.5, .24), (-.62, -1.22, .2), (.12, -1.28, .16))) + '"/>'
    rng = np.random.default_rng(77); hills = [ridge(410 + i * 13, y0, tall, ((3, 1), (5, .2))) for i, (y0, tall) in enumerate(((650, 100), (742, 100), (846, 70)))]
    body = '<circle cx="118" cy="560" r="240" fill="url(#g)"/>' + f'<path d="{hills[0][0]}" fill="url(#h0)"/>' + tree(330, hills[1][1][83] + 4, 74, 'leaf', '#7d4274') + tree(62, hills[1][1][16] + 4, 48, 'leaf', '#7d4274') + f'<path d="{hills[1][0]}" fill="url(#h1)"/>' + tree(128, hills[2][1][33] + 6, 104, 'leaf2', '#4b2357') + f'<path d="{hills[2][0]}" fill="url(#h2)"/>'
    body += ''.join(f'<path d="M0 -5C4 -3 4 3 0 5C-4 3 -4 -3 0 -5z" fill="{rng.choice(["#fff0f4", "#ffd3e0", "#ff9dbf"])}" opacity="{rng.uniform(.55, .95):.2f}" transform="translate({rng.uniform(0, W):.0f} {rng.uniform(330, 920):.0f}) rotate({rng.uniform(0, 180):.0f}) scale({rng.uniform(.6, 1.5):.2f})"/>' for _ in range(34))
    return scene(defs, body)

def deepdark():
    base = scene(fade('sky', (0, '#020b11'), (.5, '#05202a'), (1, '#010a10')), '')[..., :3]; rng = np.random.default_rng(15); body = ''
    for x, y, r, turns, start, way, thick in ((318, 520, 74, 1.7, 1.1, 1, 6), (104, 700, 104, 1.9, -.5, -1, 7.5), (352, 846, 66, 1.6, 2.4, 1, 5.5), (56, 452, 40, 1.4, .4, -1, 4), (236, 640, 24, 1.3, 2, 1, 3), (224, 884, 30, 1.4, -2, -1, 3.4)):
        # From the middle of the curl outward, getting straighter, thin at both ends.
        k = np.linspace(0, 1, 90); far = r * (.06 + .94 * k ** 1.25) * (1 + np.clip(k - .72, 0, 1) ** 1.6 * 6); turn = start + way * turns * 2 * math.pi * (1 - (1 - k) ** 1.35); px, py = x + far * np.cos(turn), y + far * np.sin(turn)
        gx, gy = np.gradient(px), np.gradient(py); long = np.hypot(gx, gy) + 1e-6; wide = thick / 2 * np.sin(np.pi * np.clip(k * .93 + .07, 0, 1)) ** .8; sides = [(px + s * gy / long * wide, py - s * gx / long * wide) for s in (1, -1)]
        body += '<path stroke="none" d="M' + 'L'.join(f'{a:.1f} {b:.1f}' for a, b in list(zip(*sides[0])) + list(zip(*sides[1]))[::-1]) + f'z"/><circle stroke="none" cx="{px[0]:.1f}" cy="{py[0]:.1f}" r="{thick * .62:.1f}"/>'
    lines = scene('<linearGradient id="c" gradientUnits="userSpaceOnUse" x1="0" y1="330" x2="432" y2="936"><stop offset="0" stop-color="#1fd6d0"/><stop offset=".5" stop-color="#16b6c4"/><stop offset="1" stop-color="#2ff0c8"/></linearGradient>', f'<g fill="url(#c)">{body}</g>' + ''.join(f'<circle cx="{rng.uniform(0, W):.0f}" cy="{rng.uniform(40, H) ** 1:.0f}" r="{rng.uniform(.7, 2.6):.1f}" fill="#4ff5e2" opacity="{rng.uniform(.15, .8):.2f}"/>' for _ in range(90)), '')
    light = lines[..., :3] * lines[..., 3:]; fade_ = np.clip((np.arange(H) - 230) / 170, .16, 1)[:, None, None]; light = light * fade_
    shine = np.stack([blur(light[..., i], 8) * .8 + blur(light[..., i], 34) * 1.3 for i in range(3)], -1)
    return 1 - (1 - base) * (1 - np.clip(shine, 0, 1)) * (1 - light * .72)

def desert():
    defs = fade('sky', (0, '#3a2a6c'), (.25, '#8a3f86'), (.45, '#e2647a'), (.6, '#ffa868'), (.7, '#ffd79a')) + glow_('g', '#fff0c4', (0, 1), (.2, .6), (1, 0)) + soft_('b', 10)
    dunes = (('M-9 640C80 590 150 600 226 640S380 660 441 616V945H-9z', '#e88a5c', '#c75f58'), ('M-9 700C70 720 170 640 262 668S380 740 441 716V945H-9z', '#d9704f', '#a04458'), ('M-9 800C100 720 200 730 280 782S400 830 441 800V945H-9z', '#b34f4e', '#6f2c52'), ('M-9 880C90 900 220 810 330 842S410 880 441 872V945H-9z', '#71304f', '#38183f'))
    shades = ('M226 640C170 660 190 690 120 720S40 780 20 945H441V616C380 660 302 680 226 640z', 'M262 668C200 700 240 740 170 780S120 860 110 945H441V716C380 740 340 692 262 668z', 'M280 782C220 800 250 850 190 880S180 930 170 945H441V800C400 830 330 812 280 782z', '')
    body = '<circle cx="132" cy="596" r="260" fill="url(#g)"/><circle cx="132" cy="590" r="44" fill="#fff6da"/>'
    for i, ((path, a, b), shade) in enumerate(zip(dunes, shades)):
        defs += fade(f'd{i}', (0, a), (1, b)) + f'<clipPath id="k{i}"><path d="{path}"/></clipPath>'
        body += f'<path d="{path}" fill="url(#d{i})"/>' + (f'<g clip-path="url(#k{i})"><path d="{shade}" fill="#3a1650" opacity=".2"/></g>' if shade else '')
    return scene(defs, body)

def mountains():
    defs = fade('sky', (0, '#2d5fa8'), (.3, '#6fa3d8'), (.5, '#c6d9ec'), (.6, '#ffe6d2')) + glow_('g', '#fff3df', (0, 1), (.35, .5), (1, 0)) + soft_('b', 18); body = '<circle cx="300" cy="545" r="230" fill="url(#g)"/>'
    for i, (y0, tall, a, b) in enumerate(((520, 150, '#a9c4e2', '#d8e4f0'), (590, 170, '#7fa5d0', '#b4cde4'), (668, 170, '#5283ba', '#86aed3'), (752, 150, '#2f619d', '#5488ba'), (840, 130, '#17406f', '#235486'), (900, 70, '#0b2748', '#0a2240'))):
        path = ridge(500 + i * 17, y0, tall, ((4, 1), (9, .42), (23, .13), (50, .05)))[0]
        body += f'<linearGradient id="m{i}" gradientUnits="userSpaceOnUse" x1="0" y1="{y0 - tall / 2}" x2="0" y2="{y0 + 130}"><stop offset="0" stop-color="{a}"/><stop offset="1" stop-color="{b}"/></linearGradient><path d="{path}" fill="url(#m{i})"/>'
    return scene(defs, body)

def bands(back, ribbons, dim=1.0):
    """Ribbons of glass on some colors: what's behind them bends at their edges, and their edges catch light."""
    y, x = np.mgrid[0:H * 2, 0:W * 2] / 2.0; picture = back
    for (x0, y0, turn, wide, bend, long, shift), tint, much in ribbons:
        a = math.radians(turn); u, v = (x - x0) * math.cos(a) + (y - y0) * math.sin(a), -(x - x0) * math.sin(a) + (y - y0) * math.cos(a)
        width = wide * (1 + .28 * np.sin(u / long * 1.3 + shift * 2)); d = (v - bend * np.sin(u / long + shift)) / width; inner = np.clip((1 - np.abs(d)) * width / 1.2, 0, 1); hill = np.clip(np.abs(d), 0, 1)
        push = (hill ** 5) * np.sign(d) * -34; px, py = -math.sin(a) * push, math.cos(a) * push
        bent = picture[np.clip((y + py) * 2, 0, H * 2 - 1).astype(int), np.clip((x + px) * 2, 0, W * 2 - 1).astype(int)]
        shade = .5 + .5 * np.sin(u / long * .8 + shift); body = lay(bent, np.broadcast_to(color(tint), bent.shape), np.clip(much * (.55 + .45 * shade) * (.75 + .25 * d), 0, 1))
        rim = np.exp(-((1 - hill) * width / 2.6) ** 2) * (.25 + .75 * np.clip(-d, 0, 1)) * (.4 + .6 * shade) + .3 * np.exp(-((1 - hill) * width / 13) ** 2) * np.clip(-d, 0, 1)
        below = np.exp(-np.clip((d - 1) * width / 26, 0, 9)) * (d > 1) * .2; picture = picture * (1 - below[..., None]); picture = lay(picture, np.clip(body + rim[..., None] * .62 * dim, 0, 1), inner)
    return picture
def mesh(*spots, back):
    """Colors that melt into each other."""
    y, x = np.mgrid[0:H * 2, 0:W * 2] / 2.0; total = np.full((H * 2, W * 2, 1), .06); out = total * color(back)
    for px, py, r, c in spots:
        w = np.exp(-(((x - px) ** 2 + (y - py) ** 2) / r ** 2))[..., None]; out = out + w * color(c); total = total + w
    return out / total
def half(a): return np.asarray(Image.fromarray(np.clip(a * 255 + .5, 0, 255).astype('uint8')).resize((W, H), Image.LANCZOS)).astype(float) / 255
def glass_ribbons():
    back = mesh((60, 60, 260, '#0b3fa8'), (400, 180, 260, '#1f7df0'), (80, 470, 240, '#2f9dff'), (400, 620, 260, '#0a49c4'), (120, 900, 280, '#052a80'), (330, 930, 200, '#38c6ff'), back='#0b4fc0')
    return half(bands(back, (((216, 700, -52, 150, 60, 190, .6), '#1c6ff0', .3), ((250, 560, -46, 92, 70, 170, 1.7), '#7cc8ff', .34), ((180, 760, -58, 78, 80, 200, 2.9), '#0d3fb8', .4), ((300, 800, -40, 56, 60, 150, .2), '#b9ecff', .36))))
def midnight():
    y, x = np.mgrid[0:H * 2, 0:W * 2] / 2.0; out = np.broadcast_to(lay(color('#08080c'), color('#040406'), (y / H)), (H * 2, W * 2, 3)).copy()
    for px, py, r, one, two, much in ((520, 640, 420, '#6a5bff', '#ff4d9d', .9), (-120, 860, 440, '#ff7a3d', '#b13dff', .85), (430, 1060, 380, '#2fd0ff', '#4a5bff', .9)):
        d = r - np.hypot(x - px, y - py); inside_ = np.clip(d / 1.2, 0, 1); turn = np.arctan2(y - py, x - px); mix = np.clip((y - 380) / 520, 0, 1)
        tone = lay(color(one), color(two), mix); lit = np.clip(np.cos(turn - math.atan2(H * .52 - py, W * .5 - px)), 0, 1) ** 2.2
        edge = (np.exp(-(d / 2.0) ** 2) * .95 + np.exp(-np.clip(d, 0, None) / 16) * .5 + np.exp(-np.clip(d, 0, None) / 70) * .2) * lit * much
        halo = np.exp(-np.clip(-d, 0, None) / 34) * lit * .12 * much * (d < 0)
        out = lay(out, np.broadcast_to(color('#07070b'), out.shape), inside_ * .94); out = 1 - (1 - out) * (1 - np.clip(tone * (edge * inside_ + halo)[..., None], 0, 1))
    return half(out)
def prism():
    back = mesh((40, 90, 230, '#7f8cff'), (400, 60, 240, '#b07cff'), (430, 360, 220, '#ff93c0'), (30, 420, 220, '#74c8ff'), (220, 610, 200, '#ffd9b8'), (430, 720, 230, '#ffb27a'), (40, 800, 240, '#8cf0d8'), (260, 930, 220, '#c9b4ff'), back='#e6ddff')
    return half(bands(back, (((216, 640, 34, 120, 30, 260, .4), '#ffffff', .3), ((216, 820, 34, 60, 30, 260, .9), '#ffffff', .34), ((250, 470, 34, 34, 30, 260, 1.5), '#ffffff', .36)), .8))

WALLS = {'aurora': aurora, 'nether': nether, 'theend': theend, 'ocean': ocean, 'cherry': cherry, 'deepdark': deepdark, 'desert': desert, 'mountains': mountains, 'glass': glass_ribbons, 'midnight': midnight, 'prism': prism}
def walls(names=None):
    sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), 'walls')); from walls import put
    for i, (name, draw) in enumerate(WALLS.items(), 1):
        if names and name not in names: continue
        picture = draw()
        if not isinstance(picture, Image.Image): picture = noise(Image.fromarray(np.clip(picture[..., :3] * 255 + .5, 0, 255).astype('uint8')), .55, i)
        put(picture, name, os.path.join(OUT, 'wall'))

def siri():
    """A ball of glass with ribbons of light in it, on nothing."""
    n = 1024; y, x = (np.mgrid[0:n, 0:n] + .5) / n * 2 - 1; x, y = x / .84, y / .84; r = np.hypot(x, y); z = np.sqrt(np.clip(1 - r * r, 0, 1)); light = np.zeros((n, n, 3))
    # Looking through a ball, what's in the middle looks larger.
    lens = 1 / (1 + .45 * z); u, v = x * lens * 1.45, y * lens * 1.45
    for turn, wave_, tall, shift, wide, one, two, much in ((-24, 2.6, .30, .3, .15, '#2f7bff', '#8d5bff', 1), (20, 2.3, .34, 2.1, .13, '#ff4fa3', '#a45bff', .95), (62, 2.0, .26, 4.0, .12, '#2fe0ee', '#3f8cff', .95), (-66, 2.8, .22, 1.2, .09, '#ff86c8', '#ffd0e8', .7), (4, 3.2, .16, 5.2, .06, '#d8f4ff', '#ffffff', .75)):
        a = math.radians(turn); p, q = u * math.cos(a) + v * math.sin(a), -u * math.sin(a) + v * math.cos(a); d = q - tall * np.sin(p * wave_ + shift); w = wide * (.55 + .6 * np.cos(p * 1.2) ** 2)
        band = np.where(d > 0, np.exp(-(d / (w * .45)) ** 2), np.exp(-(np.abs(d) / (w * 1.5)) ** 1.5)); light += lay(color(one), color(two), np.clip(p * .6 + .5, 0, 1)) * (band * much * np.clip(1.15 - r * .62, 0, 1))[..., None]
    light = 1 - np.exp(-light * 1.25); inside_ = np.clip((1 - r) * n * .42 / 1.5, 0, 1); down_ = np.clip(y * .5 + .5, 0, 1); dim = lay(np.broadcast_to(color('#5a7dff'), (n, n, 3)), np.broadcast_to(color('#b77cff'), (n, n, 3)), down_)
    rim = np.exp(-((1 - r) / .035) ** 2) * (.45 + .55 * np.clip(-(x * .5 + y * .8) / np.maximum(r, .01), -1, 1) ** 2); spark = np.exp(-(((x + .34) / .26) ** 2 + ((y + .62) / .1) ** 2)) * .5
    much = light.max(-1); own_ = lay(dim * (.72 + .28 * r[..., None]), np.clip(light / np.maximum(much, .02)[..., None], 0, 1), np.clip(much * 1.1, 0, 1)); own_ = 1 - (1 - own_) * (1 - light * .25); own_ = 1 - (1 - own_) * (1 - np.clip(rim + spark, 0, 1)[..., None] * .85); alpha = np.clip(.26 + .5 * r ** 5 + light.max(-1) * .85 + rim * .5 + spark, 0, 1) * inside_
    glow = np.exp(-np.clip(r - 1, 0, None) / .055) * .42 * np.clip((1.19 - r) / .12, 0, 1) * (1 - inside_); tone = lay(color('#58b8ff'), color('#c77bff'), np.clip(x * .5 + .5, 0, 1)); total = alpha + glow * (1 - alpha)
    colors = (own_ * alpha[..., None] + tone * (glow * (1 - alpha))[..., None]) / np.maximum(total, 1e-4)[..., None]
    flat = np.dstack([colors * total[..., None], total]); small = np.stack([np.asarray(Image.fromarray(flat[..., i].astype('float32')).resize((512, 512), Image.LANCZOS)) for i in range(4)], -1)
    small[..., :3] /= np.maximum(small[..., 3:], 1e-4); Image.fromarray(np.clip(small * 255 + .5, 0, 255).astype('uint8')).save(os.path.join(OUT, 'siri.png'), optimize=True)

def sky():
    """A soft cloud, a glow, and the full moon, white so the phone can color them."""
    puffs = ''.join(f'<ellipse cx="{x}" cy="{y}" rx="{r}" ry="{r * .74}"/>' for x, y, r in ((70, 92, 40), (118, 70, 48), (166, 84, 44), (98, 104, 46), (146, 104, 48), (190, 104, 28), (46, 106, 26)))
    cloud = shoot(f'<svg width="240" height="160" viewBox="0 0 240 160"><filter id="b" x="-30%" y="-30%" width="160%" height="160%"><feGaussianBlur stdDeviation="9"/></filter><g fill="#fff" filter="url(#b)">{puffs}</g></svg>', 240, 160)
    white(cloud).save(os.path.join(OUT, 'cloud.png'), optimize=True)
    n = 128; y, x = np.mgrid[0:n, 0:n]; r = np.hypot(x - n / 2 + .5, y - n / 2 + .5) / (n / 2)
    alpha = np.clip(1 - r, 0, 1) ** 2.2
    glow = np.full((n, n, 4), 255, 'uint8'); glow[..., 3] = (alpha * 255 + .5).astype('uint8')
    Image.fromarray(glow).save(os.path.join(OUT, 'glow.png'), optimize=True)
    spots = ''.join(f'<circle cx="{x}" cy="{y}" r="{r}" opacity="{o}"/>' for x, y, r, o in ((36, 34, 15, .5), (56, 26, 11, .42), (62, 46, 9, .35), (30, 56, 9, .4), (45, 66, 6, .3), (70, 66, 7, .28), (52, 82, 5, .25), (74, 36, 5, .3), (24, 42, 5, .3)))
    moon = shoot(f'<svg width="192" height="192" viewBox="0 0 100 100"><defs><radialGradient id="m" cx=".42" cy=".38" r=".7"><stop offset="0" stop-color="#ffffff"/><stop offset=".7" stop-color="#e4e4ea"/><stop offset="1" stop-color="#b9b9c4"/></radialGradient><filter id="b"><feGaussianBlur stdDeviation="1.6"/></filter></defs>'
                 f'<rect width="100" height="100" fill="url(#m)"/><g fill="#8f8f9e" filter="url(#b)">{spots}</g></svg>', 192, 192)
    moon.convert('RGB').save(os.path.join(OUT, 'moon.png'), optimize=True)

def white(image):
    a = np.asarray(image).copy(); a[..., :3] = 255
    return Image.fromarray(a)

# ---------------------------------------------------------------- the albums in the music app: a block for each, in the light of the place its songs are from

def block(top, left, right, more='', size=1.0):
    """One with soft edges, seen from a corner. Each side goes from one color to the next."""
    sides = (('50,20 76,35 50,50 24,35', top), ('24,35 50,50 50,80 24,65', left), ('50,50 76,35 76,65 50,80', right))
    defs = ''.join(fade(f'b{i}', (0, colors[0]), (1, colors[1])) for i, (_, colors) in enumerate(sides))
    body = ''.join(f'<polygon points="{points}" fill="url(#b{i})" stroke="url(#b{i})" stroke-width="1.6" stroke-linejoin="round"/>' for i, (points, _) in enumerate(sides))
    return defs, f'<g transform="translate(50 52) scale({size}) translate(-50 -50)"><ellipse cx="50" cy="83" rx="27" ry="6" fill="#000" opacity=".35" filter="url(#soft)"/>{body}{more}</g>'
def glow(color, x=50, y=48, r=46, strong=.9): return f'<radialGradient id="glow" cx="{x}" cy="{y}" r="{r}" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="{color}" stop-opacity="{strong}"/><stop offset="1" stop-color="{color}" stop-opacity="0"/></radialGradient>'
def dots(color, places, r=1.0): return ''.join(f'<circle cx="{x}" cy="{y}" r="{r * k}" fill="{color}" opacity="{o}"/>' for x, y, k, o in places)
def hill(color, y, a, b): return f'<path fill="{color}" d="M-5 {y}C20 {y - a} 45 {y + b} 62 {y - b * .3}S92 {y - a} 105 {y - b}V105H-5z"/>'
STARS = [(12, 14, 1, .9), (24, 30, .6, .6), (38, 9, .7, .7), (62, 12, 1.1, .8), (81, 22, .7, .7), (90, 9, .9, .9), (91, 47, .8, .6), (8, 52, .7, .6), (14, 76, .9, .5), (87, 78, .7, .5), (71, 91, .6, .4), (30, 92, .7, .4)]
BUBBLES = [(17, 70, 2.3, .5), (22, 54, 1.3, .5), (13, 40, 1.7, .4), (84, 62, 2, .5), (79, 44, 1.2, .5), (88, 28, 1.7, .4), (64, 90, 1.4, .4), (31, 86, 1.6, .4)]
PETALS = lambda color: ''.join(f'<ellipse cx="{x}" cy="{y}" rx="2.6" ry="1.5" fill="{color}" opacity=".9" transform="rotate({turn} {x} {y})"/>' for x, y, turn in ((14, 20, 30), (30, 10, -20), (84, 15, 50), (90, 42, -30), (10, 55, 70), (18, 82, 10), (82, 80, -45), (66, 8, 15), (92, 66, 25), (40, 93, -15)))
ALBUMS = {
    'alpha': (('#6cc0ff', '#d3efff'), glow('#fff6cf', 78, 20, 40), hill('#a5dd7f', 74, 9, 6) + hill('#6fc25a', 84, 7, 5) + hill('#3f9b45', 94, 5, 4),
              block(('#8fdc62', '#6cc04a'), ('#7ebd4f', '#8a5a37'), ('#5da23c', '#6d4429'))),
    'beta': (('#1a1033', '#4b2a78'), glow('#b06cff', strong=.55), dots('#fff', STARS), block(('#f7f5c0', '#e9e6a4'), ('#cfcc8b', '#aeab6d'), ('#a5a266', '#84814c'))),
    'aquatic': (('#36c8e8', '#0a3f86'), glow('#d6fbff', 50, 0, 60, .75), ''.join(f'<polygon points="{a},-5 {a + 7},-5 {b + 13},105 {b},105" fill="#fff" opacity=".09"/>' for a, b in ((18, 2), (38, 32), (60, 66), (78, 92))) + dots('#d9fbff', BUBBLES, 1),
                block(('#a4efe0', '#6fd3c5'), ('#58b9b4', '#2f8b93'), ('#3f9aa0', '#216b7a'))),
    'nether': (('#3c0606', '#c42a0e'), glow('#ffb43a', 50, 100, 62), dots('#ffcf6b', STARS, .9), block(('#ffd34d', '#ff8a1c'), ('#a33a35', '#6e1f20'), ('#7a2527', '#4d1216'))),
    'caves': (('#0c2230', '#2e6b74'), glow('#c79bff', strong=.6), ''.join(f'<polygon points="{x - w},{y} {x},{y - h} {x + w},{y}" fill="{c}" opacity=".8"/><polygon points="{x},{y - h} {x + w},{y} {x},{y}" fill="#000" opacity=".16"/>' for x, y, w, h, c in ((10, 105, 7, 34, '#8f62d6'), (22, 105, 6, 22, '#b48af0'), (89, 105, 7, 38, '#8f62d6'), (78, 105, 5, 20, '#c7a4fa'), (16, -5, 6, -26, '#1b4654'), (84, -5, 7, -32, '#1b4654'), (70, -5, 4, -17, '#255a68'))),
              block(('#e6ccff', '#c69bfb'), ('#a676ee', '#7d4fc9'), ('#8557cf', '#5c36a0'))),
    'wild': (('#020d12', '#0c4048'), glow('#27e0d3', strong=.5), dots('#4ff2e4', STARS, .8),
             block(('#0f4a57', '#0b3944'), ('#0a313b', '#062129'), ('#072730', '#04171d'), dots('#3ff0e2', [(38, 33, 1.7, .95), (50, 28, 1.3, .9), (61, 35, 1.9, .95), (50, 41, 1.2, .8), (31, 50, 1.4, .9), (41, 63, 1.8, .95), (33, 60, 1, .7), (45, 72, 1.1, .8), (60, 60, 1.6, .9), (69, 50, 1.2, .8), (58, 71, 1.1, .7)]))),
    'trails': (('#ffd2e2', '#ff93b8'), glow('#fff2f6', 50, 30, 50), PETALS('#fff'), block(('#ffd7df', '#f6b9c6'), ('#eba4b5', '#d3849a'), ('#d08196', '#b26480'))),
    'trials': (('#f0a35e', '#a3482c'), glow('#ffe2ad', strong=.7), ''.join(f'<rect x="{x}" y="{y}" width="17" height="17" rx="2.500" fill="#fff" opacity=".08"/>' for x in (2, 22, 42, 62, 82) for y in (2, 22, 42, 62, 82)),
               block(('#8fdcb8', '#62b795'), ('#4f9f80', '#35775f'), ('#3a7f67', '#275a49'))),
    'skies': (('#5fb0ff', '#dff1ff'), glow('#fff', 50, 60, 48), ''.join(f'<g transform="translate({x} {y}) scale({s})" fill="#fff" opacity="{o}"><path d="M14 38a13 13 0 0 1-.9-25.970A18 18 0 0 1 47.500 9.500 14.500 14.500 0 0 1 47 38z"/></g>' for x, y, s, o in ((-8, 8, .6, .85), (66, 2, .7, .8), (-12, 66, .9, .95), (60, 70, .95, .95))),
              block(('#ffffff', '#f1f3f8'), ('#dfe4ee', '#c3cad9'), ('#c5ccdb', '#a4adc0'))),
    'boss': (('#050308', '#2f0a45'), glow('#ff4fd8', strong=.5), '<g fill="none" stroke="#ff8be6" opacity=".55"><circle cx="50" cy="50" r="41" stroke-width=".7"/><circle cx="50" cy="50" r="46" stroke-width=".35"/></g>' + dots('#ffb3f0', STARS, .7),
             block(('#4b3568', '#362352'), ('#2b1b42', '#1a0f2b'), ('#20142f', '#100919'))),
    # The bird itself.
    'chicken': (('#ffd23e', '#ff7a18'), glow('#fff3b0', strong=.8), ''.join(f'<path d="M50 50L{50 + 90 * math.cos(a):.2f} {50 + 90 * math.sin(a):.2f}L{50 + 90 * math.cos(a + .2):.2f} {50 + 90 * math.sin(a + .2):.2f}z" fill="#fff" opacity=".16"/>' for a in (i * math.pi / 8 for i in range(16))),
                block(('#ffffff', '#f6f6f8'), ('#eeeef2', '#d3d3da'), ('#d2d2da', '#b0b0ba'), '<g stroke-linejoin="round" stroke-width="1"><polygon points="29,47 33,49.300 33,54 29,51.700" fill="#1d1d22" stroke="#1d1d22"/><polygon points="42,54.500 46,56.800 46,61.500 42,59.200" fill="#1d1d22" stroke="#1d1d22"/>'
                      '<polygon points="29,57 39,62.800 45,59.400 35,53.600" fill="#ffc23d" stroke="#ffc23d"/><polygon points="29,57 39,62.800 39,67.300 29,61.500" fill="#f79a1e" stroke="#f79a1e"/><polygon points="39,62.800 45,59.400 45,63.900 39,67.300" fill="#d97a10" stroke="#d97a10"/><polygon points="32.500,64 37.500,66.900 37.500,73 32.500,70.100" fill="#e8322f" stroke="#e8322f"/></g>')),
}

def albums():
    size, folder = 384, os.path.join(OUT, 'album')
    os.makedirs(folder, exist_ok=True)
    soft = '<filter id="soft" x="-50%" y="-150%" width="200%" height="400%"><feGaussianBlur stdDeviation="3"/></filter>'
    body = ''.join(svg(i % 4 * size, i // 4 * size, size, fade('sky', (0, sky[0]), (1, sky[1])) + shine + soft + cube[0], f'<rect width="100" height="100" fill="url(#sky)"/><rect width="100" height="100" fill="url(#glow)"/>{behind}{cube[1]}', f'n{i}')
                   for i, (sky, shine, behind, cube) in enumerate(ALBUMS.values()))
    sheet = shoot(body, size * 4, size * -(-len(ALBUMS) // 4), 2)
    for i, name in enumerate(ALBUMS):
        x, y = i % 4 * size * 2, i // 4 * size * 2
        noise(sheet.crop((x, y, x + size * 2, y + size * 2)).resize((size, size), Image.LANCZOS), .5, i).save(os.path.join(folder, name + '.png'), optimize=True)

# ---------------------------------------------------------------- the disc in the jukebox app: the one on its icon, but gray, as the phone gives it the color of the disc from the game

def disc():
    size, wide = 512, math.pi / 8
    def slice(turn): return 'M50 50' + ''.join(f'L{50 + 70 * math.cos(turn + by):.2f} {50 + 70 * math.sin(turn + by):.2f}' for by in (-wide, 0, wide)) + 'z'
    body = ('<rect width="100" height="100" fill="url(#wax)"/>' + ''.join(f'<path d="{slice(turn)}" fill="url(#light)" filter="url(#soft)"/>' for turn in (-math.pi / 3, math.pi * 2 / 3)) +
            ''.join(f'<circle cx="50" cy="50" r="{r}" fill="none" stroke="#000" stroke-opacity=".3" stroke-width=".6"/>' for r in (46.5, 43, 39.5, 36, 32.5, 29)))
    defs = ('<radialGradient id="wax" gradientUnits="userSpaceOnUse" cx="50" cy="50" r="50"><stop offset="0" stop-color="#8a8a8a"/><stop offset=".8" stop-color="#7c7c7c"/><stop offset="1" stop-color="#666"/></radialGradient>'
            '<radialGradient id="light" gradientUnits="userSpaceOnUse" cx="50" cy="50" r="50"><stop offset="0" stop-color="#fff" stop-opacity=".1"/><stop offset=".6" stop-color="#fff" stop-opacity=".62"/><stop offset="1" stop-color="#fff" stop-opacity=".45"/></radialGradient>'
            '<filter id="soft"><feGaussianBlur stdDeviation="1.6"/></filter>')
    noise(shoot(svg(0, 0, size, defs, body, 'wax'), size, size, 2).resize((size, size), Image.LANCZOS), .4, 24).convert('L').convert('RGB').save(os.path.join(OUT, 'disc.png'), optimize=True)

STEPS = {'apps': apps, 'symbols': symbols, 'walls': walls, 'sky': sky, 'albums': albums, 'siri': siri, 'disc': disc}
if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True); names = sys.argv[1:]
    for name in names:
        if name not in STEPS and name not in APPS and name not in WALLS: sys.exit(f'There is no {name}. Steps: {", ".join(STEPS)}, or names of apps and wallpapers')
    for step, draw in STEPS.items():
        if not names or step in names: draw()
    if some := [name for name in names if name in APPS]: apps(some)
    if some := [name for name in names if name in WALLS]: walls(some)
