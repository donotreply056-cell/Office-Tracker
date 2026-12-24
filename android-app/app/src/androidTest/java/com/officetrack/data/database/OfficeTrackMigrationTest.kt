package com.officetrack.data.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfficeTrackMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OfficeTrackDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate1To2CreatesSyncAttemptLogs() {
        helper.createDatabase(TEST_DB, 1).close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            2,
            true,
            MIGRATION_1_2,
        )

        migrated.query(
            "SELECT COUNT(*) FROM sqlite_master " +
                "WHERE type = 'table' AND name = 'sync_attempt_logs'",
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun migrate2To3AddsGpsQualityColumns() {
        helper.createDatabase(TEST_DB_2_3, 2).close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB_2_3,
            3,
            true,
            MIGRATION_2_3,
        )

        migrated.query("PRAGMA table_info(gps_locations)").use { cursor ->
            val names = mutableSetOf<String>()
            while (cursor.moveToNext()) {
                names.add(cursor.getString(1))
            }
            assertTrue(names.contains("quality_status"))
            assertTrue(names.contains("excluded_reason"))
            assertTrue(names.contains("distance_from_previous_m"))
            assertTrue(names.contains("is_accepted"))
        }
        migrated.close()
    }

    @Test
    fun migrate3To4AddsTravelApprovalAndClaimPaymentStorage() {
        helper.createDatabase(TEST_DB_3_4, 3).close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB_3_4,
            4,
            true,
            MIGRATION_3_4,
        )

        migrated.query("PRAGMA table_info(daily_travel_summaries)").use { cursor ->
            val names = mutableSetOf<String>()
            while (cursor.moveToNext()) names.add(cursor.getString(1))
            assertTrue(names.contains("approval_status"))
            assertTrue(names.contains("approved_distance_km"))
            assertTrue(names.contains("amount_cents"))
            assertTrue(names.contains("rejection_comment"))
        }
        migrated.query("PRAGMA table_info(monthly_claims)").use { cursor ->
            val names = mutableSetOf<String>()
            while (cursor.moveToNext()) names.add(cursor.getString(1))
            assertTrue(names.contains("submitted_at"))
            assertTrue(names.contains("rejection_comment"))
        }
        migrated.query(
            "SELECT COUNT(*) FROM sqlite_master " +
                "WHERE type = 'table' AND name = 'claim_payments'",
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun migrate4To5AddsExpenseApprovalStorage() {
        helper.createDatabase(TEST_DB_4_5, 4).close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB_4_5,
            5,
            true,
            MIGRATION_4_5,
        )

        migrated.query("PRAGMA table_info(expenses)").use { cursor ->
            val names = mutableSetOf<String>()
            while (cursor.moveToNext()) names.add(cursor.getString(1))
            assertTrue(names.contains("approval_status"))
            assertTrue(names.contains("rejection_comment"))
        }
        migrated.close()
    }

    companion object {
        private const val TEST_DB = "officetrack-migration-test.db"
        private const val TEST_DB_2_3 = "officetrack-migration-2-3-test.db"
        private const val TEST_DB_3_4 = "officetrack-migration-3-4-test.db"
        private const val TEST_DB_4_5 = "officetrack-migration-4-5-test.db"
    }
}
