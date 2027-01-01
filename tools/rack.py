"""Draws what Connect 4 is made of: the front of its rack, with real holes in it, and a red and a yellow disc.

    python3 tools/rack.py

Needs Pillow and a Chrome without windows, like art.py.
"""
import os
import art

# One place of the rack is 100 wide in here. The picture is 8 by 8 of them: the middle of the first hole is at 100, 100.
CELL, ACROSS, HOLE = 144, 800, 40
COLUMNS, ROWS = 7, 6
CENTERS = [(100 + 100 * x, 100 + 100 * y) for y in range(ROWS) for x in range(COLUMNS)]

def stops(*all): return ''.join(f'<stop offset="{at}" stop-color="{color}"' + (f' stop-opacity="{much}"' if much is not None else '') + '/>' for at, color, much in all)
def down(id, *all): return f'<linearGradient id="{id}" x1="0" y1="0" x2="0" y2="1">{stops(*all)}</linearGradient>'
def soft(id, much): return f'<filter id="{id}" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="{much}"/></filter>'

def rack():
    holes = ''.join(f'M{x - HOLE} {y}a{HOLE} {HOLE} 0 1 0 {2 * HOLE} 0a{HOLE} {HOLE} 0 1 0 {-2 * HOLE} 0z' for x, y in CENTERS)
    body = 'M52 22H748A28 28 0 0 1 776 50V690H24V50A28 28 0 0 1 52 22z'
    defs = (down('body', (0, '#4a97ff', None), (.5, '#2f7bf3', None), (1, '#1f62dc', None)) + down('lip', (0, '#ffffff', .55), (1, '#ffffff', 0)) +
            # Around a hole the front bends inward, so its upper edge is in the dark and its lower one in the light.
            down('bend', (0, '#0c3ea3', .95), (.45, '#1a58cf', .55), (.6, '#6fb0ff', .35), (1, '#a9d2ff', .95)) +
            down('foot', (0, '#3d88f8', None), (.3, '#2467dd', None), (1, '#154bb4', None)) +
            '<linearGradient id="posts">' + stops((0, '#ffffff', .28), (.03, '#ffffff', 0), (.97, '#06225f', 0), (1, '#06225f', .22)) + '</linearGradient>' +
            f'<radialGradient id="deep" cx=".5" cy=".6" r=".62">{stops((0, "#04123a", 0), (.68, "#04123a", 0), (1, "#04123a", .62))}</radialGradient>' + soft('blur', 9) + soft('fine', 1.6) +
            f'<clipPath id="front"><path clip-rule="evenodd" d="{body}{holes}"/></clipPath>')
    # What's in a hole lies a little behind it, in the shadow of its upper edge.
    shade = ''.join(f'<circle cx="{x}" cy="{y}" r="{HOLE}" fill="url(#deep)"/>' for x, y in CENTERS)
    bends = ''.join(f'<circle cx="{x}" cy="{y}" r="{HOLE + 2.4}" fill="none" stroke="url(#bend)" stroke-width="5"/>' for x, y in CENTERS)
    rails = ''.join(f'<path d="M{150 + 100 * i} 34V660" stroke="#0e46ae" stroke-opacity=".3" stroke-width="2.400"/><path d="M{152.400 + 100 * i} 34V660" stroke="#8cc0ff" stroke-opacity=".32" stroke-width="2"/>' for i in range(COLUMNS - 1))
    front = (f'<path fill-rule="evenodd" d="{body}{holes}" fill="url(#body)"/><g clip-path="url(#front)">{rails}<path d="{body}" fill="url(#posts)"/>'
             f'<path d="M52 24.500H748A26 26 0 0 1 773.500 50" fill="none" stroke="#fff" stroke-opacity=".5" stroke-width="5" filter="url(#fine)"/><rect x="24" y="22" width="752" height="26" fill="url(#lip)" opacity=".35"/>{bends}'
             f'<rect x="24" y="640" width="752" height="20" fill="#0a3a97" opacity=".28" filter="url(#fine)"/></g>')
    foot = ('<path d="M34 654H766a14 14 0 0 1 13.500 10.500l11 42a14 14 0 0 1-13.500 17.500H646a16 16 0 0 1-14-8.500q-6-11.500-19-11.500H187q-13 0-19 11.500a16 16 0 0 1-14 8.500H23a14 14 0 0 1-13.500-17.500l11-42A14 14 0 0 1 34 654z" fill="url(#foot)"/>'
            '<path d="M34 656.500H766" stroke="#bcdcff" stroke-opacity=".75" stroke-width="4" stroke-linecap="round" fill="none"/>')
    ground = '<path d="M14 722H160M640 722H786" stroke="#000" stroke-opacity=".34" stroke-width="13" stroke-linecap="round" filter="url(#blur)"/>'
    return f'<svg width="{CELL * 8}" height="{CELL * 8}" viewBox="0 0 {ACROSS} {ACROSS}"><defs>{defs}</defs>{ground}{shade}{front}{foot}</svg>'

def disc(i, light, middle, dark, edge, shine):
    """Like a coin of plastic: a raised edge, a lower plate, and a raised ring on that."""
    size = CELL * 4 // 3; id = f'd{i}'
    defs = (down(id + 'o', (0, light, None), (1, dark, None)) + down(id + 'p', (0, dark, None), (.35, middle, None), (1, light, None)) + down(id + 'r', (0, shine, .95), (.5, shine, .1), (1, edge, .75)) +
            down(id + 's', (0, edge, .8), (.5, edge, .1), (1, shine, .8)))
    return (f'<svg style="left:{i * size}px" width="{size}" height="{size}" viewBox="0 0 100 100"><defs>{defs}</defs>'
            f'<circle cx="50" cy="50" r="46" fill="url(#{id}o)"/><circle cx="50" cy="50" r="45" fill="none" stroke="url(#{id}r)" stroke-width="2"/>'
            f'<circle cx="50" cy="50" r="33.500" fill="url(#{id}p)"/><circle cx="50" cy="50" r="33.500" fill="none" stroke="url(#{id}s)" stroke-width="2"/>'
            f'<circle cx="50" cy="50" r="20" fill="none" stroke="url(#{id}o)" stroke-width="6.500"/><circle cx="50" cy="50" r="23.200" fill="none" stroke="url(#{id}r)" stroke-width="1.300"/><circle cx="50" cy="50" r="16.800" fill="none" stroke="url(#{id}s)" stroke-width="1.300"/></svg>')

if __name__ == '__main__':
    art.shoot(rack(), CELL * 8, CELL * 8).save(os.path.join(art.OUT, 'four_rack.png'), optimize=True)
    size = CELL * 4 // 3
    art.shoot(disc(0, '#ff6a55', '#ee3a2c', '#d4261d', '#8f0f10', '#ffc2b5') + disc(1, '#ffe069', '#fcc726', '#f0a90f', '#a86a00', '#fff6c9'), size * 2, size).save(os.path.join(art.OUT, 'four_discs.png'), optimize=True)
