package com.example.domain.model

// Country calling codes and national lengths from libphonenumber, labels from CLDR.
internal data class AccountCountry(val iso:String,val name:String,val dial:String,val lengths:Set<Int>,val trunk:Boolean)
internal val accountCountries by lazy {
    """AF|افغانستان|+93|9|true
IR|ایران|+98|6,7,10|true
PK|پاکستان|+92|8,9,10,11,12|true
TR|ترکیه|+90|7,10,12,13|true
TJ|تاجیکستان|+992|9|false
TM|ترکمنستان|+993|8|false
IQ|عراق|+964|8,9,10|true
AE|امارات متحدهٔ عربی|+971|6,7,8,9,10,11,12|true
DE|آلمان|+49|6,7,8,9,10,11,12,13|true
US|ایالات متحده|+1|10|false
AW|آروبا|+297|7|false
AR|آرژانتین|+54|10,11|true
AL|آلبانی|+355|6,7,8,9|true
AG|آنتیگوا و باربودا|+1|10|false
AD|آندورا|+376|6,8,9|false
AO|آنگولا|+244|9|false
AI|آنگویلا|+1|10|false
AT|اتریش|+43|6,7,8,9,10,11,12,13|true
ET|اتیوپی|+251|9|true
JO|اردن|+962|8,9|true
AM|ارمنستان|+374|8|true
UY|اروگوئه|+598|6,7,8,9,10,11,12|true
ER|اریتره|+291|7|true
UZ|ازبکستان|+998|9|false
AU|استرالیا|+61|6,7,8,9,10,12|true
EE|استونی|+372|7,8,10|false
IL|اسرائیل|+972|7,8,9,10,11,12|true
SK|اسلواکی|+421|6,7,9|true
SI|اسلوونی|+386|6,7,8|true
SZ|اسواتینی|+268|8,9|false
ES|اسپانیا|+34|9|false
ZA|افریقای جنوبی|+27|6,7,8,9,10|true
DZ|الجزایر|+213|8,9|true
SV|السالوادور|+503|7,8,11|false
ID|اندونزی|+62|7,8,9,10,11,12,13|true
UA|اوکراین|+380|9,10|true
UG|اوگاندا|+256|9|true
EC|اکوادور|+593|8,9,10,11|true
IT|ایتالیا|+39|6,7,8,9,10,11,12|false
IE|ایرلند|+353|7,8,9,10|true
IS|ایسلند|+354|7,9|false
BB|باربادوس|+1|10|false
BS|باهاما|+1|10|false
BH|بحرین|+973|8|false
BR|برزیل|+55|8,9,10,11|true
BM|برمودا|+1|10|false
BN|برونئی|+673|7|false
GB|بریتانیا|+44|7,9,10|true
BY|بلاروس|+375|6,7,8,9,10,11|false
BG|بلغارستان|+359|6,7,8,9,12|true
BE|بلژیک|+32|8,9|true
BZ|بلیز|+501|7,11|false
BD|بنگلادش|+880|6,7,8,9,10|true
BJ|بنین|+229|10|false
BT|بوتان|+975|7,8|false
BW|بوتسوانا|+267|7,8,10|false
BI|بوروندی|+257|8|false
BF|بورکینافاسو|+226|8|false
BA|بوسنی و هرزگوین|+387|8,9|true
BO|بولیوی|+591|8,9|true
TZ|تانزانیا|+255|9|true
TH|تایلند|+66|8,9,10,13|true
TW|تایوان|+886|7,8,9,10,11|true
TT|ترینیداد و توباگو|+1|10|false
TN|تونس|+216|8|false
TO|تونگا|+676|7|false
TV|تووالو|+688|6,7|false
TK|توکلائو|+690|6,7|false
TG|توگو|+228|8|false
TL|تیمور-لسته|+670|7,8|false
JM|جامائیکا|+1|10|false
GI|جبل‌الطارق|+350|8|false
JE|جرزی|+44|10|true
AC|جزایر آسنسیون|+247|6|false
AX|جزایر آلاند|+358|6,7,8,9,10,11,12|true
TC|جزایر تورکس و کایکوس|+1|10|false
SB|جزایر سلیمان|+677|7|false
FO|جزایر فارو|+298|6|false
MH|جزایر مارشال|+692|7|false
MP|جزایر ماریانای شمالی|+1|10|false
VI|جزایر ویرجین ایالات متحده|+1|10|false
VG|جزایر ویرجین بریتانیا|+1|10|false
BQ|جزایر کارائیب هلند|+599|7|false
CC|جزایر کوکوس|+61|6,7,8,9,10,12|true
KY|جزایر کِیمن|+1|10|false
IM|جزیرهٔ من|+44|10|true
NF|جزیرهٔ نورفولک|+672|6|false
CX|جزیرهٔ کریسمس|+61|6,7,8,9,10,12|true
AZ|جمهوری آذربایجان|+994|9|true
CF|جمهوری افریقای مرکزی|+236|8|false
DO|جمهوری دومینیکن|+1|10|false
DJ|جیبوتی|+253|8|false
DK|دانمارک|+45|8|false
DM|دومینیکا|+1|10|false
RE|رئونیون|+262|9|true
RW|رواندا|+250|8,9|true
RU|روسیه|+7|10,14|false
RO|رومانی|+40|6,9|true
ZM|زامبیا|+260|9|true
ZW|زیمبابوه|+263|7,9,10|true
ST|سائوتومه و پرینسیپ|+239|7|false
CI|ساحل عاج|+225|10|false
WS|ساموآ|+685|6,7,10|false
AS|ساموآی امریکا|+1|10|false
SM|سان‌مارینو|+378|8,10|false
PS|سرزمین‌های فلسطینی|+970|8,9,10|true
LK|سری‌لانکا|+94|9|true
BL|سن بارتلمی|+590|9|true
PM|سن پیر و میکلن|+508|6,9|true
LC|سنت لوسیا|+1|10|false
SX|سنت مارتن|+1|10|false
MF|سنت مارتین|+590|9|true
VC|سنت وینسنت و گرنادین|+1|10|false
KN|سنت کیتس و نویس|+1|10|false
SN|سنگال|+221|9|false
SG|سنگاپور|+65|8,10,11|false
SE|سوئد|+46|6,7,8,9,10,12|true
CH|سوئیس|+41|9,12|true
SJ|سوالبارد و یان ماین|+47|8|false
SD|سودان|+249|9|true
SS|سودان جنوبی|+211|9|true
SR|سورینام|+597|6,7|false
SY|سوریه|+963|8,9|true
SO|سومالی|+252|6,7,8,9|true
SL|سیرالئون|+232|8|true
SC|سیشل|+248|7|false
CL|شیلی|+56|9,10,11|false
EH|صحرای غربی|+212|9|true
RS|صربستان|+381|6,7,8,9,10,11,12|true
SA|عربستان سعودی|+966|9,10|true
OM|عمان|+968|7,8,9|false
GH|غنا|+233|8,9|true
FR|فرانسه|+33|9|true
FI|فنلاند|+358|6,7,8,9,10,11,12|true
FJ|فیجی|+679|7,11|false
PH|فیلیپین|+63|6,8,9,10,11,12,13|true
CY|قبرس|+357|8|false
KG|قرقیزستان|+996|9,10|true
KZ|قزاقستان|+7|10,14|false
QA|قطر|+974|7,8,9,11|false
IO|قلمرو بریتانیا در اقیانوس هند|+246|7|false
LA|لائوس|+856|8,9,10|true
LB|لبنان|+961|7,8|true
LV|لتونی|+371|8|false
LS|لسوتو|+266|8|false
PL|لهستان|+48|6,7,8,9,10|false
LU|لوکزامبورگ|+352|6,7,8,9,10,11|false
LR|لیبریا|+231|7,8,9|true
LY|لیبی|+218|9|true
LT|لیتوانی|+370|8|true
LI|لیختن‌اشتاین|+423|7,9|true
MG|ماداگاسکار|+261|9|true
MQ|مارتینیک|+596|9|true
MW|مالاوی|+265|7,9|true
MT|مالت|+356|8|false
MV|مالدیو|+960|7,10|false
MY|مالزی|+60|8,9,10|true
ML|مالی|+223|8|false
MO|ماکائو، منطقهٔ ویژهٔ اداری چین|+853|7,8|false
YT|مایوت|+262|9|true
HU|مجارستان|+36|8,9|false
MA|مراکش|+212|9|true
EG|مصر|+20|8,9,10|true
MN|مغولستان|+976|8,9,10|true
MK|مقدونیهٔ شمالی|+389|8|true
MR|موریتانی|+222|8|false
MU|موریس|+230|7,8,10|false
MZ|موزامبیک|+258|8,9|false
MD|مولداوی|+373|8|true
MC|موناکو|+377|8,9|true
ME|مونته‌نگرو|+382|8,9|true
MS|مونت‌سرات|+1|10|false
MX|مکزیک|+52|10|false
MM|میانمار (برمه)|+95|6,7,8,9,10|true
FM|میکرونزی|+691|7|false
NR|نائورو|+674|7|false
NA|نامیبیا|+264|8,9|true
NO|نروژ|+47|8|false
NP|نپال|+977|8,10,11|true
NE|نیجر|+227|8|false
NG|نیجریه|+234|10,11,12|true
NU|نیوئه|+683|7|false
NZ|نیوزیلند|+64|6,7,8,9,10,11,12,13|true
NI|نیکاراگوئه|+505|8|false
HT|هائیتی|+509|8|false
NL|هلند|+31|6,7,8,9,10,11|true
IN|هند|+91|8,9,10,11,12,13|true
HN|هندوراس|+504|8,11|false
HK|هنگ‌کنگ، منطقهٔ ویژهٔ اداری چین|+852|6,7,8,9,11|false
VA|واتیکان|+39|6,7,8,9,10,11,12|false
WF|والیس و فوتونا|+681|6,9|false
VU|وانواتو|+678|7|false
VE|ونزوئلا|+58|10|true
VN|ویتنام|+84|7,8,9,10|true
PY|پاراگوئه|+595|6,7,8,9,10,11|true
PW|پالائو|+680|7|false
PA|پاناما|+507|7,8,10,11|false
PG|پاپوا گینهٔ نو|+675|7,8|false
PT|پرتغال|+351|9|false
PE|پرو|+51|8,9|true
PF|پلی‌نزی فرانسه|+689|6,8,9|false
PR|پورتوریکو|+1|10|false
TD|چاد|+235|8|false
CZ|چک|+420|9,10,11,12|false
CN|چین|+86|7,8,9,10,11,12|true
JP|ژاپن|+81|8,9,10,11,12,13|true
CR|کاستاریکا|+506|8,10|false
NC|کالدونیای جدید|+687|6|false
KH|کامبوج|+855|8,9,10|true
CM|کامرون|+237|8,9|false
CA|کانادا|+1|7,10|false
KR|کرهٔ جنوبی|+82|6,8,9,10,11,12,13|true
KP|کرهٔ شمالی|+850|8,10|true
HR|کرواسی|+385|7,8,9|true
CO|کلمبیا|+57|8,10,11|true
CG|کنگو - برازویل|+242|9|false
CD|کنگو - کینشاسا|+243|7,8,9,10|true
KE|کنیا|+254|7,8,9,10|true
CU|کوبا|+53|6,7,8,10|true
CW|کوراسائو|+599|7,8|false
XK|کوزوو|+383|8,9,10,11,12|true
KM|کومور|+269|7|false
KW|کویت|+965|7,8|false
KI|کیریباتی|+686|8|true
CV|کیپ‌ورد|+238|7|false
GA|گابن|+241|7,8|false
GM|گامبیا|+220|7,9|false
GE|گرجستان|+995|9|true
GD|گرنادا|+1|10|false
GG|گرنزی|+44|7,9,10|true
GL|گرینلند|+299|6|false
GT|گواتمالا|+502|8,11|false
GP|گوادلوپ|+590|9|true
GU|گوام|+1|10|false
GY|گویان|+592|7|false
GF|گویان فرانسه|+594|9|true
GN|گینه|+224|8,9|false
GQ|گینهٔ استوایی|+240|9|false
GW|گینهٔ بیسائو|+245|7,9|false
YE|یمن|+967|7,8,9|true
GR|یونان|+30|10,11,12|false""".lineSequence().map {
        val (iso,name,dial,lengths,trunk)=it.split('|')
        AccountCountry(iso,name,dial,lengths.split(',').map(String::toInt).toSet(),trunk.toBoolean())
    }.toList()
}

internal fun accountMobile(raw:String,iso:String?=null):String? {
    val n=AfghanPhoneUtils.toAsciiDigits(raw).trim().filterNot { it in " ()-" }.replaceFirst(Regex("^00"),"+")
    val country=accountCountries.firstOrNull{it.iso==(iso?:"AF")}?:return null
    if(country.iso=="AF" && (!n.startsWith("+") || n.startsWith("+93"))) {
        return AfghanPhoneUtils.tryNormalizeToE164(n)?.takeIf{it.matches(Regex("[+]937[0-9]{8}"))}
    }
    val full=if(n.startsWith("+")) n else country.dial+(if(country.trunk)n.removePrefix("0") else n)
    if(!full.matches(Regex("[+][1-9][0-9]{7,14}")))return null
    return full.takeIf{accountCountries.any{c->(iso==null||iso==c.iso)&&full.startsWith(c.dial)&&full.length-c.dial.length in c.lengths}}
}
