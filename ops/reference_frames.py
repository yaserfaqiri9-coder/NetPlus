"""Inventory supplied desktop originals and compare native Android content in sRGB.

Usage: python ops/reference_frames.py SOURCE_DIRECTORY PRIVATE_OUTPUT [--renders DIRECTORY]
Keep PRIVATE_OUTPUT outside the source tree. Reference crops and overlays can contain personal data.
"""
import argparse
import csv
import hashlib
import io
import json
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageCms
from scipy import ndimage
from reference_landmarks import details, edge_report, masked_comparison, PRIVATE_VALUES

FRAME = (670, 87, 1250, 1040)
OPTIONAL_IDS = {2063}
# Guide rectangles are search windows. Pixel runs and connected-component boxes below
# are measured on the decoded PNG, including the modal background.
STATES = {}
def state(ids, route, native, role, label, components):
    for ident in ids:
        STATES[ident] = dict(route=route, native=native, role=role, state=label, regions=components)

def box(name, x, y, w, h):
    return (name, x, y, w, h)

header = box("header",0,0,580,56)
nav = box("navigation",16,871,548,64)
def form(names, ys):
    return [box(name,24,y,532,54) for name,y in zip(names,ys)]

state([2039,2040],"/auth/register","RouteRegister / CustomerApplication","guest","register, email populated",form(["نام و نام خانوادگی","شماره تماس","ایمیل","نام کاربری","کد معرف","پین کد","رمز عبور را وارد کنید","رمز عبور را تکرار کنید"],[80,150,220,290,360,430,500,658])+[box("رمز عبور شامل",24,554,532,104),box("ثبت نام",24,752,532,42)])
state([2041],"/auth","welcome → RouteLogin / RouteRegister / RouteGuestStore","guest","welcome",[box("brand",195,254,190,181),box("welcome",62,439,456,48)]+[box(n,88,y,404,h) for n,y,h in [("ورود",495,42),("ثبت نام با موبایل",549,42),("Sign in with Google",603,42),("ورود مهمان",661,46)]]+[box("ارتباط با پشتیبانی",218,719,144,96)])
banner=box("بسته‌های بین الملل",24,80,532,104)
state([2042],"/categories","RouteServices","guest","loading",[banner,box("spinner",250,208,80,72),box("در حال بارگذاری",160,320,260,56)])
state([2043],"/categories","RouteServices","guest","top",[banner]+[box(f"group {j+1}",24,y,532,h) for j,(y,h) in enumerate([(194,220),(418,250),(674,279)])])
for i,operator in [(2044,"اتصالات"),(2045,"افغان بیسیم"),(2046,"روشن"),(2047,"روشن + انتخاب نوع شارژ")]:
    state([i],"/categories/6/is-operator","RouteInternetPackages","guest",operator,[box("operators",24,80,532,64),box("شماره تماس",24,164,532,68),box("مشاهده محصولات",24,831,532,42)]+([box("انتخاب نوع شارژ",50,367,480,220)] if i==2047 else []))
state([2048,2049],"/categories/6/is-operator/products/6","RouteInternetPackages / guest storefront","guest","Roshan all",[box("periods",19,80,545,36)]+[box(f"offer {j+1}",24,124+159*j,532,min(143,953-124-159*j)) for j in range(6)])
STATES[2049]=dict(STATES[2049],state="guest login dialog",regions=STATES[2049]["regions"]+[box("ورود به حساب",50,386,480,182)])
for i in [2050,2051,2052,2064]:
    rows=i!=2064
    parts=[box("balance",16,64,548,222),box("stories",16,308,548,94),nav,box("products",24,483 if rows else 425,532,303)]
    if rows:parts.append(box("reports and accounting",16,418,548,42))
    if i==2051:parts.append(box("گزارش های فروش",50,250,480,454))
    if i==2052:parts.append(box("پین کد",50,385,480,183))
    state([i],"/","RouteHome","account",{2050:"with reports",2064:"without reports",2051:"report dialog",2052:"PIN dialog"}[i],parts)
