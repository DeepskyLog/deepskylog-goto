import sys
# The launcher icon of the app, from DeepskyLog's icon:
# python3 make_icon.py ../DeepskyLog/deepskylog/public/images/icons/icon-512.png app/src/main/res preview.png
from PIL import Image, ImageDraw, ImageFilter
src, res, out = sys.argv[1], sys.argv[2], sys.argv[3]
BG = (5, 4, 22)
RED = (239, 68, 68, 255)

# The galaxy of DeepskyLog's icon, without the drawing hand
im = Image.open(src).convert('RGBA')
# Paint the hand and pencil over with the night sky
hand = Image.new('L', im.size, 0)
ImageDraw.Draw(hand).polygon([(248, 168), (285, 75), (512, 70), (512, 320), (460, 312), (318, 212), (280, 200)], fill=255)
im.paste(Image.new('RGBA', im.size, BG + (255,)), (0, 0), hand.filter(ImageFilter.GaussianBlur(4)))
cx, cy, half = 222, 312, 185
galaxy = im.crop((cx - half, cy - half, cx + half, cy + half))
# The hand's pencil reaches into the crop's upper right: fade that corner out
mask = Image.new('L', galaxy.size, 0)
ImageDraw.Draw(mask).ellipse((40, 40, 2 * half - 40, 2 * half - 40), fill=255)
mask = mask.filter(ImageFilter.GaussianBlur(30))
galaxy.putalpha(mask)

def layer(size, with_galaxy=True, colour=RED):
    k = 4  # draw large, scale down: smooth lines
    S = size * k
    canvas = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    # adaptive icon: the safe zone is the middle 66/108 of the layer
    safe = S * 66 / 108
    if with_galaxy:
        g = galaxy.resize((int(safe * 1.08), int(safe * 1.08)), Image.LANCZOS)
        canvas.alpha_composite(g, ((S - g.width) // 2, (S - g.height) // 2))
    d = ImageDraw.Draw(canvas)
    c = S / 2
    r = safe * 0.43
    w = int(S * 0.014)
    d.ellipse((c - r, c - r, c + r, c + r), outline=colour, width=w)
    # ticks from inside the circle outward, the centre left open
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        x1, y1 = c + dx * r * 0.62, c + dy * r * 0.62
        x2, y2 = c + dx * r * 1.28, c + dy * r * 1.28
        d.line((x1, y1, x2, y2), fill=colour, width=w)
    return canvas.resize((size, size), Image.LANCZOS)

for density, px in {'mdpi': 108, 'hdpi': 162, 'xhdpi': 216, 'xxhdpi': 324, 'xxxhdpi': 432}.items():
    import os
    d = f'{res}/mipmap-{density}'
    os.makedirs(d, exist_ok=True)
    layer(px).save(f'{d}/ic_launcher_foreground.png')
    layer(px, False, (255, 255, 255, 255)).save(f'{d}/ic_launcher_monochrome.png')

# Previews: a round and a squircle-ish mask as launchers show it
big = Image.new('RGBA', (432, 432), BG + (255,))
big.alpha_composite(layer(432))
crop = big.crop((36, 36, 396, 396))  # visible 72dp of 108dp... launcher shows ~ 72/108
preview = Image.new('RGBA', (2 * 360 + 60, 360), (40, 40, 48, 255))
m = Image.new('L', (360, 360), 0); ImageDraw.Draw(m).ellipse((0, 0, 359, 359), fill=255)
preview.paste(crop, (0, 0), m)
m2 = Image.new('L', (360, 360), 0); ImageDraw.Draw(m2).rounded_rectangle((0, 0, 359, 359), radius=90, fill=255)
preview.paste(crop, (420, 0), m2)
preview.save(out)
