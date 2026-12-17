package com.vibecodear.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), VibecodearDatabase::class.java)

    @Test fun `v1 projects survive migration to v2 and new tables work`() {
        helper.createDatabase("migration-test", 1).use { db ->
            db.execSQL(
                "INSERT INTO projects (id, name, description, type, status, objectives, target_users, constraints, technologies, archived, created_at, updated_at) " +
                    "VALUES ('p1', 'Tienda', '', 'WEB', 'IDEA', '', '', '', '[\"Kotlin\"]', 0, 1, 2)",
            )
        }
        helper.runMigrationsAndValidate("migration-test", 2, true).use { db ->
            db.query("SELECT name, technologies FROM projects WHERE id = 'p1'").use {
                it.moveToFirst()
                assertEquals("Tienda", it.getString(0))
                assertEquals("[\"Kotlin\"]", it.getString(1))
            }
            db.execSQL("INSERT INTO blueprints (project_id, json, updated_at) VALUES ('p1', '{}', 3)")
            db.execSQL("PRAGMA foreign_keys = ON")
            db.execSQL("DELETE FROM projects WHERE id = 'p1'")
            db.query("SELECT COUNT(*) FROM blueprints").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        }
    }
}
