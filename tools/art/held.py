"""The pictures on the phone's model, next to each other: a screen for phones whose real one nobody knows, the back in white, which the game tints, the raised
part around the cameras, a lens, the flash, and the sensor next to it.
Usage: held.py <a picture of the screen, only the glass> <where to>"""
import sys
import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter

MORE = 4
sheet = Image.new('RGB', (1024, 512), (255, 255, 255))
sheet.paste(Image.open(sys.argv[1]).convert('RGB').resize((256, 512), Image.LANCZOS), (0, 0))


def smooth(image, size): return image.resize(size, Image.LANCZOS)


# The back: a little shade around the raised part, and an o in the middle, as shiny as a mirror, so it's only a little darker.
w, h = 256 * MORE, 512 * MORE
one = w / 3.3
back = Image.new('L', (w, h), 255)
shade = Image.new('L', (w, h), 0)
a, b = .17 * one, 1.79 * one
ImageDraw.Draw(shade).rounded_rectangle((a - 8, a - 2, b + 12, b + 22), .48 * one, fill=120)
back = ImageChops.subtract(back, shade.filter(ImageFilter.GaussianBlur(.07 * one)))
d = ImageDraw.Draw(back)
x, y, r = w / 2, h * .5, .3 * one
d.ellipse((x - r, y - r, x + r, y + r), outline=196, width=round(.115 * one))
sheet.paste(smooth(back, (256, 512)).convert('RGB'), (256, 0))

# The raised part, with a soft shade around everything that sticks out of it.
w = 256 * MORE
one = w / 1.62
plate, shade = Image.new('L', (w, w), 255), Image.new('L', (w, w), 0)
d = ImageDraw.Draw(shade)
for x, y, r in ((-.38, .38, .34), (-.38, -.38, .34), (.38, 0, .34), (.42, .52, .13), (.42, -.52, .13)):
    x, y, r = w / 2 + x * one, w / 2 - y * one, r * one
    d.ellipse((x - r, y - r + 8, x + r, y + r + 14), fill=150 if r > .2 * one else 60)
plate = ImageChops.subtract(plate, shade.filter(ImageFilter.GaussianBlur(.045 * one)))
sheet.paste(smooth(plate, (256, 256)).convert('RGB'), (512, 0))


def disc(size, middle=(0, 0)):
    """How far every pixel is from the middle, where 1 is the edge."""
    y, x = np.mgrid[0:size, 0:size] / (size - 1) * 2 - 1
    return np.hypot(x - middle[0], y - middle[1]), x, y


def step(value, low, high): t = np.clip((value - low) / (high - low), 0, 1); return t * t * (3 - 2 * t)


# A lens: black glass, rings of darker and lighter black under it, a deep blue and violet shine on the inner glass, and a window that it mirrors.
size = 256 * 2
far, x, y = disc(size)
color = np.zeros((size, size, 3)) + np.array([9, 9, 12])
for low, high, add in ((.90, .86, 10), (.80, .77, -5), (.72, .70, 22), (.66, .64, -14), (.58, .565, 16)): color += (add * step(-far, -low, -high))[..., None]
inner = step(-far, -.56, -.5)[..., None]
tone = np.clip(.5 - (x * .6 + y) * .62, 0, 1)[..., None]
color = color * (1 - inner) + inner * (np.array([18, 16, 40]) * (1 - tone) + np.array([40, 58, 128]) * tone)
violet = np.exp(-((x + .1) ** 2 + (y - .28) ** 2) / .03)[..., None]
color += inner * violet * np.array([92, 34, 118]) * .8
iris = step(-far, -.27, -.23)[..., None]
color = color * (1 - iris) + iris * np.array([4, 4, 9])
glint = np.exp(-(((x + .2) / .1) ** 2 + ((y + .27) / .075) ** 2) ** 1.4)[..., None]
color += glint * np.array([200, 214, 255])
arc = (np.exp(-((far - .79) / .035) ** 2) * np.clip(-(x * .5 + y * .9) - .45, 0, 1) * 1.9)[..., None]
color += arc * np.array([150, 158, 178])
sheet.paste(smooth(Image.fromarray(np.clip(color, 0, 255).astype('uint8')), (256, 256)), (768, 0))

# The flash: a pale yellow light under ribbed glass.
size = 128 * 2
far, x, y = disc(size)
ribs = 1 + .07 * np.cos(far * 38)
color = np.array([255, 246, 214]) * (ribs * (1 - .16 * step(far, .3, 1)))[..., None]
core = np.exp(-(far / .3) ** 2)[..., None]
color = color * (1 - .75 * core) + .75 * core * np.array([255, 214, 104])
sheet.paste(smooth(Image.fromarray(np.clip(color, 0, 255).astype('uint8')), (128, 128)), (768, 256))
# The sensor is nearly black.
color = np.zeros((size, size, 3)) + np.array([13, 12, 16]) + (np.exp(-((x + .3) ** 2 + (y + .35) ** 2) / .06))[..., None] * np.array([54, 40, 66])
sheet.paste(smooth(Image.fromarray(np.clip(color, 0, 255).astype('uint8')), (128, 128)), (896, 256))
sheet.save(sys.argv[2])
