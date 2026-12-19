"""Render the Jahan Net matte service family from original geometric reliefs.

Run from the repository root with Python 3.11+, Pillow, numpy and scipy.
Examples: python tools/render_jahan_clay.py --catalog build/v31/catalog-before.json --install
The catalog is a public projected service list, never a database connection.
"""
from __future__ import annotations
import argparse
import hashlib
import json
from math import cos, sin, pi
from pathlib import Path
import shutil
import zipfile

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageChops
from scipy.ndimage import distance_transform_edt, gaussian_filter

BLUE = "438cda"
DEEP = "2c527c"
ICE = "afcfe8"
WHITE = "eef6ff"
WARM = "ffb957"
MID = "72b1e6"
INK = "254467"
FAMILY = {}
N = 704
K = N / 100


def register(name, fa):
    def decorated(fn):
        FAMILY[name] = (fa, fn)
        return fn
    return decorated


def mask():
    return Image.new("L", (N, N))


def pt(v):
    return tuple(round(n * K) for n in v)


def box(x, y, w, h, r=0):
    a = mask()
    ImageDraw.Draw(a).rounded_rectangle(pt((x, y, x+w, y+h)), round(r*K), 255)
    return a


def oval(x, y, rx, ry=None):
    ry = rx if ry is None else ry
    a = mask()
    ImageDraw.Draw(a).ellipse(pt((x-rx, y-ry, x+rx, y+ry)), 255)
    return a


def merged(*masks):
    out = mask()
    for item in masks:
        out = ImageChops.lighter(out, item)
    return out


def cut(a, b):
    return ImageChops.subtract(a, b)


def rotate(m, angle, x=50, y=50):
    return m.rotate(angle, resample=Image.Resampling.BICUBIC, center=pt((x, y)))


def path(*segments, width=0, fillet=0):
    # Pairs are endpoints, groups of 4/6 are quadratic/cubic control points and endpoint.
    pts = []
    for s in segments:
        if len(s) == 2:
            pts.append(s)
            continue
        controls = [pts[-1]] + list(zip(s[::2], s[1::2]))
        for t in np.linspace(0, 1, 45)[1:]:
            p = controls
            while len(p) > 1:
                p = [(x*(1-t)+u*t, y*(1-t)+v*t) for (x,y),(u,v) in zip(p, p[1:])]
            pts.append(p[0])
    out = mask()
    draw = ImageDraw.Draw(out)
    if not width:
        draw.polygon([pt(v) for v in pts], 255)
    else:
        draw.line([pt(v) for v in pts], 255, round(width*K), joint='curve')
        for x,y in [pts[0],pts[-1]]:
            draw.ellipse(pt((x-width/2,y-width/2,x+width/2,y+width/2)),255)
    return soften(out, fillet) if fillet else out


def soften(m, r):
    return m.filter(ImageFilter.GaussianBlur(K*r)).point(lambda x: 255 if x > 123 else 0)


def star(x, y, r):
    return path(*[(x+sin(i*pi/5)*r*(.56 if i%2 else 1),
                   y-cos(i*pi/5)*r*(.56 if i%2 else 1)) for i in range(10)],fillet=r*.043)


def heart(x, y, r):
    return path((x, y-r*.48),
        (x-r*.36, y-r*1.07, x-r*1.04, y-r*.81, x-r*.97, y-r*.19),
        (x-r*.94, y+r*.2, x-r*.28, y+r*.77, x, y+r*.89),
        (x+r*.28, y+r*.77, x+r*.94, y+r*.2, x+r*.97, y-r*.19),
        (x+r*1.04, y-r*.81, x+r*.36, y-r*1.07, x, y-r*.48),fillet=r*.045)


def bubble(x, y, w, h, flip=False):
    tail = path((x+w*.17,y+h*.70),(x+w*.11,y+h*1.21),(x+w*.51,y+h*.86))
    result = soften(merged(box(x,y,w,h,min(w,h)*.36),tail),1.35)
    if flip:
        return ImageChops.offset(result.transpose(Image.Transpose.FLIP_LEFT_RIGHT), round((x*2+w-100)*K), 0)
    return result