state([2053],"/categories","RouteServices","account","scrolled",[box("شبکه های اجتماعی",24,92,532,290),box("محصولات دیگر",24,383,532,570),nav])
state([2054],"/history","RouteTransactions","account","empty search",form(["شماره تلفن","آدرس و مقادیر"],[208,278])+[box("dates",24,80,532,112),box("جستجو",24,348,532,42),box("empty",24,406,532,370),nav])
state([2055],"/menu","RouteMenu","account","user menu",[box("menu row "+str(j+1),24,80+64*j+(16 if j>=9 else 0),532,64) for j in range(12)]+[nav])
state([2056],"/access","reference fixture","account","bronze current",[box("سطح برنزی",24,96,532,184),box("سطح نقره‌ای",24,354,532,184),box("سطح طلایی",24,608,532,248)])
state([2057],"/profile","RouteProfile","account","read-only",[box("username",24,80,532,48),box("full name",24,146,532,64)])
state([2058,2059],"/wallet/charge","RouteAddBalance","account","charge empty",[box("balance",16,80,548,118),box("amount",16,222,548,58),box("presets",16,304,548,48),box("limits",24,668,532,96),box("gateway",29,773,522,42),box("referrer",29,831,522,42)])
state([2060,2061],"/my-account?filter=creditor","reference fixture","account","creditor empty",[box("balance",24,80,532,60),box("جستجو",24,156,532,56),box("filter / statement",24,228,532,42),box("empty state",184,374,210,261),box("حساب جدید",145,895,290,42)])
STATES[2061]=dict(STATES[2061],state="focused name / new account",regions=STATES[2061]["regions"]+[box("ساخت حساب جدید",50,306,480,342)])
state([2062,2063],"/transactions/withdraws/add","reference fixture","account","withdraw Toman",[box("currency",24,112,532,50),box("balance",24,174,532,42)]+form(["مقدار","شماره کارت مقصد","نام گیرنده"],[222,296,370])+[box("توضیحات",24,444,532,102),box("ثبت",16,895,548,42)])
STATES[2063]=dict(STATES[2063],state="customer search dialog (supplement)",regions=STATES[2063]["regions"]+[box("جستجوی مشتری",50,191,480,571)])
state([2065],"/wallet","RouteWallet","account","wallet empty",[box("balance",24,96,532,216),box("کارتهای بانکی من",24,328,532,42),box("تراکنش ها / فیلتر",24,386,532,42),box("empty",184,533,212,251)])
state([2066],"/wallet/exchange","reference fixture","account","USD → TRY",[box("currency "+str(j),24,y,532,58) for j,y in enumerate([125,195,265,335])]+[box("destinations",24,466,532,38),box("amount",24,569,532,55)])

def area(mask):
    ys,xs=np.nonzero(mask)
    if not xs.size:return None
    return [int(xs.min()),int(ys.min()),int(xs.max()-xs.min()+1),int(ys.max()-ys.min()+1)]

def components(mask):
    labels,count=ndimage.label(mask)
    return [[b.start,a.start,b.stop-b.start,a.stop-a.start] for obj in ndimage.find_objects(labels) if obj for a,b in [obj]]

def source_bytes(root, archive, ident):
    for ext in ("png", "webp"):
        name=f"Screenshot ({ident}).{ext}"
        if (root/name).is_file():
            return (root/name).read_bytes(), name
        members=[entry for entry in archive.namelist() if Path(entry).name == name]
        if len(members)>1:
            raise ValueError(f"Ambiguous archive entries for {name}")
        if members:
            return archive.read(members[0]), name
    raise FileNotFoundError(f"No supplied screenshot for {ident}")

def load_source(root, archive, ident):
    data,name=source_bytes(root,archive,ident)
    im=Image.open(io.BytesIO(data))
    if im.size!=(1920,1080):raise ValueError(f"Unexpected desktop dimensions for {ident}")
    if profile:=im.info.get("icc_profile"):
        im=ImageCms.profileToProfile(im,ImageCms.ImageCmsProfile(io.BytesIO(profile)),ImageCms.createProfile("sRGB"),outputMode="RGB")
    return im.convert("RGB").crop(FRAME),hashlib.sha256(data).hexdigest(),name

