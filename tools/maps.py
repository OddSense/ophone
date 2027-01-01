"""Draws what Maps has that isn't a symbol: the beam in front of the player, and the star and the pin on the cards of guides.
The star and the pin are solid shapes with round edges, seen a little from the side, so they're worked out like that, ray by ray.
Run it from the project: python3 tools/maps.py (needs numpy and Pillow)"""
import math, pathlib
import numpy as np
from PIL import Image

OUT = pathlib.Path(__file__).resolve().parent.parent / 'src/main/resources/assets/ophone/textures/gui'


def save(name, rgb, alpha, size):
    """What can't be seen has the color of what's next to it, or smaller sizes of it would get a dark edge."""
    a = alpha[..., None]
    solid = np.where(a > 1e-4, rgb, 0)
    for _ in range(24):
        known = (alpha > 1e-4).astype(float)
        if known.all(): break
        total, count = np.zeros_like(solid), np.zeros_like(alpha)
        for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0)):
            total += np.roll(solid * known[..., None], (dy, dx), (0, 1))
            count += np.roll(known, (dy, dx), (0, 1))
        new = (known == 0) & (count > 0)
        solid[new] = (total[new] / count[new][..., None])
        alpha = np.where(new, 2e-4, alpha)
    alpha = np.where(alpha <= 2e-4, 0, alpha)
    image = np.dstack([solid, alpha])
    by = image.shape[0] // size
    weight = np.maximum(image[..., 3:], 1e-6)
    sums = (image[..., :3] * weight).reshape(size, by, size, by, 3).sum((1, 3))
    weights = weight.reshape(size, by, size, by, 1).sum((1, 3))
    out = np.dstack([sums / weights, weights[..., 0] / by ** 2])
    Image.fromarray((np.clip(out, 0, 1) * 255 + .5).astype(np.uint8)).save(OUT / f'{name}.png', optimize=True)


def color(text): return np.array([int(text[i:i + 2], 16) / 255 for i in (0, 2, 4)])


def beam():
    """Up from the middle: strong as far as the ring, gone at the picture's edge, and a third as wide as it's long."""
    size, by = 256, 4
    n = size * by
    y, x = np.mgrid[0:n, 0:n] + .5
    x, y = (x - n / 2) / (n / 2), (n / 2 - y) / (n / 2)
    half = .034 + .335 * y
    edge = np.clip((half - np.abs(x)) / .03, 0, 1)
    strong = np.where(y < .37, .56, .56 * np.clip((1 - y) / .63, 0, 1))
    alpha = np.where(y > 0, strong * edge * edge * (3 - 2 * edge), 0)
    save('maps_beam', np.broadcast_to(color('2887F7'), (n, n, 3)).copy(), alpha, size)


def turn(x, y, z, across, up, lean):
    """The other way around: where a point of the picture is for a shape that's turned."""
    c, s = math.cos(lean), math.sin(lean); x, y = c * x + s * y, -s * x + c * y
    c, s = math.cos(up), math.sin(up); y, z = c * y + s * z, -s * y + c * z
    c, s = math.cos(across), math.sin(across); return c * x - s * z, y, s * x + c * z


def solid(name, far, across, up, lean, paint, zoom=1.0, size=512, by=2):
    n = size * by
    py, px = np.mgrid[0:n, 0:n] + .5
    px, py = (px - n / 2) / (n / 2) / zoom, (n / 2 - py) / (n / 2) / zoom
    z = np.full((n, n), 2.0)
    for _ in range(90):
        d = far(*turn(px, py, z, across, up, lean))
        z = z - np.clip(d, -.05, 1) * .8
        z = np.maximum(z, -3)
    d = far(*turn(px, py, z, across, up, lean))
    hit = (z > -2.5) & (d < .01)
    e = .002
    def slope(dx, dy, dz): return far(*turn(px + dx, py + dy, z + dz, across, up, lean)) - far(*turn(px - dx, py - dy, z - dz, across, up, lean))
    normal = np.dstack([slope(e, 0, 0), slope(0, e, 0), slope(0, 0, e)])
    normal /= np.maximum(np.linalg.norm(normal, axis=2, keepdims=True), 1e-9)
    own = np.dstack(turn(*(normal[..., i] for i in range(3)), across, up, lean))
    save(name, np.clip(paint(normal, own, px, py), 0, 1), hit.astype(float), size)


