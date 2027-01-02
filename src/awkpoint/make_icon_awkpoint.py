# Icon mod Fix add skill point awk: hai nhánh skill toả ra từ một gốc + dấu cộng
import sys, math
from PIL import Image, ImageDraw
S = 512
im = Image.new('RGBA', (S, S), (0x2A, 0x10, 0x10, 255)); d = ImageDraw.Draw(im)
# gốc và hai nhánh
d.line([(236, 440), (236, 300)], fill=(0xFF, 0xB0, 0x3A), width=26)
d.line([(236, 300), (120, 150)], fill=(0xFF, 0xB0, 0x3A), width=26)
d.line([(236, 300), (352, 150)], fill=(0xFF, 0xB0, 0x3A), width=26)
for cx, cy, col in [(120, 130, (0xFF, 0x5A, 0x2A)), (352, 130, (0xFF, 0x5A, 0x2A)), (236, 450, (0xFF, 0xD2, 0x4A))]:
    d.ellipse([cx - 62, cy - 62, cx + 62, cy + 62], fill=col, outline=(0xFF, 0xF0, 0xC0), width=10)
# dấu cộng
bx, by, R = S - 100, S - 110, 80
d.ellipse([bx - R, by - R, bx + R, by + R], fill=(0x2F, 0x9E, 0x6E), outline=(0x2A, 0x10, 0x10), width=10)
d.line([(bx - 42, by), (bx + 42, by)], fill=(0xFF, 0xFF, 0xFF), width=22)
d.line([(bx, by - 42), (bx, by + 42)], fill=(0xFF, 0xFF, 0xFF), width=22)
im.save(sys.argv[1]); print('icon ok')
