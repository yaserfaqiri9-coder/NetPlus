# ماتریس Feature Parity و UI Parity جهان‌نت

تاریخ بررسی سورس: 2026-12-13. مبنا: snapshot شروع کار `b50a38f` و سورس فعلی اندروید، نه توضیح قدیمی README. README نسخه `1.2.0 / 6` را توصیف می‌کند؛ مقدار پیش‌فرض فعلی در `app/build.gradle.kts` برابر `2.2.4 / 16` است. این سند وضعیت **پیش از پیاده‌سازی** را ثبت می‌کند. هیچ سطر این سند ادعای اجرای موفق دستگاه، مرورگر، PostgreSQL، Staging یا Production نیست.

## مبنا و روش پذیرش

- مسیرهای واقعی از `app/src/main/java/com/example/ui/navigation/ArianaNavigation.kt` استخراج شدند. وجود کامپوزابل یا تصویر مرجع به‌تنهایی قابلیت عملیاتی نیست.
- نام `BackendMode.LiveSupabase` در اندروید باقی مانده ولی `data/remote/JahanRemoteDataSource.kt` و `JahanApi.kt` به API اختصاصی جهان‌نت وصل می‌شوند. Backend فعلی `backend/src/app.mjs`، `db.mjs`، `registration.mjs`، `assistance.mjs` و `passkeys.mjs` است.
- این ماتریس وضعیت سورس محلی را توصیف می‌کند. نسخه و معماری فعال سرور، نام دیتابیس زنده و انطباق deploy با این snapshot در این بررسی احراز نشده‌اند؛ هیچ دستور مهاجرت/انتشار نباید نام‌ها یا نسخه‌های قدیمی را بدون شناسایی هدف معتبر فرض کند.
- وب در snapshot شروع: `backend/web/index.html`، `app.js` و `app.css`. پنج بخش ورود، ثبت‌نام، تأیید دستگاه مدیر، مانده مشتری و صف ثبت‌نام مدیر دارد. «موجود» در جدول صرفاً حضور پیاده‌سازی در سورس را می‌رساند.
- تطابق نهایی هر سطر نیازمند تست واقعی با حساب‌های مصنوعی دو مشتری و مدیر در PostgreSQL جدا، مقایسه پاسخ API/DB و UI، تست خطا/آفلاین/رقابت و ثبت شواهد است. ستون پذیرش در شروع برای همه موارد «باز» است.
- فروش، قیمت، روش پرداخت و حواله فعال از حضور UI نتیجه گرفته نمی‌شود. فعال‌کردن خدمت/فروش و تأیید واقعی وصول پول، تصمیم مجاز مدیر است.

## صفحات عمومی و مشتری

مسیرهای فایل در این جدول نسبت به `app/src/main/java/com/example/` هستند.

