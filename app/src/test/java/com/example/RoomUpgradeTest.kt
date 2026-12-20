package com.example
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.example.data.local.ArianaDatabase
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class RoomUpgradeTest {
    @Test fun preserveOldCatalog() {
        val context=RuntimeEnvironment.getApplication()
        val file="migration-"+java.util.UUID.randomUUID()+".db"
        fun helper(version:Int)=FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(file)
                .callback(object:SupportSQLiteOpenHelper.Callback(version){
                    override fun onCreate(db:SupportSQLiteDatabase){
                        db.execSQL("CREATE TABLE games(id TEXT PRIMARY KEY,name TEXT)")
                        db.execSQL("CREATE TABLE products(id TEXT PRIMARY KEY)")
                        db.execSQL("INSERT INTO products VALUES('pkg')")
                        db.execSQL("CREATE TABLE providers(id TEXT PRIMARY KEY)")
                        db.execSQL("INSERT INTO games VALUES('g','prior')")
                        db.execSQL("INSERT INTO providers VALUES('p')")
                    }
                    override fun onUpgrade(db:SupportSQLiteDatabase,oldVersion:Int,newVersion:Int){
                        if (oldVersion < 3) ArianaDatabase.MIGRATION_2_3.migrate(db)
                        if (newVersion == 5) ArianaDatabase.MIGRATION_4_5.migrate(db)
                    }
                }).build())
        try {
            helper(2).use{assertEquals(2,it.writableDatabase.version)}
            helper(3).use{helper->
                helper.writableDatabase.query("SELECT name,homeOrder,marketKind,deliveryVerified,logoKey FROM games,providers WHERE games.id='g' AND providers.id='p'").use{
                    assertTrue(it.moveToFirst())
                    assertEquals(listOf("prior","1000","","0",""),(0..4).map{n->it.getString(n)})
                }
            }
            helper(5).use { upgraded ->
                upgraded.writableDatabase.query("SELECT games.isArchived, products.isArchived, products.requiresPlayerId FROM games,products WHERE products.id='pkg' AND games.id='g'").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(0, it.getInt(0))
                    assertEquals(0, it.getInt(1))
                    assertTrue(it.isNull(2))
                }
            }
        } finally {context.deleteDatabase(file)}
    }
}