class Studio:
    """Orthographic relief with a rounded bevel, diffuse key, fill and local contact shadows."""
    def __init__(self):
        self.canvas = Image.new('RGBA', (N, N))

    def add(self, shape, color=BLUE, radius=4, depth=2.1, softness=.8):
        # Shade a signed height field inside each independent sculpted part.
        # Only render the occupied region, leaving extra space for the bevel.
        b = shape.getbbox()
        if not b:
            raise ValueError('empty mesh')
        L,T,R,B = b[0]-5,b[1]-5,b[2]+5,b[3]+5
        shape = shape.crop((L,T,R,B))
        inside = np.asarray(shape) > 125
        z = distance_transform_edt(inside).astype('f')
        bevel = K * radius
        zone = np.clip(z / bevel, 0, 1)
        top = np.sqrt(1-(1-zone)**2)
        height = top * bevel + .44 * bevel * (1 - np.exp(-z/(bevel*1.8)))
        gy,gx = np.gradient(gaussian_filter(height, sigma=max(1.3,min(bevel*.10,K*1.05))))
        inv = 1 / np.sqrt(gx*gx + gy*gy + 1)
        d = (.43*gx+.68*gy+.59)*inv
        yy,xx = np.ogrid[0:inside.shape[0],0:inside.shape[1]]
        facing = (xx.astype('f') / inside.shape[1] * .34 + yy.astype('f') / inside.shape[0] * .66)
        tint = np.array(list(bytes.fromhex(color)), dtype='f')
        # Slate-tinted bounce on white clay, cool occlusion near turned edges.
        base = 1.02 - .145*facing + .25*(d-.53) - .07*(1-top)
        base = base[...,None]
        light = np.clip((d-.56)*.46 + (.55-facing)*.18,0,.34)[...,None]
        bounced = np.array([.75,.86,1.0],dtype='f')
        rgb = tint*base + light*(255-tint) + (1-top[...,None]) * (bounced-.88)*89
        # Broad softbox on the upper shoulder, with no specular stripe.
        rgb += np.maximum(0, (d-.6)*15)[...,None]
        layer = Image.fromarray(np.clip(rgb,0,255).astype('uint8'))
        layer.putalpha(shape)
        offset = round(depth*K)
        if self.canvas.getbbox() and softness:
            # Shadows are clipped to parts already present so the PNG stays transparent.
            shadow = mask()
            shadow.paste(shape,(L+round(offset*.42),T+round(offset*1.12)))
            shadow = shadow.filter(ImageFilter.GaussianBlur(K*softness*1.5))
            dark = Image.new('RGBA',self.canvas.size,(17,46,84,255))
            alpha = self.canvas.getchannel('A')
            self.canvas = Image.composite(dark,self.canvas,shadow.point(lambda x: round(x*.34)))
            self.canvas.putalpha(alpha)
        if offset:
            side = Image.new('RGBA',shape.size,tuple(int(x) for x in tint*np.array([.56,.64,.75])))
            side.putalpha(shape)
            for dy in range(offset,0,-max(1,round(K*.44))):
                self.canvas.alpha_composite(side,(L+round(dy*.42), T+dy))
        self.canvas.alpha_composite(layer,(L,T))

    def finish(self):
        art = self.canvas.rotate(6,resample=Image.Resampling.BICUBIC,expand=True)
        art = art.crop(art.getbbox())
        # Normalize optical mass across a globe, a handset and a thin glyph.
        w,h = art.size
        area = np.asarray(art.getchannel('A')).sum() / 255
        scale = min(436/max(w,h), (115000/area)**.5)
        w,h = round(w*scale),round(h*scale*.962)
        art = art.resize((w,h),Image.Resampling.LANCZOS)
        out = Image.new('RGBA',(512,512))
        shadow = Image.new('L',out.size)
        y = 246 + h//2
        ImageDraw.Draw(shadow).ellipse((256-w*.36,y-18,256+w*.36,y+13),77)
        out.paste((41,75,115,255),(0,0,512,512),shadow.filter(ImageFilter.GaussianBlur(14)))
        out.alpha_composite(art, ((512-w)//2,246-h//2))
        return out


def badge(s,x,y,r,symbol='plus',color=WARM):
    s.add(oval(x,y,r),color,r*.40,2)
    if symbol=='plus':
        m=merged(box(x-r*.59,y-r*.122,r*1.18,r*.244,r*.12),
                 box(x-r*.122,y-r*.59,r*.244,r*1.18,r*.12))
    elif symbol=='star':
        m=star(x,y,r*.73)
    elif symbol=='check':
        m=path((x-r*.48,y),(x-r*.12,y+r*.31),(x+r*.48,y-r*.31),width=r*.23)
    else:
        m=symbol
    s.add(m,WHITE,r*.13,.68,.54)


def globe(s,x,y,r):
    s.add(oval(x,y,r), BLUE,r,2)
    def coord(u,v):return (x+r*u,y+r*v)
    ring=cut(oval(x,y,r*.47,r*.958),oval(x,y,r*.47-r*.095,r*.86))
    lines = [path(coord(-.96,0),coord(.96,0),width=.09*r),ring]
    for sign in [-1,1]:
        lines.append(path(coord(-.817,sign*.54),(*coord(0,sign*.35),*coord(.817,sign*.54)),width=.081*r))
    s.add(merged(*lines),WHITE,r*.055,.44,.5)


def handset(x=0,y=0,k=1):
    coords = [(11,23),(10,13,23,6,30,11),(41,26),(44,31,42,36,38,39),(33,43),
              (38,55,47,63,57,67),(62,61),(66,56,71,56,76,59),(90,70),
              (96,76,86,92,76,91),(43,87,14,58,11,23)]
    return path(*(tuple((x if i%2==0 else y)+k*a for i,a in enumerate(seg)) for seg in coords),fillet=1.2)


def mobile(s,x,y,w=49,h=77):
    s.add(box(x,y,w,h,10),DEEP,5,3)
    s.add(box(x+4,y+4,w-8,h-8,7),WHITE,3,.8)
    s.add(box(x+w*.33,y+5,w*.34,4,2),DEEP,1.8,.5)
    s.add(box(x+w*.36,y+h-10,w*.28,2.9,1.45),BLUE,1,.48)


@register("internet","انترنت")
def internet(s):
    globe(s,47,45,37)
    badge(s,75,72,18,
          merged(path((75,62),(75,79),width=4.5),path((67,72),(75,80),(83,72),width=4.5)))


@register("voice","مکالمه")
def voice(s):
    s.add(handset(),BLUE,10,3.1)
    s.add(path((57,31),(68,32,72,36,73,47),width=8),MID,4,1.8)
    s.add(path((57,13),(79,15,90,26,91,47),width=8),WARM,4,1.8)


@register("sms","پیامک")
def sms(s):
    s.add(bubble(8,10,60,46),ICE,8,2.9)
    s.add(bubble(20,25,71,53,True),BLUE,9,3.1)
    s.add(merged(*(oval(x,51,5.4) for x in [38,55.5,73])),WHITE,5,1.1)


@register("social","شبکه‌های اجتماعی")
def social(s):
    s.add(bubble(8,10,69,57),BLUE,9,3)
    s.add(heart(42,38,19),WHITE,6,1.2)
    s.add(oval(73,62,17),ICE,8,2)
    s.add(merged(oval(73,55,5.2),box(63,62,20,11,5)),DEEP,4.5,1.25)


@register("recharge","کردیت مبایل")
def recharge(s):
    mobile(s,19,8,50,78)
    s.add(path((46,24),(31,48),(42,48),(38,65),(58,38),(47,38),(52,24),fillet=1.3),BLUE,3,1.3)
    badge(s,73,71,18)


@register("wifi","وای‌فای")
def wifi(s):
    for span,cy,r,col in [(37,37,12,BLUE),(24,54,9,MID),(11,70,5,BLUE)]:
        s.add(path((50-span,cy),(50,cy-2*r,50+span,cy),width=10.5),col,5.2,2.3)
    s.add(oval(50,83,7.5),WARM,7.5,1.1)


@register("gift","گیفت کارت")
def gift(s):
    for left in [True,False]:
        dx=1 if left else -1
        m=path((50,34),(50-dx*39,35,50-dx*26,2,50-dx*12,14),(50-dx*4,19,50,34),fillet=1.5)
        s.add(m,WARM,5,1.9)
    s.add(box(15,36,70,50,9),BLUE,6,3)
    s.add(box(10,30,80,17,5),MID,5,2.9)
    s.add(merged(box(42,30,16,57,3),box(39,26,22,13,6)),WARM,4,1.6)


@register("international","شارژ بین‌المللی")
def international(s):
    globe(s,39,40,32)
    mobile(s,50,27,37,60)
    s.add(merged(box(58,54,21,5,2.5),box(66,46,5,21,2.5)),BLUE,2,1)


@register("global_call","تماس بین‌المللی")
def global_call(s):
    globe(s,56,38,31)
    s.add(handset(0,17,.83),DEEP,7,2.8)


@register("free_call","تماس رایگان")
def free_call(s):
    s.add(handset(),BLUE,10,3)
    badge(s,69,31,20,'check')


@register("imo","الماس ایمو")
def imo(s):
    s.add(bubble(9,9,75,61),BLUE,10,3)
    s.add(merged(*(oval(x,37,5.2) for x in [28,45,62])),WHITE,5,1.2)
    crystal(s,66,67,.63)


def crystal(s,x,y,k):
    def m(*pairs):
        return path(*[(x+u*k,y+v*k) for u,v in pairs],fillet=1.25*k)
    s.add(m((-40,-9),(-24,-30),(24,-30),(40,-9),(0,33)),ICE,6*k,3*k)
    s.add(m((-40,-9),(40,-9),(0,33)),BLUE,3.5*k,1*k)
    s.add(m((-16,-9),(16,-9),(0,33)),MID,2.3*k,.5*k,.2)
    s.add(m((-16,-9),(0,-30),(16,-9)),WHITE,3*k,.48*k,.2)


@register("freefire","جم فری‌فایر")
def freefire(s):
    crystal(s,49,51,1.04)
    s.add(star(76,17,12),WARM,3.2,1.4)


@register("likee","لایکی")
def likee(s):
    s.add(heart(48,47,40),BLUE,12,3.7)
    s.add(heart(48,47,22),WHITE,6.5,1.3)
    badge(s,76,72,14,'star')


@register("pubg","UC پابجی")
def pubg(s):
    shell = merged(oval(47,44,36,33),box(11,41,72,23,7))
    s.add(shell,BLUE,15,3.7)
    s.add(box(9,38,76,26,9),DEEP,7,2.6)
    s.add(box(18,43,58,13,5),ICE,4,1.7)
    s.add(box(10,56,18,21,5),BLUE,5,2)
    badge(s,71,70,18,'star')


@register("games","بازی‌ها")
def games(s):
    body=path((11,46),(16,19,28,19,43,25),(57,25),(72,19,84,19,89,46),
              (97,82,88,90,67,68),(33,68),(12,90,3,82,11,46),fillet=2)
    s.add(body,BLUE,10,3)
    s.add(merged(box(18,43,24,7,3.5),box(26.5,34.5,7,24,3.5)),WHITE,3,1.2)
    s.add(oval(65,50,5.5),ICE,5.5,.7)
    s.add(oval(77,39,5.5),WARM,5.5,.7)


@register("cod","CP کالاف")
def cod(s):
    mask1=path((50,6),(86,19),(83,59,77,75,50,90),(23,75,17,59,14,19),fillet=3)
    s.add(mask1,DEEP,8,3)
    for y,col in [(27,WHITE),(44,WARM)]:
        s.add(path((31,y),(50,y+12),(69,y),width=9),col,4,1.4)


@register("stars","استار تلگرام")
def stars(s):
    s.add(star(48,48,43),BLUE,9,3.6)
    s.add(plane(48,48,.47),WHITE,2.6,1.4)


def plane(x,y,k):
    return path(*[(x+a*k,y+b*k) for a,b in [(-40,0),(37,-32),(23,32),(-4,13),(18,-13),(-14,8)]],fillet=max(1.15,2.35*k))


@register("premium","پریمیوم تلگرام")
def premium(s):
    s.add(oval(46,46,36),BLUE,11,3)
    s.add(plane(46,46,.71),WHITE,3,1.6)
    s.add(star(75,71,21),WARM,4.3,2)


@register("happy","سکه هپی")
def happy(s):
    s.add(oval(48,46,38),BLUE,9,3)
    s.add(oval(48,46,29),ICE,6,1.9)
    s.add(merged(oval(37,40,4.6,6),oval(59,40,4.6,6)),DEEP,4,1)
    s.add(path((35,54),(48,69,61,54),width=5),DEEP,2.3,.7)


@register("tiktok","سکه تیک‌تاک")
def tiktok(s):
    s.add(oval(48,46,38),BLUE,9,3)
    s.add(oval(48,46,29),MID,5,1.4)
    music=merged(oval(40,57,10.5,9.5),box(42,24,9,33,4.5),
                 path((47,28),(51,36,56,38,63,38),width=9))
    s.add(soften(music,1.05),WHITE,4,1.5)


@register("tools","ابزارهای آنلاین")
def tools(s):
    outside=merged(oval(47,46,30),*(rotate(box(39,7,16,78,4),i*45,47,46) for i in range(4)))
    s.add(cut(soften(outside,1.2),oval(47,46,13)),BLUE,6.2,3)
    badge(s,73,71,16,'check')


@register("digital","خدمات دیجیتالی")
def digital(s):
    for i,(x,y,col) in enumerate([(11,10,BLUE),(51,10,ICE),(11,50,DEEP),(51,50,MID)]):
        tile=box(x,y,34,34,10)
        if i==1:tile=rotate(tile,14,x+17,y+17)
        s.add(tile,col,7,2.7)


def document(s):
    s.add(box(18,11,61,74,10),ICE,7,3)
    s.add(box(22,14,53,66,7),WHITE,4,1.15)
    s.add(box(34,7,29,15,5),BLUE,4,1.7)


@register("orders","سفارش‌ها")
def orders(s):
    document(s)
    s.add(merged(box(30,33,37,6,3),box(30,47,29,6,3),box(30,61,18,6,3)),BLUE,2.8,.9)
    badge(s,72,70,17,'check')


@register("receipt","رسید")
def receipt(s):
    s.add(box(14,15,62,72,9),BLUE,6,3)
    s.add(box(20,9,62,72,9),WHITE,6,2)
    s.add(merged(box(30,25,41,6,3),box(30,39,32,6,3),box(30,54,41,6,3)),DEEP,2.8,1)
    s.add(merged(*(oval(x,70,2.7) for x in (33,45,57,69))),MID,2.6,.65)


@register("report","گزارش مالی")
def report(s):
    document(s)
    for x,h,c in [(30,17,MID),(44,28,BLUE),(58,39,DEEP)]:
        s.add(box(x,68-h,10,h,4),c,4,1.8)


@register("wallet","کیف پول")
def wallet(s):
    s.add(rotate(box(19,13,62,41,7),14,50,33),ICE,5,2.6)
    s.add(rotate(box(29,20,46,26,6),14,50,33),WHITE,4,1.4)
    s.add(box(9,29,77,54,11),BLUE,7,3)
    s.add(box(53,43,38,24,8),DEEP,5,2.5)
    s.add(oval(65,55,5),WARM,5,.8)


def arrow(x,y,length,side=1):
    return merged(box(x if side==1 else x-length,y-5.5,length,11,5.5),
                  path((x+(length-15)*side,y-14),(x+length*side,y),
                       (x+(length-15)*side,y+14),width=11))


@register("transactions","تراکنش‌ها")
def transactions(s):
    s.add(arrow(14,28,68),BLUE,5,2.3)
    s.add(arrow(84,67,68,-1),DEEP,5,2.3)


@register("transfer","حواله")
def transfer(s):
    s.add(box(9,13,72,48,9),BLUE,6,3)
    s.add(oval(45,37,15),WHITE,6,1.4)
    s.add(oval(45,37,8),MID,4,1)
    s.add(merged(box(18,29,5,16,2.5),box(67,29,5,16,2.5)),ICE,2.4,.92)
    s.add(arrow(26,72,59),DEEP,5,2.1)

# Legacy IDs are read from a catalog projection, never guessed from arbitrary titles.
KNOWN = {
    "svc_jn_pubg":"pubg", "svc_jn_internet":"internet", "svc_jn_sms":"sms",
    "svc_jn_voice":"voice", "svc_jn_freefire":"freefire", "svc_jn_digital":"digital",
    "svc_jn_tiktok":"tiktok", "svc_jn_intl":"international", "svc_jn_gift":"gift",
}
LOCAL_NAMES = {"الماس ایمو":"imo", "کردیت مبایل افغانستان":"recharge"}


def write_outputs(args):
    out = args.out
    for sub in ["png","webp"]:
        (out/sub).mkdir(parents=True,exist_ok=True)
    root = Path(__file__).resolve().parents[1]
    app,web = root/"app/src/main/res/drawable-nodpi",root/"backend/web/assets"
    manifest = {"fallback":"jn_digital.webp","service_ids":{},"files":{},
                "priority":["custom panel artwork","service illustration","fallback"]}
    if args.catalog:
        for service in json.loads(args.catalog.read_text(encoding="utf-8-sig"))["services"]:
            code=KNOWN.get(service["id"]) or LOCAL_NAMES.get(service["name"],"digital")
            manifest["service_ids"][service["id"]]={
                "title":service["name"],"file":f"jn_{code}.webp",
                "custom_override":(service.get("image_key") or "").startswith("np_media_")}
    for name,(label,fn) in FAMILY.items():
        key="jn_"+name
        png,webp=out/"png"/(key+".png"),out/"webp"/(key+".webp")
        if not args.reuse or not png.is_file():
            studio=Studio()
            fn(studio)
            result=studio.finish()
            result.save(png,optimize=True)
            result.save(webp,quality=89,method=6,alpha_quality=94)
        for target in [png,webp]:
            with Image.open(target) as check:
                assert check.size==(512,512) and check.mode=="RGBA"
                assert check.getchannel("A").getextrema()==(0,255)
                assert check.getpixel((0,0))[3]==0 and check.getpixel((511,511))[3]==0
        manifest["files"][key]={"label":label,"png":"png/"+png.name,"webp":"webp/"+webp.name,
                                "sha256":hashlib.sha256(webp.read_bytes()).hexdigest()}
        if args.install:
            for location in [app,web]:
                shutil.copyfile(webp,location/webp.name)
                assert (location/webp.name).read_bytes()==webp.read_bytes()
        print(key,webp.stat().st_size,flush=True)
    assert all((out/"webp"/v["file"]).exists() for v in manifest["service_ids"].values())
    (out/"mapping.json").write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    for size,filename in [(139,"preview.png"),(48,"phone-48.png")]:
        pitch = size+35
        columns=7
        rows=(len(FAMILY)+columns-1)//columns
        sheet=Image.new("RGB",(pitch*columns+24,(pitch+16)*rows+24),"#f1f6fb")
        draw=ImageDraw.Draw(sheet)
        font=ImageFont.truetype(str(root/"app/src/main/res/font/inter.ttf"),15 if size>50 else 10)
        for index,name in enumerate(FAMILY):
            x=12+(index%columns)*pitch
            y=12+(index//columns)*(pitch+16)
            draw.rounded_rectangle((x+3,y+3,x+pitch-3,y+pitch+13),12,fill="#ffffff")
            with Image.open(out/"webp"/("jn_"+name+".webp")) as image:
                tile=image.resize((size,size),Image.Resampling.LANCZOS)
                sheet.paste(tile,(x+(pitch-size)//2,y+12),tile)
            draw.text((x+pitch//2,y+pitch-8),name.replace("_"," "),fill="#2d5076",anchor="mm",font=font)
        sheet.save(out/filename,optimize=True)
    (out/"README.fa.md").write_text(
        "# نشان‌های جهان نت، ساخت ۳۱\n\n"
        "۲۸ تصویر مستقل از خانوادهٔ سه‌بعدی مات، با پس‌زمینهٔ شفاف و اندازهٔ ۵۱۲ × ۵۱۲ پیکسل.\n\n"
        "پیش‌نمایش [همهٔ تصاویر](preview.png) و [نمای ۴۸ پیکسلی](phone-48.png) از روی فایل WebP تولید شده‌اند. "
        "نمای دوم نمونهٔ مقیاس است و عکس دستگاه نیست.\n\n"
        "در [نگاشت](mapping.json)، بخش service_ids شناسه‌های واقعی خدمات و بخش files برچسب، مسیر PNG، WebP و هش WebP را دارد. "
        "تصویر انتخاب‌شده در پنل اولویت دارد. تصویر پیش‌فرض jn_digital.webp است. "
        "نشان‌های شبکه و پرچم‌ها جدا از این خانواده حفظ شده‌اند. "
        "نشان‌های خدمات دیجیتال تصویر مفهومی هستند. وجود تصویر به معنای فعال بودن فروش نیست.\n", encoding="utf-8")
    with zipfile.ZipFile(out.with_suffix(".zip"),"w",zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for f in sorted(out.rglob("*")):
            if f.is_file() and f.suffix in {".png",".webp",".json",".md"}:
                z.write(f,f.relative_to(out.parent))
    print("Verified",len(FAMILY),"illustrations,",len(manifest["service_ids"]),"service IDs")


if __name__=="__main__":
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--out",type=Path,default=Path("delivery/Jahan-Net-Release-31/Icons"))
    ap.add_argument("--catalog",type=Path)
    ap.add_argument("--install",action="store_true",help="Copy verified WebP resources into Android and web")
    ap.add_argument("--reuse",action="store_true",help="Repackage existing renders, e.g. after mapping updates")
    write_outputs(ap.parse_args())