| ID | صفحه / زیرقابلیت واقعی اندروید | مرجع سورس اندروید | قرارداد مشترک API | وضعیت وب در شروع | پذیرش |
|---|---|---|---|---|---|
| C01 | خوش‌آمد، برند، ورود، ثبت‌نام و مرور مهمان | `RouteWelcome` در `ui/navigation/ArianaNavigation.kt`؛ `ui/screens/AuthScreens.kt` | عمومی؛ بدون ایجاد حساب یا پول | صفحه خوش‌آمد/مرور مهمان مفقود | باز |
| C02 | فروشگاه مهمان: دسته/خدمت، بنر، بسته، قیمت و انتخاب ارز نمایش | `ui/screens/GuestStore.kt:64` | `GET /api/storefront` | مفقود | باز |
| C03 | جدایی نمایش کاتالوگ از خرید؛ ورود در آستانه خرید، حفظ محصول انتخابی | `GuestStore.kt`؛ `ArianaNavigation.kt:93` | قیمت معتبر و قابلیت خرید روی سرور؛ بدون پرداخت مهمان | مفقود | باز |
| C04 | ورود مشتری با شماره و رمز؛ پیام انتظار/رد ثبت‌نام | `ui/screens/AuthScreens.kt`؛ `data/remote/JahanApi.kt` | `POST /api/auth/password`؛ `/api/auth/refresh` | موجود؛ ظاهر متفاوت | باز |
| C05 | فرم ثبت‌نام نام، شماره، تذکره، ولایت اختیاری، رمز/تکرار | `ui/screens/GuestStore.kt:153`؛ `RouteRegister` | `POST /api/auth/register`؛ رمز bcrypt، تذکره رمزنگاری‌شده در سرور | موجود؛ ظاهر متفاوت | باز |
| C06 | فعال‌سازی دعوت/بازیابی حساب با کد خصوصی مدیر | `ui/screens/AuthScreens.kt`؛ `data/remote/JahanRemoteDataSource.kt` | `POST /api/assistance` با `redeem` | مفقود؛ نباید کد وارد log/source شود | باز |
| C07 | انتخاب اولیه ارز در وضعیت نیازمند انتخاب | `ArianaNavigation.kt:140`؛ `CurrencySelectionScreen` | `select_initial_currency` / `select_google_currency`؛ فقط مسیر مجاز سرور | مفقود؛ فعال‌بودن مسیر وابسته به نوع حساب | باز |
| C08 | خانه واقعی مشتری: نام/نقش/تصویر، موجودی، پنهان‌کردن مانده، میانبر کیف، بنر و شبکه محصولات | `ui/screens/ReferenceCustomerRoutes.kt:33`؛ `ReferenceAccountPages.kt:156` | profiles، wallets، banners، games | فقط نام و مانده ساده؛ بقیه مفقود | باز |
| C09 | دسته‌بندی واقعی خدمات، گروه‌بندی کاتالوگ، تازه‌سازی و empty/error | `ReferenceCustomerRoutes.kt:51`؛ `ReferenceCatalogPages.kt` | categories، games، catalog_products | مفقود | باز |
| C10 | ناوبری پایین خدمات/سفارش/کیف/منو و بازگشت | `ArianaNavigation.kt:219`؛ `AfghanReference.kt` | ندارد | مفقود | باز |
| C11 | منوی واقعی مشتری و خروج | `ReferenceCustomerRoutes.kt:67`؛ `ReferenceAccountPages.kt:110` | logout و مسیرهای مجاز | فقط خروج؛ منو مفقود | باز |
| C12 | پروفایل هویتی فقط خواندنی | `RouteIdentity`؛ `ReferenceAccountPages.kt:140` | profiles، شناسه ورود موجود | مفقود | باز |
| C13 | بازی‌ها/خدمات، جستجو/دسته، جزئیات و تب بسته/راهنما | `ui/screens/GameAndCheckoutScreens.kt`؛ `HomeAndServicesScreens.kt` | games، catalog_products، telecom_providers | مفقود | باز |
| C14 | علاقه‌مندی خدمات در دستگاه | `RouteGameDetails`؛ `ArianaRepository.toggleFavorite` | ترجیح محلی؛ اطلاعات مالی مستقل نیست | مفقود | باز |
| C15 | انترنت: اپراتور، بسته، شماره دریافت‌کننده | `HomeAndServicesScreens.kt`؛ `RouteInternetPackages` | catalog_products، telecom_providers؛ checkout مشترک | مفقود | باز |
| C16 | شارژ موبایل: اپراتور تشخیص/انتخاب، مبلغ سفارشی مجاز، مقصد | `HomeAndServicesScreens.kt`؛ `RouteMobileRecharge` | quote و اعتبارسنجی مقصد روی سرور | مفقود | باز |
| C17 | فیلترهای مرجع خدمات/کشورها؛ موارد فاقد کاتالوگ با empty واقعی | `ui/screens/ReferenceCategoryScreen.kt` | فیلتر روی کاتالوگ واقعی؛ کشور خارجی به معنی خدمت فعال نیست | مفقود؛ نباید پیشنهاد ساختگی ایجاد شود | باز |
| C18 | همه بسته‌ها / جستجوی محصول، بازی، انترنت و شارژ | `SearchScreen` در `HomeAndServicesScreens.kt` | catalog_products و کاتالوگ | مفقود | باز |
| C19 | مرور خرید، مقصد، توضیح، ارز ثابت کیف، موجودی ناکافی/شارژ | `GameAndCheckoutScreens.kt:173` | `place_order_quoted_v2` با قیمت/ارز مورد انتظار | مفقود | باز |
| C20 | بازیابی خرید و نتیجه نامعلوم، کلید ثابت، جلوگیری از ارسال تغییر‌یافته/دوباره | `JahanApi.PendingPurchase`؛ `CheckoutScreen`؛ `ArianaNavigation.kt:177` | کلید idempotency سفارش؛ تطبیق order از سرور | مفقود | باز |
| C21 | تأیید سفارش، شماره، رفتن به جزئیات یا خانه | `OrderConfirmationScreen`؛ `RouteOrderConfirmation` | orders؛ پاسخ ثبت اتمیک | مفقود | باز |
| C22 | سفارش‌های خود، جستجو و فیلتر وضعیت | `ui/screens/OrdersAndWalletScreens.kt` | `data/orders` تحت RLS | مفقود | باز |
| C23 | جزئیات، مقصد، مبلغ/ارز، دلیل لغو و تاریخچه وضعیت سفارش | `OrderDetailsScreen` در همان فایل | orders و order_status_history | مفقود | باز |
| C24 | کیف واقعی، ارز ثابت، شارژ، تاریخچه اخیر و درخواست‌های واریز/یادداشت مدیر | `ReferenceCustomerRoutes.kt:85`؛ `ReferenceAccountPages.kt:91` | wallets، deposit_requests، ledger_transactions | فقط مانده؛ بقیه مفقود | باز |
| C25 | افزایش موجودی با روش فعال همان ارز، snapshot/revision روش، مرجع، توضیح و تصویر خصوصی | `AddBalanceRequestScreen`؛ `PaymentMethodScreens.kt` | `submit_deposit_request_v2`؛ `files/receipts` | مفقود | باز |
| C26 | پیش‌نمایش، حذف و تعویض تصویر رسید شارژ، محدودیت 2 MiB | `ui/components/ArianaFormComponents.kt`؛ `ArianaRepository.kt:625` | JPEG/PNG/WebP؛ سرور magic bytes؛ رسید شارژ فعلی PDF ندارد | مفقود | باز |
| C27 | گردش حساب: فیلتر تاریخ، شماره دریافت‌کننده و متن/مبلغ | `ui/screens/ReferenceHistory.kt:35` | ledger_transactions + orders خود | مفقود | باز |
| C28 | گزارش مالی مشتری و پیوند تراکنش‌ها | `ui/screens/ReferenceMenuScreen.kt:42` | wallets خود | مفقود | باز |
| C29 | اعلان داخلی، خواندن یک/همه، زمان و وضعیت خوانده‌شده | `ProfileAndSupportScreens.kt:34` | notifications؛ `PATCH /api/data/notifications` | مفقود | باز |
| C30 | پروفایل حساب، خروج، نام/شماره/ارز/شناسه | `ProfileAndSupportScreens.kt:118` | profiles؛ logout | مفقود جز خروج | باز |
| C31 | ویرایش نام و شماره تماس اختیاری؛ جدایی شماره ورود | `ProfileAndSupportScreens.kt:350` | `PATCH /api/data/profiles?id=<own>` | مفقود | باز |
| C32 | تغییر رمز مشتری با رمز فعلی | `ProfileAndSupportScreens.kt:377`؛ `ArianaRepository.kt:719` | password sign-in / `auth/password/change`؛ احراز سروری | مفقود | باز |
| C33 | پشتیبانی: شماره، تلگرام، ایمیل؛ متن قوانین و حریم خصوصی/نسخه | `ProfileAndSupportScreens.kt:329` | app_settings | مفقود | باز |
| C34 | ترجیح زبان و اعلان دستگاه | `ProfileAndSupportScreens.kt:402` | محلی؛ پشتو با برچسب آماده‌سازی؛ انتخاب زبان به معنی ترجمه کامل نیست | مفقود | باز |
| C35 | وضعیت قطع اینترنت، cache آخرین داده و منع عملیات مالی آفلاین | `ArianaRepository.kt`؛ Room؛ `NetworkMonitor.kt` | no-store داده خصوصی؛ refresh و بازیابی سرور | وب timeout دارد؛ cache/حالت صفحات و همگام‌سازی کامل مفقود | باز |