def mix(a, b, part): return a + (b - a) * np.clip(part, 0, 1)[..., None]


def soft(x, low, high):
    t = np.clip((x - low) / (high - low), 0, 1)
    return t * t * (3 - 2 * t)


def thick(flat, z, half, round_):
    """A flat shape this thick, with round edges."""
    a, b = flat + round_, np.abs(z) - half + round_
    return np.minimum(np.maximum(a, b), 0) + np.hypot(np.maximum(a, 0), np.maximum(b, 0)) - round_


def star(x, y, tip=.685, dent=.345, round_=.135, melt=.05):
    """How far it is to a star with round tips and round dents."""
    part = math.pi / 5
    a = np.abs((np.arctan2(x, y) + part) % (2 * part) - part)
    r = np.hypot(x, y)
    ex, ey = dent * math.cos(part) - tip, dent * math.sin(part)
    long = math.hypot(ex, ey)

    def edge(a):
        """To one edge, which goes on beyond its dent."""
        qx, qy = r * np.cos(a) - tip, r * np.sin(a)
        t = np.maximum((qx * ex + qy * ey) / long ** 2, 0)
        return -np.sign(ex * qy - ey * qx) * np.hypot(qx - t * ex, qy - t * ey)

    one, other = edge(a), edge(2 * part - a)
    near = np.maximum(melt - np.abs(one - other), 0) / melt
    return np.minimum(one, other) - near * near * melt / 4 - round_


def gold(normal, own, px, py):
    """Yellow in front, orange around it, and light along the edge at its upper left."""
    front = soft(own[..., 2], .55, .93)
    face = mix(color('F6D44B'), color('F0BB42'), (.55 - py) / 1.1)
    side = mix(color('CC6529'), color('EAA341'), soft(normal[..., 1] * .9 - normal[..., 0] * .25, -.35, .8))
    out = mix(side, face, front)
    light = normal @ (np.array([-.50, .66, .56]) / np.linalg.norm([-.50, .66, .56]))
    edge = soft(own[..., 2], .25, .75) * (1 - soft(own[..., 2], .9, .99))
    return mix(out, color('FFF08A'), edge * soft(light, .78, .98) * .95)


def drop(x, y, z):
    """A ball on a needle."""
    ball = np.sqrt(x * x + (y - .36) ** 2 + z * z) - .40
    t = np.clip((.1 - y) / .98, 0, 1)
    needle = np.hypot(np.hypot(x, z), np.minimum(0, y + .86)) - (.085 - .035 * t)
    needle = np.maximum(needle, y - .2)
    return np.minimum(ball, needle)


def red(normal, own, px, py):
    light = normal @ (np.array([-.45, .62, .64]) / np.linalg.norm([-.45, .62, .64]))
    ball = mix(color('B31D2E'), color('FF5A5F'), soft(light, -.55, .85))
    ball = mix(ball, color('FFD9D6'), soft(light, .955, .995) * .85)
    x, y = .970 * px - .242 * py, .242 * px + .970 * py
    needle = mix(color('7C7F88'), color('F2F3F6'), soft(normal[..., 0] * -.9 + .35, -.5, 1.1))
    return mix(ball, needle, (np.hypot(x, y - .36) > .404).astype(float))


if __name__ == '__main__':
    beam()
    solid('maps_star', lambda x, y, z: thick(star(x, y), z, .19, .05), math.radians(-27), math.radians(19), math.radians(4), gold, zoom=1.06)
    solid('maps_pin', drop, 0, 0, math.radians(-14), red, zoom=.98)
