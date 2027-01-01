# Icon mod Fix awk: ngôi sao thức tỉnh toả sáng + huy hiệu sửa lỗi
import sys, math
from PIL import Image, ImageDraw
S = 512
im = Image.new('RGBA', (S, S), (0x14, 0x1E, 0x3C, 255)); d = ImageDraw.Draw(im)
cx, cy = 236, 236
# tia sáng
for i in range(16):
    a = i * math.pi / 8
    r1, r2 = 150, 215 if i % 2 == 0 else 180
    d.line([(cx + r1 * math.cos(a), cy + r1 * math.sin(a)), (cx + r2 * math.cos(a), cy + r2 * math.sin(a))], fill=(0x7F, 0xD8, 0xFF), width=14)
# ngôi sao 8 cánh
pts = []
for i in range(16):
    a = i * math.pi / 8 - math.pi / 2
    r = 140 if i % 2 == 0 else 62
    pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
d.polygon(pts, fill=(0xFF, 0xD2, 0x4A))
d.ellipse([cx - 36, cy - 36, cx + 36, cy + 36], fill=(0xFF, 0xFF, 0xFF))
# huy hiệu sửa lỗi
bx, by, R = S - 110, S - 110, 86
d.ellipse([bx - R, by - R, bx + R, by + R], fill=(0x2F, 0x9E, 0x6E), outline=(0x14, 0x1E, 0x3C), width=10)
d.line([(bx - 42, by + 2), (bx - 10, by + 36), (bx + 46, by - 34)], fill=(0xFF, 0xFF, 0xFF), width=22, joint='curve')
im.save(sys.argv[1]); print('icon ok')