## مدیر و عملیات مشترک

| ID | صفحه / زیرقابلیت واقعی اندروید | مرجع سورس اندروید (نسبت به مسیر بالا) | قرارداد مشترک API | وضعیت وب در شروع | پذیرش |
|---|---|---|---|---|---|
| M01 | ورود رمز مدیر و عامل شخصی؛ bootstrap و passkey دستگاه | `ManagerPasskeyScreen.kt`؛ `ArianaNavigation.kt:151` | `auth/passkey/begin,register,verify`؛ MFA/AAL2 و live session | موجود؛ ظاهر متفاوت | باز |
| M02 | تغییر رمز مدیر با رمز فعلی و تأیید تازه دستگاه | `ManagerPassword.kt` | `auth/passkey/password/begin,finish` | مفقود | باز |
| M03 | داشبورد واقعی: فروش تفکیک ارز و شمار سفارش/شارژ/مشتری | `AdminDashboardAndOrdersScreens.kt:40`؛ `AdminReportsScreen.kt` | admin_dashboard_counts، admin_financial_summary | مفقود | باز |
| M04 | صف ثبت‌نام، مشاهده تذکره خصوصی، تأیید هویت+مالکیت شماره، رد با دلیل | `GuestStore.kt:187` | manager/registrations؛ inspect/approve/reject | موجود؛ تنها بخش مدیریتی وب | باز |
| M05 | ایجاد مستقیم مشتری با هویت/شماره بررسی‌شده، انتخاب ارز و کد خصوصی تعیین رمز | `GuestStore.kt:256` | `POST /api/manager/customers/create` | مفقود | باز |
| M06 | فهرست مشتریان، جستجو، نقش/فعالیت و موجودی | `AdminUsersAndCatalogScreens.kt:37` | profiles + wallets؛ RLS مدیر MFA | مفقود | باز |
| M07 | جزئیات مشتری، فعال/تعلیق با حفظ دفتر | `AdminUsersAndCatalogScreens.kt:130` | admin_set_customer_active | مفقود | باز |
| M08 | تخصیص دستی اعتبار از صندوق همان ارز، سند/دلیل، مرور و idempotency | `AdminUsersAndCatalogScreens.kt:218` | admin_adjust_wallet_balance_v2 | مفقود؛ مانده مستقیم ویرایش نشود | باز |
| M09 | بازیابی همین حساب قدیمی با تأیید هویت و مالکیت شماره | `GuestStore.kt:250`؛ `AdminUserDetailScreen` | assistance recover_legacy_customer؛ قابلیت recoveryEnabled | مفقود؛ مشروط به اجازه سرور | باز |
| M10 | سفارش‌های مدیر: همه/فیلتر وضعیت/جستجو و مشتری | `AdminDashboardAndOrdersScreens.kt:184` | orders و profiles تحت RLS مدیر | مفقود | باز |
| M11 | مسئول اجرای سفارش، claim انحصاری، نتیجه مبهم و رفع ابهام با توضیح | `AdminDashboardAndOrdersScreens.kt:253` | jahan_order_execution read/claim/uncertain/resolved | مفقود؛ از SQL موجود حفظ شود | باز |
| M12 | تکمیل با مرجع، لغو با دلیل و یک refund، قفل نهایی | همان فایل | admin_update_order_status | مفقود | باز |
| M13 | هزینه مستند تکمیل سفارش، کنترل مقدار قبلی و گزارش سود ناقص | `AdminFulfillmentCostCard` در `AdminReportsScreen.kt` | admin_fulfillment_cost، admin_set_fulfillment_cost | مفقود | باز |
| M14 | صف شارژ، مشاهده سند/روش snapshot، قبول وصول یا رد با دلیل | `AdminDashboardAndOrdersScreens.kt:415` | deposit_requests؛ admin_review_deposit_request | مفقود؛ آپلود تأیید پول نیست | باز |
| M15 | دریافت خصوصی رسید شارژ صرفاً مشتری مالک/مدیر مجاز | `PrivateReceiptDialog` در همان فایل | `GET /api/files/receipts/<path>` با Bearer/RLS | مفقود | باز |
| M16 | کاتالوگ: فهرست/افزودن/ویرایش/بایگانی بسته؛ قیمت AFN/USD/TOMAN، ارزهای مجاز و فروش جدا از نمایش | `AdminUsersAndCatalogScreens.kt:282`؛ `AdminCatalogEditors.kt:43` | `POST /api/data/products`؛ trigger/RLS | مفقود | باز |
| M17 | خدمت/بازی: نوع، دسته، نام، توضیح، نیاز مقصد، محبوب/فعال، تصویر و ترتیب | `AdminCatalogEditors.kt:131` | data/games | مفقود | باز |
| M18 | اپراتورها: مشخصات، تصویر/برند، فعال و ترتیب | `AdminCatalogEditors.kt:186` | data/telecom_providers | مفقود | باز |
| M19 | دسته‌بندی‌ها: عنوان، slug، نوع، تصویر، فعال و ترتیب | `AdminCatalogEditors.kt:212` | data/categories | مفقود | باز |
| M20 | بنرها: عنوان/متن/هدف/تصویر، فعال و ترتیب؛ بایگانی امن | `AdminCatalogEditors.kt:238` | data/banners؛ delete API موجود ولی UI فعلی بایگانی را ترجیح می‌دهد | مفقود | باز |
| M21 | انتخاب/آپلود تصویر کاتالوگ و پیش‌نمایش | `CatalogMediaPicker.kt`؛ `CatalogMediaRemote.kt` | files/catalog-media؛ مسیر عمومی فقط کاتالوگ | مفقود | باز |
| M22 | قیمت خرید خصوصی محصول / هزینه مستند مرتبط سفارش | `TreasuryPanel.kt:73`؛ `AdminCatalogEditors.kt` | jahan_cost؛ p_previous برای هم‌زمانی | مفقود | باز |
| M23 | گزارش فروش تفکیک ارز، فروش تکمیل، credit/refund، هزینه/سود مستند | `AdminReportsScreen.kt:32` | admin_financial_summary | مفقود | باز |
| M24 | دفتر تراکنش با صفحه‌بندی cursor و مرجع/مشتری | `AdminReportsScreen.kt:71`؛ `AdminReportingRemote.kt` | admin_report_ledger | مفقود | باز |
| M25 | Audit Log با actor، عمل، جزئیات/زمان و صفحه‌بندی | `AdminReportsScreen.kt:79` | admin_report_audit | مفقود | باز |
| M26 | صندوق اصلی هر ارز: موجودی، کیف‌ها، افتتاحیه/تأمین/تخصیص/برگشت/اصلاح | `TreasuryPanel.kt:18` | jahan_treasury_report | مفقود | باز |
| M27 | صندوق: دوره روزانه/ماهانه/مجموع، فیلتر مشتری/مدیر/نوع/مبلغ، صفحه‌بندی | همان فایل | jahan_treasury_report با پارامترها | مفقود | باز |
| M28 | افتتاحیه و تأمین اعتبار با سند/دلیل و مرور؛ reverse سند با کلید ثابت | همان فایل | jahan_treasury_fund، jahan_treasury_reverse | مفقود | باز |
| M29 | روش‌های پرداخت: ایجاد/ویرایش/تصویر خصوصی/ارز/فعال/ترتیب/بایگانی با revision | `PaymentMethodScreens.kt`؛ `PaymentMethodsRemote.kt` | admin_save_payment_method، admin_archive_payment_method؛ files/netplus-payment-media | مفقود | باز |
| M30 | اعلان همگانی و تنظیم پشتیبانی/دستورالعمل/آپلود رسید | `AdminUsersAndCatalogScreens.kt:562` | notifications/broadcast؛ data/app_settings | مفقود | باز |
| M31 | کمک حساب/دعوت تأییدشده و بازیابی مشروط | `AdminAccountAssistanceUi.kt`؛ `AccountAssistanceOperator.kt` | assistance list/review/invite_verified/initiate_verified_recovery | مؤلفه در سورس است؛ همه مسیرهای آن در dashboard فعلی mount نشده‌اند؛ وب مفقود | باز |
| M32 | گردش/تعویض عامل TOTP قدیمی | `AdminTotpRotationUi.kt`؛ `AdminTotpRotation.kt` | auth/mfa؛ در تنظیم managerPasskeys مسدود/نامرتبط است | مبنای فعال فعلی passkey؛ TOTP UI را به‌عنوان قابلیت الزامی فعال کپی نکنید | باز/شرطی |

