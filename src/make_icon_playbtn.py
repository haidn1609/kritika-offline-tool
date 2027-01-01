# Icon mod Play button: nền gradient xanh lá -> tím, nút play + chấm trạng thái
import sys; sys.path.insert(0,'D:/game/_jf_work/modtool')
from PIL import Image, ImageDraw
S=512
def grad(w,h,c1,c2):
    im=Image.new('RGB',(w,h)); px=im.load()
    for y in range(h):
        for x in range(w):
            t=(x+y)/(w+h); px[x,y]=tuple(int(c1[i]+(c2[i]-c1[i])*t) for i in range(3))
    return im
im=grad(S,S,(56,200,170),(110,90,240)).convert('RGBA'); d=ImageDraw.Draw(im)
d.rounded_rectangle((86,150,426,362),radius=60,fill=(255,255,255,245))
d.polygon([(206,196),(206,316),(310,256)],fill=(64,70,120))
d.ellipse((350,300,450,400),fill=(255,90,90),outline=(255,255,255),width=14)
d.rectangle((376,344,424,356),fill=(255,255,255))
im.save(sys.argv[1]); print('icon ok')
