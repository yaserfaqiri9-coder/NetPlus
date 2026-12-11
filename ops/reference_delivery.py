"""Create review files from completed Android captures; raw originals stay in the private audit directory."""
import argparse
import base64
import csv
import difflib
import hashlib
import html
import json
import shutil
import zipfile
from pathlib import Path
from xml.etree import ElementTree
from PIL import Image

from reference_frames import STATES

NAMES = [
"ثبت نام، ایمیل پُرشده","ثبت نام، شاهد تکراری","ورود","دسته‌بندی، بارگیری","دسته‌بندی، ابتدای فهرست",
"انتخاب اتصالات","انتخاب افغان بیسیم","انتخاب روشن","انتخاب نوع شارژ","بسته‌های روشن، همه","ورود برای خرید مهمان",
"خانه با گزارش‌ها","گزارش‌های فروش","پین کد","دسته‌بندی، پایین فهرست","تاریخچهٔ خالی","منو کاربر","سطح دسترسی",
"پروفایل من","شارژ کیف پول","شارژ کیف پول، شاهد دوم","حسابداری، بستانکار","ساخت حساب جدید","افزودن برداشت",
"جستجوی مشتری در برداشت","خانه بدون گزارش‌ها","کیف پول من","تبدیل موجودی"
]
NOTES = [
"ثبت‌نام واقعی شش فیلد و شرط رمز ۱۲ نویسه دارد. هشت فیلد مرجع در fixture هستند. اختلاف در ایمیل ساختگی، برچسب‌ها، شرط رمز و دکمه ثبت.",
"همان حالت ۲۰۳۹. مرجع مستقل نگه داشته شده است. اختلاف در ایمیل ساختگی، شرط رمز و دکمه.",
"ورود، ثبت‌نام و مهمان به مسیر واقعی وصل‌اند. لوگو و نام حساب تولیدی جهان‌نت است. Google و پشتیبانی بدون مسیر مجاز در این ورودی غیرفعال‌اند.",
"چرخش نشانگر و فاز انیمیشن تک‌فریم معلوم نیست. متن و موقعیت اسپینر باز است.",
"شبکه با دادهٔ کاتالوگ ساخته می‌شود. تصاویر و متن‌های ثابت نمونه فقط برای تطبیق استفاده شده‌اند. اختلاف در خط مبنا، اشکال و رندر حروف.",
"شماره نمونه ساختگی است. انتخاب دستی به اپراتور فعال وصل است. نگاشت معتبر پیش‌شماره در مدل تأمین‌کننده موجود نیست. نسخهٔ تمام‌رنگ سلام و ATOMA لازم است.",
"شماره نمونه و برچسب شناور، تیرگی لوگوهای غیرفعال و خط مبنا اختلاف دارند. منبع معتبر تشخیص پیش‌شماره لازم است.",
"شماره نمونه و برچسب شناور، تیرگی لوگوهای غیرفعال و خط مبنا اختلاف دارند. منبع معتبر تشخیص پیش‌شماره لازم است.",
"نوع شارژ از انتخاب به مسیر واقعی بسته یا شارژ می‌رسد. لبه و تیرگی پس‌زمینه، فوکوس و شکل حروف در رندر بازند.",
"قیمت نمونه در تست است. دادهٔ واقعی یک قیمت تأییدشده به ارز حساب دارد. سطر هزینهٔ خرید، مبلغ ساختگی و محصول جدید وارد کاتالوگ نشده‌اند. اختلاف در رقم‌ها، آیکون و تب.",
"مودال خرید مهمان به ورود با همان شناسهٔ بسته وصل است. لبه، blur سخت‌افزاری و متن باز هستند.",
"نام و عکس نمونه ساختگی‌اند. دادهٔ واقعی از حساب و کاتالوگ می‌آید. سطح فروشنده و گزارش فروش مشتری در مدل حاضر معادل کامل ندارند. اختلاف در بافت، استوری، نشان و ناوبری.",
"پنج ردیف و مبالغ فقط fixture هستند. نوع آیکون، رنگ صفر، محل بستن و سایهٔ زمینه باز است.",
"فرم نمایشی پین در تست. اتصال به PIN مالی به عملیات پشتیبانی‌شده نیاز دارد. ورودی، خط‌های خالی، چشم، کلیدها و blur بازند.",
"اسکرول نمونه روی ردیف اجتماعی ثابت است. برش زیر نوار، آیکون ردیف نیمه‌نمایان و شکست متن ترکیبی باز است. تصویر کامل ردیف بعدی لازم است.",
"جستجو روی دفتر حساب همان کاربر عمل می‌کند. حدود تاریخ، متن ورودی، آیکون جستجو و نوار شناور اختلاف دارند.",
"اطلاعات کاربر، سفارش‌ها و پشتیبانی به مسیر واقعی وصل‌اند. گزینه‌های بدون عملیات، غیرفعال هستند. مقصدهای قبلی در ادامهٔ منو حفظ شده‌اند. اختلاف در نوار و گروه دوم.",
"سطح‌ها فقط fixture هستند. سیاست احراز هویت واقعی از این نما خوانده نمی‌شود. فاصله، سایه، نوار کنار کارت و متن چندخطی بازند.",
"نام از حساب خوانده می‌شود. در نبود نام کاربری مستقل، ایمیل یا شمارهٔ حساب جاری نشان داده می‌شود. دادهٔ نمونه و برچسب شناور اختلاف دارند.",
"CTAهای تصویر و سقف‌ها در fixture هستند. مسیر واقعی شارژ انتخاب روش، مرجع و درخواست موجود را حفظ می‌کند. مبالغ آماده، بافت و پایین فرم بازند.",
"همان فرم شارژ با شاهد دوم. پنج پیکسل میان دو مرجع تفاوت است. بافت، متن، مبالغ آماده و CTAها بازند.",
"حسابداری طرف‌حساب fixture است. اختلاف در بافت نوار، فیلتر، جستجو، سایه و دکمهٔ پایین.",
"ساخت حساب فقط fixture است. فوکوس فیلد نام برقرار می‌شود. اختلاف در سایه، آیکون مشتری، حاشیه و blur.",
"برداشت فقط fixture است. اختلاف در ورودی ارز، نشان گیرنده، موقعیت متن و CTA. داده‌ای برای برداشت ثبت نمی‌شود.",
"شاهد تکمیلی خارج از ۲۷ ردیف. جستجوی مشتری خالی در fixture. اختلاف در کادر جستجو، نشانگر، تصویر و blur.",
"همان خانه با شرط نمایش متفاوت در fixture. چیدمان زنده تابع حساب، بنرها و خدمات کاتالوگ است. نام، آواتار، استوری، شبکه و بافت بازند.",
"شارژ و مراجعه به تاریخچه به مسیر فعلی وصل‌اند. تبدیل چندارزی و کارت‌های شخصی عملیات متناظر ندارند. بافت، سایه و جزئیات آیکون بازند.",
"تبدیل موجودی فقط fixture است. ارز مبدأ و مقصد و مقدار قابل انتخاب‌اند. پرچم، مرز، چشم و خط‌چین اختلاف دارند."
]

