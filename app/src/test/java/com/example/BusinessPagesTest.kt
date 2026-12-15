package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.data.repository.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36])
class BusinessPagesTest {
    @Test fun offlineWindowsPreserveBoundariesOwnershipLiteralSearchAndBalances() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),ArianaDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao=db.arianaDao()
            val users=(1..153).map { n->UserEntity("u"+n.toString().padStart(4,'0'),if(n==79)"Synthetic %_ literal" else "Synthetic $n","","","", "customer","AFN",true,null,1000L+(n%3)) }
            dao.insertUsers(users)
            dao.insertWallets(users.map { WalletEntity("w"+it.id,it.id,"AFN",9007199254740993L,1000) })
            dao.upsertNotifications((1..153).map{NotificationEntity("n"+it.toString().padStart(4,'0'),"one","synthetic","body","system",false,1000L+(it%3))}+
                NotificationEntity("other","two","private fixture","body","system",false,1001))
            val pages=BusinessPages(dao){false}
            var cursor:BusinessCursor?=null
            val ids=mutableListOf<String>()
            do {
                val page=pages.users(emptyMap(),cursor)
                assertTrue(page.rows.size<=50)
                assertTrue(page.rows.all{it.wallet?.balanceMinor==9007199254740993L})
                ids+=page.rows.map{it.user.id};cursor=page.next
            }while(cursor!=null)
            assertEquals(153,ids.size);assertEquals(153,ids.toSet().size)
            assertEquals(users.sortedWith(compareByDescending<UserEntity>{it.createdAtEpochMs}.thenBy{it.id}).map{it.id},ids)
            assertEquals(listOf("u0079"),pages.users(mapOf("q" to "%_"),null).rows.map{it.user.id})
            cursor=null;val notes=mutableListOf<String>()
            do {val page=pages.notifications(mapOf("user_id" to "one"),cursor);notes+=page.rows.map{it.id};cursor=page.next}while(cursor!=null)
            assertEquals(153,notes.toSet().size);assertFalse(notes.contains("other"))
            val first=pages.users(emptyMap(),null)
            pages.users(emptyMap(),first.next)
            assertEquals(first,pages.users(emptyMap(),null))
        }finally{db.close()}
    }

    @Test fun arrivalBurstCommitsOnlyACompleteSnapshotAndHandlesEmptyFirstSnapshot() {
        val tracker=ManagerOrderArrivalTracker()
        assertEquals(0,tracker.begin("a").finish())
        assertEquals(0L,tracker.boundaryFor("a"))
        val rows=(1..503).map{ManagerOrderArrival("n$it",10,true)}
        val failed=tracker.begin("a");failed.add(rows.take(250))
        assertEquals(0L,tracker.boundaryFor("a"))
        val complete=tracker.begin("a");rows.chunked(250).forEach(complete::add)
        assertEquals(503,complete.finish())
        val replay=tracker.begin("a");rows.chunked(250).forEach(replay::add)
        assertEquals(0,replay.finish())
        val next=tracker.begin("a");next.add(rows+ManagerOrderArrival("another",10,true))
        assertEquals(1,next.finish())
        val other=tracker.begin("b");other.add(rows);assertEquals(0,other.finish())
    }
}
