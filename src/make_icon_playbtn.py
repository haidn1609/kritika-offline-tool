# Icon mod Play button: giống nút Play của launcher (gradient #60DECA -> #A4F7D2, tam giác + chữ Play màu tối)
import sys
from PIL import Image, ImageDraw, ImageFont
S=512
im=Image.new('RGB',(S,S)); px=im.load()
c1,c2=(0x60,0xDE,0xCA),(0xA4,0xF7,0xD2)
for y in range(S):
    for x in range(S):
        t=min(1,max(0,(x+y*0.4)/(S*1.4))); px[x,y]=tuple(int(c1[i]+(c2[i]-c1[i])*t) for i in range(3))
im=im.convert('RGBA'); d=ImageDraw.Draw(im)
f=None
for fn in ['C:/Windows/Fonts/msyhbd.ttc','C:/Windows/Fonts/segoeuib.ttf','C:/Windows/Fonts/arialbd.ttf']:
    try: f=ImageFont.truetype(fn,118); break
    except Exception: pass
txt='Play'; bb=d.textbbox((0,0),txt,font=f); tw,th=bb[2]-bb[0],bb[3]-bb[1]
tri=78; gap=34; total=tri*0.82+gap+tw; x0=(S-total)/2; cy=S/2
d.polygon([(x0,cy-tri/2),(x0,cy+tri/2),(x0+tri*0.82,cy)],fill=(0x0E,0x35,0x38))
d.text((x0+tri*0.82+gap-bb[0], cy-th/2-bb[1]), txt, font=f, fill=(0x08,0x24,0x29))
im.save(sys.argv[1]); print('icon ok')