NEEDED = {
    2042:"شاهد زمانی یا فایل انیمیشن spinner",
    2044:"لوگوی تمام‌رنگ سلام و ATOMA و نگاشت معتبر پیش‌شماره",2045:"لوگوی تمام‌رنگ سلام و ATOMA و نگاشت معتبر پیش‌شماره",2046:"لوگوی تمام‌رنگ سلام و ATOMA و نگاشت معتبر پیش‌شماره",
    2047:"شاهد انتخاب فعال نوع شارژ و رندر سخت‌افزاری مودال",
    2048:"شاهد ادامهٔ فهرست و طبقه‌بندی اصلی مدت هر بسته",2049:"رندر سخت‌افزاری blur",
    2050:"منبع استوری و شرط گزارش فروش در حساب واقعی",2051:"رندر سخت‌افزاری blur و منبع مجاز گزارش فروش",
    2052:"شاهد فوکوس و کیبورد پین و مسیر معتبر احراز پین",
    2053:"تصویر ردیف زیر نوار شناور پس از اسکرول",2055:"شاهد ادامهٔ منو زیر ناوبری",
    2056:"CSS کارت سطح و شاهد هندسهٔ سایه",2057:"نام کاربری مستقل در مدل حساب در صورت پشتیبانی",
    2058:"شاهد حالت واقعی روش شارژ مجاز",2059:"شاهد حالت واقعی روش شارژ مجاز",
    2060:"مسیر معتبر حسابداری مشتری در صورت وجود",2061:"شاهد کیبورد و blur سخت‌افزاری",
    2062:"مسیر معتبر برداشت در صورت وجود",2063:"شاهد فوکوس، کیبورد و blur سخت‌افزاری",
    2064:"منبع استوری و شرط سطح در مدل حساب واقعی",2065:"شاهد فیلتر فعال کیف پول",
    2066:"شاهد حالت‌های انتخاب ارز و سیاست معتبر حساب چندارزی"
}

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def main():
    parser=argparse.ArgumentParser()
    for arg in ["audit","lab","delivery","baseline"]:parser.add_argument(arg,type=Path)
    a=parser.parse_args()
    out=a.delivery.resolve();out.mkdir(exist_ok=True,parents=True)
    root=Path(__file__).resolve().parents[1]
    font=root/"app/src/main/res/font/iransansx_fanum_regular.ttf"
    evidence=a.audit.resolve()
    rows=list(csv.DictReader((evidence/"acceptance.csv").open(encoding="utf-8-sig")))
    renders=a.lab/"app/build/afghan-reference"
    specs=json.loads((evidence/"inventory.json").read_text("utf-8"))
    colorcss="""*{box-sizing:border-box}body{margin:0;background:#f3f5f9;color:#00196b;font-family:Tahoma,Arial,sans-serif}header,main{max-width:1100px;margin:auto;padding:20px}header{display:flex;align-items:center;justify-content:space-between;gap:20px;background:white}h1{font-size:22px}h2{font-size:17px}p,td{line-height:1.8}button,select{font:inherit;color:#00196b;padding:8px;border:1px solid #b9c5de;border-radius:8px;background:white}img{max-width:100%;max-height:76vh;object-fit:contain}figure{margin:0}section{background:white;border-radius:14px;padding:18px;margin:12px 0}.grid{display:flex;justify-content:center;gap:18px;flex-wrap:wrap}.grid figure{max-width:min(440px,95%)}figcaption{text-align:center;padding:8px}a{color:#002cbb}code,bdi{direction:ltr;unicode-bidi:isolate}table{border-collapse:collapse;width:100%;margin:12px 0}td,th{border-bottom:1px solid #dde3ee;text-align:start;padding:5px 8px}"""
    public=[];private=[];table=[];pages=[];checklist=[]
    tests=[ElementTree.parse(f).getroot() for f in (a.lab/"app/build/test-results/testDebugUnitTest").glob("TEST-*.xml")]
    count=sum(int(t.get("tests","0")) for t in tests)
    assert count and all(int(t.get("failures","0"))==int(t.get("errors","0"))==int(t.get("skipped","0"))==0 for t in tests)
    def link(path):return html.escape(path.as_uri())
    for row in rows:
        ident=int(row["id"]);name=NAMES[ident-2039];note=NOTES[ident-2039];folder=evidence/str(ident)
        layout=renders/"580"/f"{ident}-text.json"
        shutil.copy2(layout,folder/"android-text.json")
        native_text=json.loads(layout.read_text("utf-8"))
        assert native_text
        stats=json.loads((folder/"components.json").read_text("utf-8"))
        for component in stats:
            x,y,w,h=component["window"]
            nearby=[v for v in native_text if x<=v["xywh"][0]+v["xywh"][2]/2<x+w and y<=v["xywh"][1]+v["xywh"][3]/2<y+h]
            art=[v["resource"] for v in specs[str(ident)]["artwork"] if v["name"]==component["component"]]
            checklist.append([ident,STATES[ident]["route"],STATES[ident]["role"],STATES[ident]["state"],component["component"],[x,y,w,h],
                ",".join(art),json.dumps(nearby,ensure_ascii=False),component["different"],component["bbox"],NEEDED.get(ident,"فایل اصلی اضافه مشخص نشده؛ کالیبراسیون تایپوگرافی و هندسه باز است")])
        for w in [360,393,480]:
            shutil.copy2(renders/str(w)/f"{ident}.png",folder/f"android-{w}.png")
        encoded=base64.b64encode((folder/"render.png").read_bytes()).decode()
        base=dict(id=ident,name=name,detail=note,pixels=row["different_pixels"],pct=row["equal_percent"],native=STATES[ident]["native"])
        public.append(dict(base,src="data:image/png;base64,"+encoded))
        private.append(dict(base,src=(folder/"render.png").as_uri(),reference=(folder/"reference.png").as_uri(),diff=(folder/"diff.png").as_uri(),overlay=(folder/"overlay.png").as_uri()))
        table.append("| "+" | ".join([str(ident),name,STATES[ident]["native"],row["different_pixels"],row["equal_percent"],row["different_after_private_ink_mask"],row["max_matched_flat_edge_delta_px"],note])+" |")
        regs=specs[str(ident)]["regions"]
        regionrows="".join("<tr><td>"+html.escape(r[0])+"</td><td><bdi>"+", ".join(map(str,r[1:]))+"</bdi></td></tr>" for r in regs[:11])
        pages.append(f'<article><h2>{ident} · {name}</h2><p><bdi>{html.escape(STATES[ident]["route"])}</bdi> · {row["different_pixels"]} پیکسل متفاوت از ۵۵۲٬۷۴۰</p><div class="pair"><img src="{link(folder/"render.png")}" alt="رندر ساختگی اندروید"><div><p>{note}</p><table><tr><th>جزء</th><th>x, y, w, h</th></tr>{regionrows}</table><p>اشتراک خام {row["equal_percent"]}٪<br>اختلاف پس از ماسک محدود {row["different_after_private_ink_mask"]} پیکسل<br>بیشترین اختلاف مرز قابل جفت‌کردن {row["max_matched_flat_edge_delta_px"]} پیکسل</p></div></div></article>')
    def viewer(data,title,inspection):
        vopts='<select id="mode"><option value="src">رندر اندروید</option><option value="reference">مرجع</option><option value="overlay">هم‌پوشانی</option><option value="diff">اختلاف خام</option></select>' if inspection else ''
        opts=''.join(f'<option value="{item["id"]}">{item["id"]} · {item["name"]}</option>' for item in data)
        return ('<!doctype html><html lang="fa" dir="rtl"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>'+title+'</title><style>'+colorcss+'</style><header><h1>'+title+'</h1></header><main><section><label>نمای مرجع <select id="screen">'+opts+'</select></label> '+vopts+' <button id="prev">قبلی</button> <button id="next">بعدی</button></section><section class="grid"><figure><img id="shot"><figcaption id="caption"></figcaption></figure></section><section><strong id="metric"></strong><p id="detail"></p></section></main><script>const rows='+json.dumps(data,ensure_ascii=False).replace("</","<\\/")+';const screenSelect=document.querySelector("#screen"),mode=document.querySelector("#mode");function show(){const r=rows[screenSelect.selectedIndex];shot.src=r[mode?mode.value:"src"];shot.alt=r.name;caption.textContent=r.name;metric.textContent=r.pixels+" پیکسل متفاوت در قاب ۵۸۰ × ۹۵۳";detail.textContent=r.detail;history.replaceState(null,"","#"+r.id)}function step(n){screenSelect.selectedIndex=(screenSelect.selectedIndex+n+rows.length)%rows.length;show()}prev.onclick=()=>step(-1);next.onclick=()=>step(1);screenSelect.onchange=show;if(mode)mode.onchange=show;screenSelect.value=rows.some(r=>"#"+r.id===location.hash)?location.hash.slice(1):"2050";show()</script></html>')
    with (out/"component-checklist.csv").open("w",newline="",encoding="utf-8-sig") as f:
        writer=csv.writer(f)
        writer.writerow(["id","reference_route","role","state","component","reference_window_xywh","single_artwork","android_text_font_weight_bounds_baselines","raw_difference_px","difference_bbox","open_evidence"])
        writer.writerows(checklist)
    (out/"JahanNet-Prototype.html").write_text(viewer(public,"جهان‌نت · مرور رندرهای بومی",False),"utf8")
    (out/"JahanNet-Reference-Prototype.html").write_text(viewer(private,"جهان‌نت · مقایسه با مرجع محلی",True),"utf8")
    readme="""# مقایسهٔ رابط اندروید جهان‌نت

مبنای هر ردیف ۵۸۰ × ۹۵۳ و ۵۵۲٬۷۴۰ پیکسل است. برش دسکتاپ از (۶۷۰، ۸۷) تا پیش از (۱۲۵۰، ۱۰۴۰) است. هر اختلاف در یکی از سه کانال RGB یک پیکسل متفاوت حساب شده است. ۲۷ نمای اصلی به‌علاوهٔ مودال تکمیلی ۲۰۶۳ ارزیابی شدند. ۱۵۸۶، ۱۵۸۷، ۱۵۸۸ و ۱۶۲۱ متعلق به مشعل‌اند.

همهٔ ردیف‌ها باز هستند. درصد برابر شامل فضای سفید صفحه هم می‌شود. بیشترین جابه‌جایی مرز فقط برای مستطیل‌های تخت هم‌رنگی است که قابل جفت‌کردن بوده‌اند. جعبه‌های بی‌همتا در edges.json ثبت شده‌اند. ماسک فقط جوهر تیرهٔ مقادیر خصوصی در پنجره‌های mask.json را پوشش می‌دهد. مقایسهٔ خام شامل همهٔ پیکسل‌هاست.

"""+f"ساخت Debug/Staging موفق بود. {count} تست منتخب گذشت. رندرها با Compose و Skia در Robolectric API 34 ثبت شدند. عرض‌های تکمیلی ۳۶۰، ۳۹۳ و ۴۸۰ با ارتفاع ۸۴۴ رندر شده‌اند. اجرای دستگاه مستقل توسط بررسی خودکار محیط با پیام blocked by policy رد شد. کیبورد دستگاه، فوکوس TalkBack، تفاوت blur سخت‌افزاری و گردش با سرور Staging تأیید نشده‌اند.\n\n"+"""بستهٔ دارایی و HTML قبلی در Downloads پیدا شدند. مبنای مشترک این گزارش PNGهای جدید هستند. PDF تکمیلی Afghan-Telecom-Visual-Audit در منابع بررسی‌شده پیدا نشد. بافت اصلی از CSS عمومی مرجع و بقیهٔ تصاویر منفرد از کادرهای مرجع استخراج شدند. سه وزن مجاز IRANSansXFaNum با TTFهای CSS مرجع برابری بایتی دارند.

مقادیر مالی مرجع، نقش فروشنده و فرم‌های فاقد عملیات متناظر در fixture آزمون قرار دارند. تغییر احراز هویت، دادهٔ مالی، نسخهٔ انتشار یا امضای دائمی انجام نشد.

| شناسه | حالت | مقصد بومی یا fixture | اختلاف خام | درصد یکسان | اختلاف پس از ماسک | مرز جفت‌شده px | وضعیت باز |
|---|---|---|---:|---:|---:|---:|---|
"""+'\n'.join(table)
    (out/"Acceptance.fa.md").write_text(readme,"utf8")
    shutil.copy2(evidence/"acceptance.csv",out/"acceptance.csv")
    (out/"JahanNet-Codex-Prompt.md").write_text("""# ادامۀ تطبیق بومی جهان‌نت

از سورس فعلی و مسیرهای NavHost ادامه بده. README.md و app/build.gradle.kts را ابتدا بخوان. نسخه و امضای فعلی را حفظ کن. مجموعهٔ ۲۷ ردیف اصلی و ردیف تکمیلی ۲۰۶۳ در acceptance.csv ثبت شده است.

برای هر اصلاح، مرجع و رندر همان شناسه را در نمایشگر مقایسه باز کن. در پوشهٔ محلی هر شناسه، components.json اختلاف هر ناحیه، edges.json جابه‌جایی مرزهای تخت و android-text.json خط مبنا و اندازهٔ قلم واقعی رندر را دارد. فایل inventory.json شامل هندسه و شواهد مرجع است. خط مبنای تایپوگرافیک CSS از PNG به تنهایی قابل بازیابی قطعی نیست.

فقط روی کپی محلی با تنظیمات نمونه، شناسهٔ Staging و کلید Debug بیلد بگیر. برای تکرار ثبت رندر، تست AfghanReferenceRenderTest را اجرا کن. دستور مقایسه را با Python، Pillow، NumPy و SciPy اجرا کن:

```text
python ops/reference_frames.py <screenshots-directory> <private-output-outside-project> --renders <isolated-project>/app/build/afghan-reference/580
```

تا صفر شدن اختلاف خام، ردیف باز بماند. قیمت نمونه، PIN و تبدیل ارز را در تست نگه‌دار. برای محصولات واقعی از وضعیت کاتالوگ و کنترل خرید موجود استفاده کن. اعداد و نام‌های خصوصی عکس‌ها را در سورس یا دارایی عمومی نگذار. هر اجرای واقعی دستگاه و هر عملیات فاقد شاهد را جدا ثبت کن.
""","utf8")
    preview=Image.new("RGB",(3*348+24,572+12),"#f3f5f9")
    for k,ident in enumerate([2064,2048,2066]):
        im=Image.open(evidence/str(ident)/"render.png").resize((348,572),Image.Resampling.LANCZOS)
        preview.paste(im,(6+k*354,6))
    preview.save(out/"JahanNet-Preview.png")
    sources=[f for f in (root/"app/src").rglob("af_*") if f.is_file()]
    with zipfile.ZipFile(out/"JahanNet-Reference-Assets.zip","w",compression=zipfile.ZIP_DEFLATED) as archive:
        for f in sorted(sources):archive.write(f,str(f.relative_to(root)))
        archive.writestr("provenance.txt","Individual public artwork only. af_balance_pattern.webp: https://afghantelecom.co/assets/images/pattern/pattern-blue.webp . Other af_* PNGs are component crops from owner-supplied screenshots or alpha masks of single icons. The APK uses separately licensed IRANSansXFaNum weights 400, 500, 700. No full reference frame or font is included in this artwork archive.")
        archive.writestr("assets.sha256","\n".join(f"{sha(f)}  {f.relative_to(root).as_posix()}" for f in sorted(sources)))
    modified=["ui/navigation/ArianaNavigation.kt","ui/screens/GameAndCheckoutScreens.kt","ui/screens/GuestStore.kt","ui/screens/OrdersAndWalletScreens.kt"]
    src=Path("app/src/main/java/com/example")
    paths=[src/p for p in modified]
    paths+=list((src/"ui/screens").glob("Afghan*.kt"))+[src/"ui/screens"/p for p in ["ReferenceAccountPages.kt","ReferenceHistory.kt","ReferenceCatalogPages.kt","ReferenceCustomerRoutes.kt"]]
    paths+=list(Path("app/src/testDebug/java/com/example/ui/screens").glob("*.kt"))
    paths+=[Path("ops")/p for p in ["reference_frames.py","reference_landmarks.py","reference_delivery.py"]]
    patch=[]
    for path in paths:
        prior=a.baseline/path
        before=prior.read_text(encoding="utf-8-sig").splitlines(True) if prior.exists() else []
        after=(root/path).read_text(encoding="utf-8-sig").splitlines(True)
        patch.extend(difflib.unified_diff(before,after,fromfile="a/"+path.as_posix() if before else "/dev/null",tofile="b/"+path.as_posix()))
    (out/"android-source.diff").write_text("".join(patch),"utf8")
    style=colorcss+"@page{size:A4;margin:14mm}body{background:white;font-size:13px}article{break-after:page}article:last-child{break-after:auto}.pair{display:grid;grid-template-columns:43% 55%;gap:2%}.pair img{width:100%;max-height:195mm;align-self:start}.pair table{font-size:11px}h1,h2{color:#002cbb}td{overflow-wrap:anywhere} @font-face{font-family:ir;src:url('"+font.as_uri()+"')}body{font-family:ir,Tahoma,sans-serif}"
    (evidence/"print-spec.html").write_text('<!doctype html><html lang="fa" dir="rtl"><meta charset="utf-8"><title>جهان‌نت — مشخصات و اندازه‌گیری</title><style>'+style+'</style><article><h1>جهان‌نت</h1><h2>مشخصات تطبیق رابط اندروید</h2><p>۱۱ دسامبر ۲۰۲۶ · ۲۷ نمای اصلی و یک شاهد تکمیلی</p><p>مرجع ۵۸۰ × ۹۵۳ پیکسل است. هدر ۵۶، حاشیهٔ فرم ۲۴، حاشیهٔ خانه ۱۶ و عرض نوار شناور ۵۴۸ پیکسل است. رنگ اصلی اقدام #002CBB، متن #00196B و سطح فرم #F3F5F9 است. فونت IRANSansXFaNum با وزن‌های ۴۰۰، ۵۰۰ و ۷۰۰ نصب شده است. تصاویر داخل سند رندر Compose با دادهٔ آزمایشی‌اند.</p><p>ساخت Staging و '+str(count)+' تست منتخب موفق بود. برای هر ردیف، اختلاف خام، نتیجهٔ ماسک دادهٔ خصوصی و اندازهٔ مرزهای قابل جفت‌سازی جدا ثبت شده است. هیچ ردیفی صفر اختلاف ندارد. چهار تصویر مشعل از قیاس محصول کنار گذاشته شدند.</p><p>نسخهٔ فعلی سورس ۲٫۲٫۳ با کد ۱۵ است. README خط مبنای تاریخی ۱٫۲٫۰ را توصیف می‌کند. شرایط دسترسی و مالی حساب جاری از برنامه تعیین می‌شوند.</p><p>منبع بافت و فونت · <bdi>afghantelecom.co</bdi> · مستطیل‌ها با ترتیب x, y, width, height آمده‌اند. مختصات Android و خط مبنا برای هر متن در android-text.json موجود است.</p></article>'+''.join(pages)+'</html>',"utf8")
    (out/"build-evidence.json").write_text(json.dumps(dict(variant="debug / .staging",apk_sha256=sha(a.lab/"app/build/outputs/apk/debug/app-debug.apk"),tests={t.get("name"):int(t.get("tests")) for t in tests},render_sizes=[[580,953],[360,844],[393,844],[480,844]],source_comparison_base=str(a.baseline.resolve()),private_evidence=str(evidence)),ensure_ascii=False,indent=2),"utf8")

if __name__=="__main__":main()