## حواله جدید: معیار مستقل هر دو رابط

در snapshot اولیه مسیر حواله، جدول درخواست یا آپلود PDF حواله وجود ندارد. این سطرها درخواست جدید کاربرند، نه قابلیت از قبل موجود.

| ID | قابلیت لازم | الزام Backend / داده | اندروید و وب در شروع | پذیرش |
|---|---|---|---|---|
| H01 | کارت حواله، فرم فرستنده/گیرنده/تلفن/کشور/شهر/مبلغ/ارز/توضیح؛ پیش‌تکمیل نام/تلفن مشتری | اعتبارسنجی سرور؛ هویت مالک از session | مفقود | باز |
| H02 | رسید JPEG/PNG/WebP/PDF، پیش‌نمایش، حذف/تعویض پیش از ثبت | محدودیت MIME + magic + اندازه؛ مسیر خصوصی؛ بدون آدرس عمومی | مفقود | باز |
| H03 | WhatsApp و IMO با لوگوی رسمی، شماره مدیریتی و fallback | هیچ شماره hardcode؛ فقط مقادیر معتبر مدیر | مفقود | باز |
| H04 | ثبت درخواست با کلید ثابت، تطبیق retry و جلوگیری از payload متفاوت | unique(user,idempotency_key)، transaction، بدون تغییر wallet/ledger | مفقود | باز |
| H05 | فهرست خود، جزئیات، تاریخچه و پنج وضعیت | pending/approved/processing/completed/rejected؛ مالکیت سرور | مفقود | باز |
| H06 | مدیریت مستقل، جستجو/وضعیت/ارز، مشاهده فرستنده/گیرنده و دانلود امن | مدیر فعال با MFA؛ query و index محدود/صفحه‌بندی | مفقود | باز |
| H07 | قبول، رد با دلیل، شروع و تکمیل؛ توضیح مدیر و تاریخچه | قفل سطر/نسخه مورد انتظار؛ جلوگیری از تصمیم متناقض هم‌زمان | مفقود | باز |
| H08 | گزارش تفکیک وضعیت و ارز | sum مبلغ هر ارز جدا؛ بدون سود/پرداخت فرضی | مفقود | باز |
| H09 | تنظیم شماره‌ها و فعال/غیرفعال‌کردن خدمت | اجازه مدیر، revision/Audit، پیش‌فرض غیرفعال | مفقود | باز |
| H10 | اعلان مشتری در تغییر وضعیت و Audit عملیات حساس/دسترسی رسید | یک transaction برای وضعیت+history+notification+audit؛ حداقل PII در log | مفقود | باز |
| H11 | بررسی دستی رسید؛ بدون برداشت کیف یا انتقال خودکار | آپلود/approved حواله ≠ تأیید پرداخت/حرکت پول | مفقود | باز |

