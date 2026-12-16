# جهان‌نت / NetPlus

Current status: [2026-12-16 delivery report](docs/DELIVERY-20261216.fa.md). Dual-password web/API and official permanent-signed APK code 23 are published and independently verified. Physical handset test explicitly deferred by owner; exact-artifact emulator upgrade passed. Statements below are historical.

وضعیت بازیابی CLI و نامزد دو رمز ثابت کد 23 در [گزارش ادامه کار](docs/RECOVERY-SECONDARY-23-20261215.fa.md) و [Checkpoint](PROJECT-CHECKPOINT.md) ثبت شده است. سیاست مصوب در محیط محلی پیاده‌سازی و بررسی شده؛ فعال‌سازی Production و انتشار رسمی جدید هنوز نیازمند پذیرش واقعی مالک و کنترل‌های انتشار است. گزارش‌های زیر سابقهٔ مراحل قبلی را نیز نگه می‌دارند.

ادامهٔ بازیابی 2026-12-15، TOTP و صفحه‌بندی تکمیل‌شده در [گزارش تازه](docs/RECOVERY-2.4.1-20261215.fa.md) و [راهنمای مدیر](docs/MANAGER-TOTP-2.4.1.fa.md) ثبت است. وضعیت انتشار رسمی از گزارش تحویل نهایی خوانده شود؛ گزارش توقف قبلی سابقه است.

وب و API نسخه 2.4.1 فعال‌اند و APK امضاشده 2.4.1/22 ساخته و آزمون ارتقای آن موفق شده است. طبق تصمیم تازه مالک، فعال‌سازی TOTP و انتشار APK 22 متوقف‌اند؛ روش دو رمز ثابت نیازمند [تغییر رسمی سیاست مدیران](docs/MANAGER-DUAL-PASSWORD-POLICY-20261215.fa.md) است و هنوز فعال نشده. لینک دانلود فعلاً 2.4.0/21 را ارائه می‌کند. [گزارش تحویل جاری](docs/DELIVERY-20261215.fa.md) و [گزارش بازیابی](docs/RECOVERY-2.4.1-20261215.fa.md) شواهد را ثبت می‌کنند؛ گزارش OPTIMIZATION سابقه توقف قبلی است.

Android 2.4.0 با versionCode 21 و امضای دائمی منتشر شده است. سورس فعلی اصلاح پوشش ارقام برای نامزد versionCode 22 را نیز دارد؛ [وضعیت بررسی آن](docs/LATIN-DIGITS-20261214.fa.md) جدا ثبت شده است. [دانلود Release رسمی](https://netplus.novatechsoft.com/downloads/JahanNet-release.apk)، [نسخه آنلاین](https://netplus.novatechsoft.com) و [گزارش تحویل، آزمون‌ها و محدودیت‌های پذیرش](docs/DELIVERY-20261214.fa.md) در دسترس‌اند. شناسه برنامه و امضای دائمی باید حفظ شوند. نسخه وب و اندروید از API اختصاصی PostgreSQL استفاده می‌کنند. آزمون توسعه فقط با تنظیمات و دیتابیس ایزوله مجاز است. APK Debug/Staging خروجی نهایی نیست و کنترل Release نباید دور زده شود.

## سابقه بسته پایه 1.2.0

راهنمای زیر مربوط به ورودی اولیه سورس است؛ نسخه انتشار فعلی را از گزارش جدید و API /api/version بررسی کنید.

فایل ZIP را باز کنید و در VS Code از File → Open Folder پوشهٔ `NetPlus` را انتخاب کنید. برای ادامهٔ کار از Codex بخواهید ابتدا `AGENTS.md` را بخواند.

## محتویات
- `app/`: سورس اندروید مشتری و مدیر در یک APK (Kotlin و Jetpack Compose)، تصاویر، آیکون‌ها و تست‌ها.
- `supabase/migrations/`: شانزده مهاجرت ساختار، احراز هویت، صلاحیت‌ها، کاتالوگ و امور مالی؛ `supabase/tests/`: تست‌های محلی.
- `supabase/functions/account-assistance/`: سورس مکمل مسیر قدیمی کمک به حساب. بخشی از ساخت APK نیست؛ فعال بودن آن در محیط اصلی فرض نشود و بدون بررسی مستقل Deploy نشود.
- `branding/net-plus-approved.png`: PNG مرجع لوگو؛ دارایی‌های اعمال‌شده در سورس اندروید حفظ شده‌اند.
- `.env.example`: نمونهٔ تنظیمات عمومی اپ، بدون مقادیر خصوصی. APK، کلید امضا، داده و نسخهٔ پشتیبان Production، و Secretهای Supabase یا گوگل در بسته نیستند.

## شروع روی ویندوز
1. JDK 21 و Android SDK Platform 36.1 / Build Tools 36.0.0 را آماده کنید. `JAVA_HOME` و `ANDROID_HOME` باید به مسیرهای محلی اشاره کنند. این ابزارها داخل ZIP نیستند.
2. در ترمینال PowerShell پوشهٔ پروژه، برای آزمون محلی اجرا کنید:
   ```powershell
   .\gradlew.bat --no-daemon :app:testDebugUnitTest
   ```
3. برای آزمایش متصل، از `.env.example` یک `.env` محلی بسازید و فقط URL و کلید عمومی Project آزمایشی را بگذارید. کلید مدیریتی یا Secret گوگل نباید وارد اپ شود. برای شناسهٔ جداگانهٔ نسخهٔ آزمایشی پیش از ساخت Debug: `$env:ARIANAGAME_STAGING_BUILD = 'true'`.
4. ساخت APK Debug برای نصب به `debug.keystore` محلی نیاز دارد؛ در این بسته عمدی قرار نگرفته. در صورت نیاز، Codex می‌تواند با `keytool` یک کلید Debug تازه بسازد (نام مستعار `androiddebugkey`، رمز استاندارد Debug: `android`). این کلید را برای Release استفاده نکنید.

## وضعیت نسخه و انتشار بعدی
- سورس اندروید و SQL از ورودی‌های ثابت Build انتشار ۱٫۲٫۰ بازسازی شده است: Version Code 6 و Package Name: `com.aistudio.arianagame.k7m2px`. فایل‌های راهنما، لوگوی مرجع، Wrapper ویندوز و سورس مکمل Edge جداگانه اضافه شده‌اند.
- نسخهٔ امضاشدهٔ ۱٫۲٫۰ در سایت نواتیک قابل دانلود است. تست‌های خودکار نسخه در CI موفق بودند؛ نصب روی دستگاه مشتری، بازیابی کامل بکاپ و گردش پول واقعی از آن نتیجه گرفته نمی‌شود.
- فروش و شارژ کیف پول فعلاً فعال نیست. ورود مشتری با گوگل و ورود مدیر با ایمیل/رمز و رمزساز شخصی مسیرهای جدا هستند.
- برای نسخهٔ بعدی، همان شناسه و کلید دائمی را از مسیر امن Release نگه دارید، شمارهٔ نسخه را بالاتر ببرید و شرط‌های کنترل انتشار را دور نزنید. هیچ مهاجرتی را خودکار در Production اجرا نکنید؛ ابتدا روی محیط آزمایشی و بدون پول واقعی بررسی کنید.
