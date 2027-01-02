# Icon mod Fix crash main quest: cuộn giấy quest vàng + dấu "!" + khiên xanh có dấu tick
import sys
from PIL import Image, ImageDraw
S = 512
im = Image.new('RGBA', (S, S), (0x1C, 0x16, 0x30, 255)); d = ImageDraw.Draw(im)
# cuộn giấy
d.rounded_rectangle([96, 90, 380, 430], 28, fill=(0xF2, 0xD7, 0x8E), outline=(0x8A, 0x5A, 0x1E), width=10)
d.ellipse([70, 60, 150, 140], fill=(0xC8, 0x94, 0x3C), outline=(0x8A, 0x5A, 0x1E), width=8)
d.ellipse([326, 380, 406, 460], fill=(0xC8, 0x94, 0x3C), outline=(0x8A, 0x5A, 0x1E), width=8)
# dấu chấm than
d.rounded_rectangle([214, 150, 262, 310], 20, fill=(0xD9, 0x3A, 0x2B))
d.ellipse([212, 334, 264, 386], fill=(0xD9, 0x3A, 0x2B))
# khiên + tick
cx, cy = 390, 390
d.polygon([(cx - 80, cy - 90), (cx + 80, cy - 90), (cx + 80, cy), (cx, cy + 95), (cx - 80, cy)], fill=(0x2F, 0x9E, 0x6E), outline=(0x1C, 0x16, 0x30))
d.line([(cx - 42, cy - 8), (cx - 10, cy + 26), (cx + 46, cy - 40)], fill=(0xFF, 0xFF, 0xFF), width=22, joint='curve')
im.save(sys.argv[1]); print('icon ok')