## تطابق بصری و وضعیت‌های مشترک

| ID | معیار | مرجع اندروید | وضعیت وب اولیه | پذیرش |
|---|---|---|---|---|
| U01 | IRANSans در همه UI با وزن معمولی/متوسط/بولد | `ui/theme/Type.kt` و `res/font/iransansx_fanum_*.ttf` | Tahoma/Arial؛ فونت محلی مفقود | باز |
| U02 | رنگ اصلی #002CBB، متن #00196B، سطح سفید، زمینه #F7F9FC، خط #E8EDF4، سطح ملایم #F3F5F9 | `ui/theme/Color.kt` | #065bb3 و هدر تیره متفاوت | باز |
| U03 | خانه با BalancePanel و بافت موجود، کارت‌های سرویس 3 ستونی در مبایل | `ReferenceAccountPages.kt`، `AfghanReference.kt` | مفقود | باز |
| U04 | لوگو/آیکون‌های موجود، هدر، برگشت، منو، ناوبری پایین، empty art | `res/drawable-nodpi`؛ `ui/components/ReferenceUi.kt` | فقط brand.png | باز |
| U05 | کارت/دکمه/فرم/لیست/فیلتر/مودال و فاصله‌های نزدیک مرجع اندروید | `ReferenceAccountPages.kt`، `ArianaFormComponents.kt`، `ArianaCommerceComponents.kt` | sheet وب با فضای زیاد و سایه/اندازه متفاوت | باز |
| U06 | همه اعداد ASCII/انگلیسی و محاسبه دقیق minor units | `Formatters.kt`؛ `domain/model/Currency.kt` | موجودی وب عمداً فارسی‌سازی می‌شود؛ باید اصلاح شود. فونت Fanum هم از نظر glyph واقعی بررسی شود | باز |
| U07 | RTL درست، انگلیسی/تلفن/شناسه LTR، موبایل نزدیک اندروید و desktop واکنش‌گرا | `ReferenceFrame` و layout صفحات | RTL پایه هست؛ desktop/sidebar و صفحات تکمیلی مفقود | باز |
| U08 | loading/error/empty/offline/permission/disabled/confirmation و تمرکز دسترس‌پذیر | اجزای مشترک اندروید | notice/disabled/timeout پایه؛ سایر صفحات مفقود | باز |
| U09 | عدم تغییر ضروری‌نبودۀ ظاهر تأییدشده اندروید | UI فعلی مرجع است | تغییرات وب باید از همین دارایی/توکن‌ها استفاده کنند | باز |

