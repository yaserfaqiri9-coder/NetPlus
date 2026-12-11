package com.example.data.local

import com.example.domain.model.*
import java.security.MessageDigest

object DemoSeedData {
    fun hashPassword(password: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(("ariana_salt_v1:$password").toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun seedIfEmpty(dao: ArianaDao) {
        if (dao.countUsers() > 0) return

        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        val day = 86_400_000L

        // 1. Users (Demo Customer matching reference screenshot "علی احمد" & Demo Admin)
        val customer = UserEntity(
            id = "user_ali_ahmad",
            fullName = "علی احمد",
            phone = "0700123456",
            email = "ali@arianagame.af",
            passwordHash = hashPassword("123456"),
            role = UserRole.CUSTOMER.dbValue,
            currency = Currency.AFN.code,
            isActive = true,
            avatarUrl = null,
            createdAtEpochMs = now - 30 * day
        )
        val admin = UserEntity(
            id = "admin_novatech",
            fullName = "مدیر سیستم نت پلاس",
            phone = "0799000111",
            email = "admin@arianagame.af",
            passwordHash = hashPassword("Admin@2026"),
            role = UserRole.ADMIN.dbValue,
            currency = Currency.AFN.code,
            isActive = true,
            avatarUrl = null,
            createdAtEpochMs = now - 60 * day
        )
        val customerUsd = UserEntity(
            id = "user_maryam_usd",
            fullName = "مریم کریمی",
            phone = "0788223344",
            email = "maryam@arianagame.af",
            passwordHash = hashPassword("123456"),
            role = UserRole.CUSTOMER.dbValue,
            currency = Currency.USD.code,
            isActive = true,
            avatarUrl = null,
            createdAtEpochMs = now - 14 * day
        )
        val customerToman = UserEntity(
            id = "user_omid_toman",
            fullName = "امید رحیمی",
            phone = "0777556677",
            email = "omid@arianagame.af",
            passwordHash = hashPassword("123456"),
            role = UserRole.CUSTOMER.dbValue,
            currency = Currency.TOMAN.code,
            isActive = true,
            avatarUrl = null,
            createdAtEpochMs = now - 10 * day
        )
        dao.insertUsers(listOf(customer, admin, customerUsd, customerToman))

        // 2. Wallets (12,500 AFN matches Reference Image 1)
        dao.insertWallets(
            listOf(
                WalletEntity("wal_ali", customer.id, Currency.AFN.code, 12500L, now),
                WalletEntity("wal_admin", admin.id, Currency.AFN.code, 50000L, now),
                WalletEntity("wal_maryam", customerUsd.id, Currency.USD.code, 4500L, now), // $45
                WalletEntity("wal_omid", customerToman.id, Currency.TOMAN.code, 3000000L, now) // 3,000,000 Toman
            )
        )

        // 3. Categories (Reference Image 2 Left)
        dao.insertCategories(
            listOf(
                CategoryEntity("cat_games", "games", "بازی‌ها", CategoryType.GAMES.dbValue, 1, true),
                CategoryEntity("cat_internet", "internet", "بسته‌های اینترنت", CategoryType.INTERNET.dbValue, 2, true),
                CategoryEntity("cat_recharge", "recharge", "شارژ موبایل", CategoryType.RECHARGE.dbValue, 3, true),
                CategoryEntity("cat_other", "other", "سایر خدمات", CategoryType.OTHER.dbValue, 4, true)
            )
        )

        // 4. Banners (Reference Image 1)
        dao.insertBanners(
            listOf(
                BannerEntity(
                    id = "ban_pubg",
                    title = "خرید سریع\nUC پابجی",
                    subtitle = "تحویل فوری و امن",
                    badge = "پرفروش‌ترین",
                    imageKey = "pubg",
                    targetGameId = "game_pubg",
                    sortOrder = 1,
                    isActive = true
                ),
                BannerEntity(
                    id = "ban_freefire",
                    title = "الماس فری فایر\nبا بهترین قیمت",
                    subtitle = "تحویل مطمئن و مستقیم",
                    badge = "تخفیف ویژه",
                    imageKey = "freefire",
                    targetGameId = "game_freefire",
                    sortOrder = 2,
                    isActive = true
                ),
                BannerEntity(
                    id = "ban_internet",
                    title = "بسته‌های اینترنت\nشبکه‌های افغانستان",
                    subtitle = "روشن، اتصالات، افغان بیسیم",
                    badge = "همه‌روزه",
                    imageKey = "cod",
                    targetGameId = "game_internet",
                    sortOrder = 3,
                    isActive = true
                )
            )
        )

        // 5. Games & Digital Services
        dao.insertGames(
            listOf(
                GameServiceEntity(
                    id = "game_pubg",
                    categoryId = "cat_games",
                    name = "PUBG Mobile",
                    subtitle = "خرید UC",
                    description = "خرید UC سریع و مطمئن",
                    imageKey = "pubg",
                    badgeText = "محبوب",
                    serviceType = ServiceType.GAME_TOPUP.dbValue,
                    requiresPlayerId = true,
                    isPopular = true,
                    isActive = true
                ),
                GameServiceEntity(
                    id = "game_freefire",
                    categoryId = "cat_games",
                    name = "Free Fire",
                    subtitle = "خرید جم",
                    description = "خرید مستقیم جم فری فایر با Player ID",
                    imageKey = "freefire",
                    badgeText = "پرفروش",
                    serviceType = ServiceType.GAME_TOPUP.dbValue,
                    requiresPlayerId = true,
                    isPopular = true,
                    isActive = true
                ),
                GameServiceEntity(
                    id = "game_cod",
                    categoryId = "cat_games",
                    name = "Call of Duty",
                    subtitle = "خرید CP",
                    description = "شارژ سریع CP کالاف دیوتی موبایل",
                    imageKey = "cod",
                    badgeText = "جدید",
                    serviceType = ServiceType.GAME_TOPUP.dbValue,
                    requiresPlayerId = true,
                    isPopular = true,
                    isActive = true
                ),
                GameServiceEntity(
                    id = "game_recharge",
                    categoryId = "cat_recharge",
                    name = "شارژ موبایل افغانستان",
                    subtitle = "کردیت مستقیم",
                    description = "ارسال کردیت به تمام شبکه‌های مخابراتی افغانستان",
                    imageKey = "recharge",
                    badgeText = "۵ شبکه",
                    serviceType = ServiceType.MOBILE_RECHARGE.dbValue,
                    requiresPlayerId = false,
                    isPopular = false,
                    isActive = true
                ),
                GameServiceEntity(
                    id = "game_internet",
                    categoryId = "cat_internet",
                    name = "بسته‌های اینترنت",
                    subtitle = "انترنت ماهانه و هفته‌وار",
                    description = "بسته‌های فعال اینترنت شبکه‌های مخابراتی افغانستان",
                    imageKey = "internet",
                    badgeText = "تضمین‌شده",
                    serviceType = ServiceType.INTERNET_PACKAGE.dbValue,
                    requiresPlayerId = false,
                    isPopular = false,
                    isActive = true
                )
            )
        )

        // 6. Afghanistan Telecom Providers
        dao.insertProviders(
            listOf(
                TelecomProviderEntity("prov_awcc", "AWCC", "Afghan Wireless", "افغان بیسیم (AWCC)", 0xFF0066B3, true),
                TelecomProviderEntity("prov_roshan", "ROSHAN", "Roshan", "روشن (Roshan)", 0xFFE30613, true),
                TelecomProviderEntity("prov_etisalat", "ETISALAT", "Etisalat", "اتصالات (Etisalat)", 0xFF719E19, true),
                TelecomProviderEntity("prov_atoma", "ATOMA", "ATOMA", "اتوما (ATOMA)", 0xFFE85D04, true),
                TelecomProviderEntity("prov_salaam", "SALAAM", "Salaam", "سلام (Salaam)", 0xFF00875A, true)
            )
        )

        // 7. Packages (Independent AFN, USD minor, TOMAN prices!)
        dao.insertProducts(
            listOf(
                // PUBG Mobile UC Packages (matching Reference Image 2 Middle)
                ProductPackageEntity("pkg_pubg_60", "game_pubg", null, "60 UC", "بسته استندرد", "PACKAGES", "60 UC", null, "تحویل مستقیم به Player ID پابجی موبایل", 63L, 99L, 65000L, true, 1),
                ProductPackageEntity("pkg_pubg_300", "game_pubg", null, "300 UC", "پرفروش‌ترین بسته", "PACKAGES", "300 UC + 25 Bonus", null, "مناسب برای رویال پس و آیتم‌ها", 285L, 449L, 295000L, true, 2),
                ProductPackageEntity("pkg_pubg_600", "game_pubg", null, "600 UC", "بسته رویال پس", "PACKAGES", "600 UC + 60 Bonus", null, "تحویل مطمئن و سریع", 560L, 899L, 580000L, true, 3),
                ProductPackageEntity("pkg_pubg_1500", "game_pubg", null, "1500 UC", "بسته حرفه‌ای", "PACKAGES", "1500 UC + 300 Bonus", null, "بهترین انتخاب برای بازیکنان حرفه‌ای", 1420L, 2199L, 1450000L, true, 4),
                ProductPackageEntity("pkg_pubg_rp", "game_pubg", null, "کارت ارتقای رویال پس", "بسته ویژه فصل", "VARIETY", "Elite Pass", "یک فصل", "فعال‌سازی سریع رویال پس فصل جاری", 620L, 999L, 640000L, true, 5),
                ProductPackageEntity("pkg_pubg_prime", "game_pubg", null, "اشتراک Prime Plus", "بسته متنوع", "VARIETY", "Prime Plus", "30 روز", "دریافت UC روزانه در پابجی موبایل", 690L, 1099L, 710000L, true, 6),

                // Free Fire Diamonds
                ProductPackageEntity("pkg_ff_100", "game_freefire", null, "100 جم", "بسته پایه", "PACKAGES", "100 Diamonds", null, "شارژ مستقیم الماس فری فایر", 75L, 110L, 78000L, true, 1),
                ProductPackageEntity("pkg_ff_310", "game_freefire", null, "310 جم", "پرفروش", "PACKAGES", "310 Diamonds", null, "مناسب برای رویدادهای ویژه", 220L, 320L, 230000L, true, 2),
                ProductPackageEntity("pkg_ff_520", "game_freefire", null, "520 جم", "بسته محبوب", "PACKAGES", "520 Diamonds", null, "شارژ سریع با آیدی بازیکن", 365L, 525L, 375000L, true, 3),
                ProductPackageEntity("pkg_ff_1000", "game_freefire", null, "1060 جم", "بسته بزرگ", "PACKAGES", "1060 Diamonds", null, "بسته اقتصادی الماس فری فایر", 710L, 1020L, 740000L, true, 4),
                ProductPackageEntity("pkg_ff_weekly", "game_freefire", null, "عضویت هفتگی", "بسته متنوع", "VARIETY", "Weekly Membership", "7 روز", "الماس روزانه به مدت ۷ روز", 145L, 199L, 150000L, true, 5),

                // Call of Duty CP
                ProductPackageEntity("pkg_cod_80", "game_cod", null, "80 CP", "بسته پایه", "PACKAGES", "80 CP", null, "شارژ مستقیم اکانت کالاف دیوتی", 80L, 115L, 82000L, true, 1),
                ProductPackageEntity("pkg_cod_420", "game_cod", null, "420 CP", "بسته بتل پس", "PACKAGES", "420 CP", null, "مناسب برای بتل پس کالاف دیوتی", 380L, 549L, 395000L, true, 2),
                ProductPackageEntity("pkg_cod_880", "game_cod", null, "880 CP", "بسته ویژه", "PACKAGES", "880 CP", null, "تحویل فوری توسط تیم نت پلاس", 740L, 1050L, 760000L, true, 3),

                // Mobile Recharge Products
                ProductPackageEntity("pkg_rec_50", "game_recharge", null, "50 افغانی کردیت", "کردیت موبایل", "PACKAGES", "50 AFN", null, "شارژ مستقیم سیم‌کارت", 52L, 75L, 55000L, true, 1),
                ProductPackageEntity("pkg_rec_100", "game_recharge", null, "100 افغانی کردیت", "کردیت موبایل", "PACKAGES", "100 AFN", null, "شارژ مستقیم سیم‌کارت", 104L, 145L, 108000L, true, 2),
                ProductPackageEntity("pkg_rec_250", "game_recharge", null, "250 افغانی کردیت", "کردیت موبایل", "PACKAGES", "250 AFN", null, "شارژ مستقیم سیم‌کارت", 258L, 360L, 265000L, true, 3),
                ProductPackageEntity("pkg_rec_500", "game_recharge", null, "500 افغانی کردیت", "کردیت موبایل", "PACKAGES", "500 AFN", null, "شارژ مستقیم سیم‌کارت", 515L, 710L, 530000L, true, 4),

                // Internet Packages (Afghanistan Operators)
                ProductPackageEntity("pkg_net_awcc_5gb", "game_internet", "prov_awcc", "5 GB ماهانه افغان بیسیم", "اینترنت پرسرعت", "PACKAGES", "5 GB", "30 روز", "بسته 5 گیگابایت ماهانه شبکه AWCC", 260L, 360L, 270000L, true, 1),
                ProductPackageEntity("pkg_net_awcc_15gb", "game_internet", "prov_awcc", "15 GB ماهانه افغان بیسیم", "بسته اقتصادی", "PACKAGES", "15 GB", "30 روز", "بسته 15 گیگابایت ماهانه شبکه AWCC", 590L, 820L, 610000L, true, 2),
                ProductPackageEntity("pkg_net_roshan_6gb", "game_internet", "prov_roshan", "6 GB ماهانه روشن", "اینترنت 4G", "PACKAGES", "6 GB", "30 روز", "بسته 6 گیگابایت ماهانه شبکه روشن", 295L, 410L, 305000L, true, 3),
                ProductPackageEntity("pkg_net_roshan_20gb", "game_internet", "prov_roshan", "20 GB ماهانه روشن", "بسته پرفروش", "PACKAGES", "20 GB", "30 روز", "بسته 20 گیگابایت ماهانه شبکه روشن", 760L, 1050L, 780000L, true, 4),
                ProductPackageEntity("pkg_net_etisalat_10gb", "game_internet", "prov_etisalat", "10 GB ماهانه اتصالات", "اینترنت پرسرعت", "PACKAGES", "10 GB", "30 روز", "بسته 10 گیگابایت ماهانه اتصالات", 430L, 590L, 445000L, true, 5),
                ProductPackageEntity("pkg_net_atoma_8gb", "game_internet", "prov_atoma", "8 GB ماهانه اتوما", "اینترنت شبانه و روزانه", "PACKAGES", "8 GB", "30 روز", "بسته 8 گیگابایت ماهانه اتوما", 340L, 470L, 350000L, true, 6),
                ProductPackageEntity("pkg_net_salaam_12gb", "game_internet", "prov_salaam", "12 GB ماهانه سلام", "اینترنت 4G سلام", "PACKAGES", "12 GB", "30 روز", "بسته 12 گیگابایت ماهانه شبکه سلام", 390L, 540L, 405000L, true, 7)
            )
        )

        // 8. Orders (matching Reference Image 2 Right!)
        val ord1 = OrderEntity(
            id = "ord_125436",
            orderNumber = "#AG125436",
            userId = customer.id,
            productId = "pkg_pubg_300",
            productTitle = "PUBG",
            packageLabel = "300 UC - PUBG",
            serviceType = ServiceType.GAME_TOPUP.dbValue,
            recipientId = "5192847301",
            notes = "",
            currency = Currency.AFN.code,
            priceMinor = 285L,
            status = OrderStatus.COMPLETED.dbValue,
            rejectionReason = null,
            idempotencyKey = "seed_ord_1",
            imageKey = "pubg",
            createdAtEpochMs = now - 2 * hour,
            updatedAtEpochMs = now - hour
        )
        val ord2 = OrderEntity(
            id = "ord_125431",
            orderNumber = "#AG125431",
            userId = customer.id,
            productId = "pkg_ff_1000",
            productTitle = "Free Fire",
            packageLabel = "1000 جم - Free Fire",
            serviceType = ServiceType.GAME_TOPUP.dbValue,
            recipientId = "204918273",
            notes = "",
            currency = Currency.AFN.code,
            priceMinor = 710L,
            status = OrderStatus.PROCESSING.dbValue,
            rejectionReason = null,
            idempotencyKey = "seed_ord_2",
            imageKey = "freefire",
            createdAtEpochMs = now - 5 * hour,
            updatedAtEpochMs = now - 5 * hour
        )
        val ord3 = OrderEntity(
            id = "ord_125420",
            orderNumber = "#AG125420",
            userId = customer.id,
            productId = "pkg_net_awcc_5gb",
            productTitle = "افغان بیسیم",
            packageLabel = "بسته اینترنت 5 گیگابایت افغان بیسیم",
            serviceType = ServiceType.INTERNET_PACKAGE.dbValue,
            recipientId = "0700123456",
            notes = "شماره دوم",
            currency = Currency.AFN.code,
            priceMinor = 260L,
            status = OrderStatus.CANCELLED.dbValue,
            rejectionReason = "شماره مشترک موقتاً مسدود بود — وجه برگشت داده شد.",
            idempotencyKey = "seed_ord_3",
            imageKey = "internet",
            createdAtEpochMs = now - day,
            updatedAtEpochMs = now - day + hour
        )
        dao.upsertOrders(listOf(ord1, ord2, ord3))

        dao.insertOrderHistories(
            listOf(
                OrderStatusHistoryEntity("osh_1", ord1.id, null, OrderStatus.PROCESSING.dbValue, "علی احمد", "سفارش ثبت شد", now - 2 * hour),
                OrderStatusHistoryEntity("osh_2", ord1.id, OrderStatus.PROCESSING.dbValue, OrderStatus.COMPLETED.dbValue, "مدیر سیستم", "UC با موفقیت ارسال شد", now - hour),
                OrderStatusHistoryEntity("osh_3", ord2.id, null, OrderStatus.PROCESSING.dbValue, "علی احمد", "در صف انجام مدیر", now - 5 * hour),
                OrderStatusHistoryEntity("osh_4", ord3.id, null, OrderStatus.PROCESSING.dbValue, "علی احمد", "سفارش ثبت شد", now - day),
                OrderStatusHistoryEntity("osh_5", ord3.id, OrderStatus.PROCESSING.dbValue, OrderStatus.CANCELLED.dbValue, "مدیر سیستم", "لغو و برگشت مبلغ به کیف پول", now - day + hour)
            )
        )

        // 9. Ledger Transactions
        dao.upsertLedgerEntries(
            listOf(
                LedgerTransactionEntity("led_1", customer.id, "wal_ali", LedgerType.MANUAL_DEPOSIT.dbValue, 13495L, true, Currency.AFN.code, 0L, 13495L, "CASH-KABUL-001", "شارژ نقدی در دفتر مرکزی کابل", admin.id, "seed_led_1", now - 2 * day),
                LedgerTransactionEntity("led_2", customer.id, "wal_ali", LedgerType.ORDER_DEBIT.dbValue, 260L, false, Currency.AFN.code, 13495L, 13235L, ord3.id, "کسر بابت سفارش #AG125420", null, "seed_led_2", now - day),
                LedgerTransactionEntity("led_3", customer.id, "wal_ali", LedgerType.ORDER_REFUND.dbValue, 260L, true, Currency.AFN.code, 13235L, 13495L, ord3.id, "برگشت وجه سفارش لغوشده #AG125420", admin.id, "refund_${ord3.id}", now - day + hour),
                LedgerTransactionEntity("led_4", customer.id, "wal_ali", LedgerType.ORDER_DEBIT.dbValue, 710L, false, Currency.AFN.code, 13495L, 12785L, ord2.id, "کسر بابت سفارش #AG125431", null, "seed_led_4", now - 5 * hour),
                LedgerTransactionEntity("led_5", customer.id, "wal_ali", LedgerType.ORDER_DEBIT.dbValue, 285L, false, Currency.AFN.code, 12785L, 12500L, ord1.id, "کسر بابت سفارش #AG125436", null, "seed_led_5", now - 2 * hour)
            )
        )

        // 10. Deposit Requests
        dao.upsertDepositRequests(
            listOf(
                DepositRequestEntity("dep_1", customer.id, customer.fullName, Currency.AFN.code, 2500L, "AZIZI-88421", "رسید واریزی بانکی", null, DepositStatus.PENDING.dbValue, null, now - 3 * hour, null)
            )
        )

        // 11. Notifications
        dao.upsertNotifications(
            listOf(
                NotificationEntity("not_1", customer.id, "سفارش #AG125436 تکمیل شد", "بسته 300 UC پابجی با موفقیت به حساب شما ارسال گردید.", "order_completed", false, now - hour),
                NotificationEntity("not_2", customer.id, "برگشت وجه سفارش #AG125420", "مبلغ 260 افغانی بابت لغو سفارش بسته اینترنت به کیف پول شما بازگشت.", "order_refund", false, now - day + hour),
                NotificationEntity("not_3", customer.id, "خوش آمدید به NetPlus", "سفارش‌های بازی و شارژ مخابراتی با تحویل مطمئن و پشتیبانی همیشگی.", "admin_broadcast", true, now - 3 * day)
            )
        )

        // 12. Audit Log & Settings
        dao.insertAuditLog(
            AuditLogEntity("aud_1", admin.id, admin.fullName, "MANUAL_DEPOSIT", "wallet", "wal_ali", "شارژ اولیه حساب علی احمد به مبلغ 13,495 افغانی", now - 2 * day)
        )
        dao.upsertSettings(
            AppSettingsEntity(
                id = 1,
                supportPhone = "+93 700 123 456",
                supportTelegram = "",
                supportEmail = "",
                paymentInstructions = "لطفاً مبلغ مورد نظر را به یکی از حساب‌های رسمی یا نمایندگی NetPlus پرداخت کرده و شماره پیگیری و تصویر رسید را ثبت نمایید. موجودی پس از تایید مدیر افزایش می‌یابد.",
                termsText = "تمامی سفارشات پس از بررسی توسط تیم اجرایی به‌صورت دستی انجام می‌شوند. مسئولیت صحت Player ID یا شماره موبایل بر عهده خریدار است.",
                privacyText = "اطلاعات حساب و تراکنش‌های شما به‌صورت رمزنگاری‌شده و محرمانه در سرورهای امن نگهداری می‌شوند.",
                receiptUploadEnabled = true,
                appVersion = "1.0.0"
            )
        )
    }
}
