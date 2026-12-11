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
    version = 2,
    exportSchema = false
)
abstract class ArianaDatabase : RoomDatabase() {
    abstract fun arianaDao(): ArianaDao

    companion object {
        @Volatile
        private var INSTANCE: ArianaDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN catalogVisible INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE products ADD COLUMN imageKey TEXT NOT NULL DEFAULT ''")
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
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}