## مرز میان قابلیت واقعی و نمایش مرجع

- `LiveHome` و `LiveCategories` و `LiveMenu` در `ReferenceCustomerRoutes.kt` مسیرهای live فعلی‌اند. همه اجزای قدیمی `HomeDashboardScreen` یا تصاویر debug الزام فعال محصول نیستند.
- در AccountMenu تنها callbackهای موجود نمایش داده می‌شوند: هویت، سفارش و پشتیبانی، سپس پیوندهای پروفایل/کیف/اعلان/گزارش/جستجو. سطح دسترسی نمایندگی، زیرمشتری، معرف، کمیسیون، حساب بانکی مشتری، PIN و همکاری مسیر عملیاتی live فعلی ندارند.
- `RouteNetwork` صفحه empty با پیوند پروفایل است؛ وجود آن به معنی شبکه نمایندگی نیست.
- تبدیل موجودی، برداشت و بانک در WalletOverview nullable هستند و LiveWallet آن‌ها را فعال نمی‌کند؛ هیچ منطق مالی برای این‌ها به‌عنوان parity ساخته یا فعال نشود.
- مسیرهای OTP/SMS و ثبت‌نام قدیمی در `JahanRemoteDataSource.kt` unavailable هستند؛ ثبت‌نام واقعی CustomerApplication → manager approval است. UI گوگل در live فعلی مرجع ثبت‌نام نیست.
- اعلان فعلی داخلی است. Push خارجی تأییدشده از این سورس/ماتریس نتیجه گرفته نمی‌شود.
- گزارش‌های مالی live از RPC سرور خوانده می‌شوند و اجازه نمایش داده نمونه به‌عنوان واقعی ندارند. سود بدون بهای مستند باید نامشخص بماند.

