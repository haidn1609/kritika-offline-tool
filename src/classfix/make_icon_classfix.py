# Icon mod Fix class changer: hai thanh kiếm bắt chéo + mũi tên lên cấp + huy hiệu sửa lỗi
import sys
from PIL import Image, ImageDraw
S = 512
im = Image.new('RGBA', (S, S), (0x2A, 0x1B, 0x3A, 255)); d = ImageDraw.Draw(im)
BLADE, HILT = (0xE8, 0xEC, 0xF4), (0xC9, 0x8A, 0x2B)
def sword(x0, y0, x1, y1, gx, gy):
    d.line([(x0, y0), (x1, y1)], fill=BLADE, width=34)              # lưỡi
    d.line([(gx - 46, gy + 46 * (1 if x1 > x0 else -1) * -1), (gx + 46, gy - 46 * (1 if x1 > x0 else -1) * -1)], fill=HILT, width=26)  # chắn tay
sword(110, 110, 330, 330, 300, 300)
sword(402, 110, 182, 330, 212, 300)
d.line([(330, 330), (380, 380)], fill=HILT, width=30)
d.line([(182, 330), (132, 380)], fill=HILT, width=30)
# mũi tên lên (đổi class)
d.polygon([(256, 60), (316, 140), (276, 140), (276, 210), (236, 210), (236, 140), (196, 140)], fill=(0xFF, 0xD2, 0x4A))
# huy hiệu sửa lỗi
cx, cy, R = S - 110, S - 110, 86
d.ellipse([cx - R, cy - R, cx + R, cy + R], fill=(0x2F, 0x9E, 0x6E), outline=(0x2A, 0x1B, 0x3A), width=10)
d.line([(cx - 42, cy + 2), (cx - 10, cy + 36), (cx + 46, cy - 34)], fill=(0xFF, 0xFF, 0xFF), width=22, joint='curve')
im.save(sys.argv[1]); print('icon ok')
