# Icon mod Fix expand inventory: lưới ô túi đồ 4x5, 2 hàng cuối sáng (mở rộng) + dấu cộng
import sys
from PIL import Image, ImageDraw
S = 512
im = Image.new('RGBA', (S, S), (0x1B, 0x22, 0x30, 255)); d = ImageDraw.Draw(im)
cols, rows, pad, gap = 5, 5, 56, 14
cell = (S - 2 * pad - (cols - 1) * gap) / cols
for r in range(rows):
    for c in range(cols):
        x = pad + c * (cell + gap); y = pad + r * (cell + gap)
        new = r >= 3
        d.rounded_rectangle([x, y, x + cell, y + cell], radius=12,
                            fill=(0x2F, 0x9E, 0x6E) if new else (0x3A, 0x45, 0x5A),
                            outline=(0x7C, 0xF2, 0xB8) if new else (0x55, 0x62, 0x7A), width=4)
# dấu cộng ở góc phải trên
cx, cy, R = S - 120, 120, 92
d.ellipse([cx - R, cy - R, cx + R, cy + R], fill=(0xF5, 0xB7, 0x2E), outline=(0x1B, 0x22, 0x30), width=10)
w, L = 26, 56
d.rectangle([cx - L, cy - w / 2, cx + L, cy + w / 2], fill=(0x1B, 0x22, 0x30))
d.rectangle([cx - w / 2, cy - L, cx + w / 2, cy + L], fill=(0x1B, 0x22, 0x30))
im.save(sys.argv[1]); print('icon ok')