## شواهد لازم برای بستن ماتریس

1. ثبت test case و نتیجه واقعی برای هر سطر قابل اجرا، شامل مسیر موفق، داده نامعتبر، مشتری دوم و مدیر بدون MFA.
2. اثبات اتصال هر دو رابط به یک API و PostgreSQL مجاز؛ اختلاف cache پس از تغییر/بازگشت foreground بررسی شود.
3. ثبت حواله/رسید/تصمیم/تاریخچه/اعلان و Audit در همان DB آزمایشی؛ چک عدم تغییر مانده و ledger در تمام وضعیت‌های حواله.
4. تست ثبت هم‌زمان، retry پس از پاسخ نامعلوم، payload متفاوت با همان کلید، تصمیم دو مدیر، و دانلود/مسیر بدون مجوز.
5. مقایسه تصاویر موبایل حداقل 360 و 412 px و desktop، و بررسی glyph اعداد/فونت/لینک تماس، نصب/عدم نصب برنامه، preview/download رسید.
6. بکاپ معتبر source+DB+files و restore/reconciliation در محیط جدا؛ Release با همان signer و code بالاتر از بیشترین نسخه توزیع‌شده؛ ثبت commit/remote SHA و مسیر artifact واقعی.
7. ردیف پیاده‌سازی‌شده تا اجرای شاهد فوق «تأیید نهایی» نیست. خطای ابزار، محیط در دسترس نبودن و تست انجام‌نشده باید در گزارش نهایی جدا ذکر شوند.


