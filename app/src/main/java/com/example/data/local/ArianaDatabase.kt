package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.remote.JahanConfig
import java.security.MessageDigest

@Database(
    entities = [
        UserEntity::class,
        WalletEntity::class,
        CategoryEntity::class,
        BannerEntity::class,
        GameServiceEntity::class,
        TelecomProviderEntity::class,
        ProductPackageEntity::class,
        OrderEntity::class,
        OrderStatusHistoryEntity::class,
        LedgerTransactionEntity::class,
        DepositRequestEntity::class,
        NotificationEntity::class,
        AuditLogEntity::class,
        AppSettingsEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class ArianaDatabase : RoomDatabase() {
    abstract fun arianaDao(): ArianaDao

    companion object {
        @Volatile
        private var INSTANCE: ArianaDatabase? = null

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE products ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE products ADD COLUMN requiresPlayerId INTEGER")
            }
        }
        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE orders ADD COLUMN receiptInfo TEXT")
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN catalogVisible INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE products ADD COLUMN imageKey TEXT NOT NULL DEFAULT ''")
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE games ADD COLUMN homeOrder INTEGER NOT NULL DEFAULT 1000")
                db.execSQL("ALTER TABLE games ADD COLUMN marketKind TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE games ADD COLUMN countryName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE games ADD COLUMN dialPrefix TEXT NOT NULL DEFAULT '+93'")
                db.execSQL("ALTER TABLE games ADD COLUMN nationalLength INTEGER NOT NULL DEFAULT 9")
                db.execSQL("ALTER TABLE games ADD COLUMN deliveryVerified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE providers ADD COLUMN logoKey TEXT NOT NULL DEFAULT ''")
            }
        }

        private fun cacheName(): String {
            if (!JahanConfig.isConfigured) return "arianagame_cache.db"
            val hostKey = MessageDigest.getInstance("SHA-256")
                .digest(JahanConfig.url.trimEnd('/').toByteArray(Charsets.UTF_8))
                .take(12).joinToString("") { "%02x".format(it.toInt() and 0xff) }
            return "arianagame_live_$hostKey.db"
        }

        fun getInstance(context: Context): ArianaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ArianaDatabase::class.java,
                    cacheName()
                ).addMigrations(MIGRATION_1_2,MIGRATION_2_3,MIGRATION_3_4,MIGRATION_4_5).build().also { INSTANCE = it }
            }
        }
    }
}
