# Icon mod Fix tower reward: bánh răng tháp đồng hồ + rương thưởng + huy hiệu sửa lỗi
import sys, math
from PIL import Image, ImageDraw
S = 512
im = Image.new('RGBA', (S, S), (0x1E, 0x16, 0x10, 255)); d = ImageDraw.Draw(im)
cx, cy = 236, 200
# bánh răng
pts = []
for i in range(48):
    a = i * math.pi / 24
    r = 170 if (i // 2) % 2 == 0 else 138
    pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
d.polygon(pts, fill=(0xD9, 0xA4, 0x3A))
d.ellipse([cx - 100, cy - 100, cx + 100, cy + 100], fill=(0x1E, 0x16, 0x10))
d.ellipse([cx - 80, cy - 80, cx + 80, cy + 80], fill=(0x3F, 0xC8, 0xC8))
d.line([(cx, cy), (cx, cy - 62)], fill=(0x1E, 0x16, 0x10), width=14)
d.line([(cx, cy), (cx + 46, cy + 20)], fill=(0x1E, 0x16, 0x10), width=14)
# rương thưởng
x0, y0, x1, y1 = 120, 300, 352, 450
d.rectangle([x0, y0 + 40, x1, y1], fill=(0x8B, 0x4A, 0x22), outline=(0xFF, 0xD2, 0x4A), width=10)
d.pieslice([x0, y0 - 10, x1, y0 + 90], 180, 360, fill=(0xA8, 0x5C, 0x2C), outline=(0xFF, 0xD2, 0x4A), width=10)
d.rectangle([cx - 18, y0 + 30, cx + 18, y0 + 80], fill=(0xFF, 0xD2, 0x4A))
# huy hiệu sửa lỗi
bx, by, R = S - 100, S - 100, 80
d.ellipse([bx - R, by - R, bx + R, by + R], fill=(0x2F, 0x9E, 0x6E), outline=(0x1E, 0x16, 0x10), width=10)
d.line([(bx - 40, by + 2), (bx - 10, by + 34), (bx + 42, by - 32)], fill=(0xFF, 0xFF, 0xFF), width=20, joint='curve')
im.save(sys.argv[1]); print('icon ok')