## به‌روزرسانی سورس وب پس از ماتریس اولیه

ماتریس بالا snapshot اولیه است و عمداً به‌عنوان شاهد «قبل» تغییر داده نشده است. در این نوبت، portal.js / core.mjs و صفحات واقعی متصل به قراردادهای API برای گروه‌های مشتری، مدیر و حواله اضافه شده‌اند؛ شرح دقیق رفتار و حدود تست در [WEB-PARITY-IMPLEMENTATION.fa.md](WEB-PARITY-IMPLEMENTATION.fa.md) است.

- H01 تا H09 و UIهای اصلی U01 تا U08 در سورس وب متصل شده‌اند؛ تست مصنوعی مرورگر شامل PDF معتبر، یادداشت مستقل و چرخه وضعیت است. این عبارت به‌معنی بسته‌شدن پذیرش واقعی همه آن سطرها نیست.
- C27 به فیلترهای سروری تاریخ/شماره/متن دفتر با RLS و صفحه‌بندی متصل شده است. q مشتری/سفارش هم سروری است.
- M09، M13 و M22 مسیرهای مستقل بازیابی همین حساب، بهای مستند تحویل و هزینه مرتبط/قیمت خرید داخلی را حفظ می‌کنند.
- C35 هم‌ارزی کش آفلاین Room هنوز باز است. بارگذاری اولیه کاتالوگ وب برای هر منبع سقف 500 سطر دارد؛ داده بزرگ‌تر هنوز پذیرش نشده است.
- بخش مستقیم IMO در H03، هم‌ارزی بصری فیزیکی تمام صفحات، عملیات مالی/بازیابی و انتشار نهایی همچنان نیازمند شاهد واقعی‌اند. هیچ ستون «پذیرش» صرفاً با وجود سورس یا تست fixture بسته نشده است.
