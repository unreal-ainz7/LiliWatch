package com.liliwatch.tv.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryMigrationTest {
    @Test
    fun migration2To3CreatesSearchHistoryWithoutDroppingExistingData() {
        val statements = mutableListOf<String>()
        val database = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL") {
                statements += args!![0] as String
                null
            } else {
                error("Unexpected database call: ${method.name}")
            }
        } as SupportSQLiteDatabase

        LiliWatchDatabase.MIGRATION_2_3.migrate(database)

        assertEquals(
            listOf(
                "CREATE TABLE IF NOT EXISTS `search_history` (" +
                    "`query` TEXT NOT NULL, `searchedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`query`))",
            ),
            statements,
        )
    }
}
