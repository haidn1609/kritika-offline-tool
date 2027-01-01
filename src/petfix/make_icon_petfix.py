# Icon mod Fix pet: dấu chân thú + cờ lê nhỏ
import sys
from PIL import Image, ImageDraw
S = 512
im = Image.new('RGBA', (S, S), (0x1B, 0x22, 0x30, 255)); d = ImageDraw.Draw(im)
C = (0xF5, 0xB7, 0x2E)
# đệm chân chính
d.ellipse([150, 250, 362, 430], fill=C)
# 4 ngón
for (x, y, r) in [(120, 190, 48), (200, 120, 52), (312, 120, 52), (392, 190, 48)]:
    d.ellipse([x - r, y - r * 1.2, x + r, y + r * 1.2], fill=C)
# huy hiệu sửa lỗi (dấu tích xanh) góc phải dưới
cx, cy, R = S - 110, S - 110, 86
d.ellipse([cx - R, cy - R, cx + R, cy + R], fill=(0x2F, 0x9E, 0x6E), outline=(0x1B, 0x22, 0x30), width=10)
d.line([(cx - 42, cy + 2), (cx - 10, cy + 36), (cx + 46, cy - 34)], fill=(0xFF, 0xFF, 0xFF), width=22, joint='curve')
im.save(sys.argv[1]); print('icon ok')