def main():
    p=argparse.ArgumentParser();p.add_argument("source",type=Path);p.add_argument("output",type=Path);p.add_argument("--renders",type=Path)
    a=p.parse_args()
    if a.output.resolve().is_relative_to(Path(__file__).resolve().parents[1]):
        p.error("use a private output outside the project")
    a.output.mkdir(exist_ok=True,parents=True)
    summary=[];manifest={};optional_missing=[]
    with zipfile.ZipFile(a.source/"Screenshots.zip") as archive:
        excluded=[]
        for ident,title in [(1586,"money and counterparties"),(1587,"goods and sales"),(1588,"controls and documents"),(1621,"local finance")]:
            raw,name=source_bytes(a.source,archive,ident)
            excluded.append(dict(id=ident,product="Mashal",state=title,source=name,dimensions=Image.open(io.BytesIO(raw)).size,sha256=hashlib.sha256(raw).hexdigest()))
        (a.output/"excluded-mashal.json").write_text(json.dumps(excluded,indent=2),encoding="utf-8")
        for ident,s in sorted(STATES.items()):
            try:
                im,sha,name=load_source(a.source,archive,ident)
            except FileNotFoundError:
                if ident not in OPTIONAL_IDS:
                    raise
                optional_missing.append(ident)
                continue
            folder=a.output/str(ident);folder.mkdir(exist_ok=True);im.save(folder/"reference.png")
            pixels=np.asarray(im);rgb=pixels.astype(int)
            children=details(ident)
            regions=[header,*s["regions"],*[r[:5] for r in children]]
            assets=[dict(name=n,box=[x,y,w,h],resource=res) for n,x,y,w,h,res in children if res]
            meta=dict(s,sha256=sha,source=name,test_id=f"afghan_{ident}",crop=FRAME,regions=regions,artwork=assets,
                font="IRANSansXFaNum reported in reference web CSS; the raster does not establish native Android font, size or weight",
                navy_ink_boxes=components(np.all(rgb==[0,25,107],axis=2)),
                surfaces={color:components(np.all(rgb==[int(color[i:i+2],16) for i in (0,2,4)],axis=2)) for color in ["F3F5F9","F6F6F6","002CBB","3356C9"]})
            manifest[ident]=meta
            row=[ident,s["route"],s["state"],"","","","","","",""]
            if a.renders:
                render=Image.open(a.renders/f"{ident}.png").convert("RGB")
                if render.size!=im.size:raise ValueError((ident,render.size))
                render.save(folder/"render.png")
                diff=np.any(pixels!=np.asarray(render),axis=2)
                changed=int(np.count_nonzero(diff))
                Image.blend(im,render,.5).save(folder/"overlay.png")
                Image.fromarray(np.where(diff[:,:,None],[236,0,108],[255,255,255]).astype("uint8")).save(folder/"diff.png")
                result=[]
                for name,x,y,w,h in regions:
                    block=diff[y:y+h,x:x+w];bb=area(block)
                    if bb:bb[0]+=x;bb[1]+=y
                    result.append(dict(component=name,window=[x,y,w,h],different=int(block.sum()),bbox=bb))
                (folder/"components.json").write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding="utf-8")
                measured=edge_report(pixels,np.asarray(render))
                (folder/"edges.json").write_text(json.dumps(measured),encoding="utf-8")
                shifts=[abs(n) for rec in measured if rec["delta_ltrb"] for n in rec["delta_ltrb"]]
                masked,mask=masked_comparison(ident,pixels,np.asarray(render),diff)
                Image.fromarray(np.uint8(mask)*255).save(folder/"private-mask.png")
                (folder/"mask.json").write_text(json.dumps(dict(windows=PRIVATE_VALUES.get(ident,[]),masked_pixels=int(mask.sum()),different_after=masked)),encoding="utf-8")
                row[3:]=[changed,f"{100*(1-changed/diff.size):.6f}",area(diff),"raw",masked,max(shifts,default=None),sum(not r["render"] for r in measured)]
            summary.append(row)
    (a.output/"inventory.json").write_text(json.dumps(manifest,ensure_ascii=False),encoding="utf-8")
    (a.output/"optional-missing.json").write_text(json.dumps(optional_missing),encoding="utf-8")
    with (a.output/"acceptance.csv").open("w",newline="",encoding="utf-8-sig") as f:
        w=csv.writer(f);w.writerow(["id","route","state","different_pixels","equal_percent","difference_bbox_xywh","comparison","different_after_private_ink_mask","max_matched_flat_edge_delta_px","unmatched_flat_boxes"]);w.writerows(summary)
if __name__=="__main__":main()

