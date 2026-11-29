"""Draws the original project logo (pixel art, 32x32 scaled to 400x400). Run: python make_logo.py <out.png>"""
import sys
from PIL import Image, ImageDraw

S = 32
img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
d = ImageDraw.Draw(img)

# background tile
d.rounded_rectangle([0, 0, S - 1, S - 1], radius=5, fill=(43, 48, 58, 255))
d.rounded_rectangle([1, 1, S - 2, S - 2], radius=4, outline=(70, 78, 92, 255))

# cardboard package (bottom left)
d.rectangle([3, 15, 18, 28], fill=(176, 128, 74, 255))  # package
d.rectangle([3, 15, 18, 17], fill=(200, 152, 96, 255))
d.rectangle([10, 15, 11, 28], fill=(228, 208, 152, 255))
d.rectangle([3, 27, 18, 28], fill=(132, 92, 50, 255))
d.rectangle([17, 15, 18, 28], fill=(150, 106, 60, 255))
d.rectangle([3, 15, 18, 28], outline=(88, 58, 28, 255))

# chiseled block coming out of the package (dark wool with a carved diamond)
d.rectangle([6, 4, 17, 15], fill=(44, 44, 52, 255))
d.rectangle([6, 4, 17, 15], outline=(18, 18, 22, 255))
d.rectangle([7, 5, 16, 6], fill=(60, 60, 70, 255))
carve = (98, 98, 112, 255)
for x, y in [(11, 7), (12, 7), (10, 8), (13, 8), (9, 9), (14, 9), (9, 10), (14, 10), (10, 11), (13, 11), (11, 12), (12, 12)]:
    d.point((x, y), fill=carve)

# chisel: a bold diagonal tool (like a Minecraft item), tip cutting into the block's lower right corner.
import math
u = (1 / math.sqrt(2), 1 / math.sqrt(2))     # along the tool, tip -> handle end
n = (1 / math.sqrt(2), -1 / math.sqrt(2))    # across the tool (towards top right)
tip = (16.2, 14.2)

def seg(t0, t1, hw0, hw1, color, side=None):
    """Polygon for part of the tool between t0..t1 along it; side = +1/-1 draws only that half (shading)."""
    a = (tip[0] + u[0] * t0, tip[1] + u[1] * t0)
    b = (tip[0] + u[0] * t1, tip[1] + u[1] * t1)
    lo0, hi0 = (-hw0, hw0) if side is None else ((0, hw0) if side > 0 else (-hw0, 0))
    lo1, hi1 = (-hw1, hw1) if side is None else ((0, hw1) if side > 0 else (-hw1, 0))
    pts = [(a[0] + n[0] * lo0, a[1] + n[1] * lo0), (a[0] + n[0] * hi0, a[1] + n[1] * hi0),
           (b[0] + n[0] * hi1, b[1] + n[1] * hi1), (b[0] + n[0] * lo1, b[1] + n[1] * lo1)]
    d.polygon(pts, fill=color)

outline = (24, 22, 26, 255)
# dark outline first (slightly bigger), then the parts
seg(-0.8, 8.6, 2.0, 2.0, outline)
seg(8.0, 10.6, 2.7, 2.7, outline)
seg(10.0, 17.2, 2.9, 2.9, outline)
seg(0, 8.2, 1.3, 1.3, (196, 206, 218, 255))          # blade
seg(0, 8.2, 1.3, 1.3, (244, 248, 252, 255), side=+1)  # blade highlight
seg(0, 0.9, 1.3, 1.3, (255, 255, 255, 255))           # bevelled cutting edge
seg(8.2, 10.2, 2.0, 2.0, (110, 112, 122, 255))        # ferrule
seg(8.2, 10.2, 2.0, 2.0, (160, 162, 172, 255), side=+1)
seg(10.2, 16.6, 2.2, 2.2, (158, 102, 52, 255))        # handle
seg(10.2, 16.6, 2.2, 2.2, (198, 140, 80, 255), side=+1)
seg(10.2, 16.6, 0.8, 0.8, (178, 120, 64, 255))

# chips flying off where the blade cuts
for x, y in [(19, 11), (21, 13), (14, 18)]:
    d.point((x, y), fill=(140, 140, 156, 255))

out = img.resize((400, 400), Image.NEAREST)
out.save(sys.argv[1])
print("saved", sys.argv[1])
