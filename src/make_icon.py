# Vẽ icon EngSub + icon exe
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import sys
S=512
def grad(w,h,c1,c2):
    im=Image.new('RGB',(w,h)); px=im.load()
    for y in range(h):
        for x in range(w):
            t=(x+y)/(w+h); px[x,y]=tuple(int(c1[i]+(c2[i]-c1[i])*t) for i in range(3))
    return im
def font(sz,bold=True):
    for f in (['C:/Windows/Fonts/segoeuib.ttf','C:/Windows/Fonts/arialbd.ttf'] if bold else ['C:/Windows/Fonts/segoeui.ttf']):
        try: return ImageFont.truetype(f,sz)
        except Exception: pass
    return ImageFont.load_default()
def engsub():
    im=grad(S,S,(124,92,246),(64,168,255)).convert('RGBA')
    d=ImageDraw.Draw(im)
    # bong bóng chat
    sh=Image.new('RGBA',(S,S),(0,0,0,0)); sd=ImageDraw.Draw(sh)
    sd.rounded_rectangle((92,118,420,350),radius=60,fill=(30,20,80,90)); sd.polygon([(150,340),(140,430),(240,345)],fill=(30,20,80,90))
    sh=sh.filter(ImageFilter.GaussianBlur(14)); im.alpha_composite(sh,(0,10))
    d.rounded_rectangle((92,110,420,340),radius=60,fill='white'); d.polygon([(150,330),(138,420),(240,336)],fill='white')
    f=font(150); t='EN'; bb=d.textbbox((0,0),t,font=f)
    d.text((256-(bb[2]-bb[0])/2-bb[0],225-(bb[3]-bb[1])/2-bb[1]),t,font=f,fill=(103,80,232))
    # gạch phụ đề
    d.rounded_rectangle((150,384,362,404),radius=10,fill=(255,255,255,210))
    d.rounded_rectangle((190,420,322,440),radius=10,fill=(255,255,255,150))
    return im
def wrench():
    im=grad(S,S,(103,80,232),(150,110,255)).convert('RGBA'); d=ImageDraw.Draw(im)
    f=font(230); t='M'; bb=d.textbbox((0,0),t,font=f)
    d.text((256-(bb[2]-bb[0])/2-bb[0],256-(bb[3]-bb[1])/2-bb[1]),t,font=f,fill='white')
    return im
def rounded(im,r):
    m=Image.new('L',im.size,0); ImageDraw.Draw(m).rounded_rectangle((0,0,im.size[0]-1,im.size[1]-1),radius=r,fill=255)
    o=im.copy(); o.putalpha(m); return o
engsub().save(sys.argv[1])
rounded(engsub(),110).save(sys.argv[2],sizes=[(256,256),(128,128),(64,64),(48,48),(32,32),(16,16)])
