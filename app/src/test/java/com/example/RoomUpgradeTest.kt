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
                        db.execSQL("CREATE TABLE providers(id TEXT PRIMARY KEY)")
                        db.execSQL("INSERT INTO games VALUES('g','prior')")
                        db.execSQL("INSERT INTO providers VALUES('p')")
                    }
                    override fun onUpgrade(db:SupportSQLiteDatabase,oldVersion:Int,newVersion:Int){
                        ArianaDatabase.MIGRATION_2_3.migrate(db)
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
        } finally {context.deleteDatabase(file)}
    }
}
