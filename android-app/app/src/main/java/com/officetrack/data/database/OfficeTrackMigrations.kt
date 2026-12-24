package com.officetrack.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sync_attempt_logs` (
                `id` TEXT NOT NULL,
                `queue_item_id` TEXT NOT NULL,
                `attempted_at` INTEGER NOT NULL,
                `result` TEXT NOT NULL,
                `error_message` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`queue_item_id`) REFERENCES `sync_queue_items`(`id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_sync_attempt_logs_queue_item_id_attempted_at` " +
                "ON `sync_attempt_logs` (`queue_item_id`, `attempted_at`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_attendance_events_device_id` " +
                "ON `attendance_events` (`device_id`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_tracking_sessions_device_id` " +
                "ON `tracking_sessions` (`device_id`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_expenses_category_id` " +
                "ON `expenses` (`category_id`)",
        )
    }

}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE gps_locations ADD COLUMN quality_status TEXT " +
                "NOT NULL DEFAULT 'ACCEPTED'",
        )
        db.execSQL(
            "ALTER TABLE gps_locations ADD COLUMN excluded_reason TEXT",
        )
        db.execSQL(
            "ALTER TABLE gps_locations ADD COLUMN distance_from_previous_m REAL",
        )
        db.execSQL(
            "ALTER TABLE gps_locations ADD COLUMN is_accepted INTEGER " +
                "NOT NULL DEFAULT 1",
        )
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE daily_travel_summaries ADD COLUMN " +
                "approval_status TEXT NOT NULL DEFAULT 'PENDING'",
        )
        db.execSQL(
            "ALTER TABLE daily_travel_summaries ADD COLUMN approved_distance_km REAL",
        )
        db.execSQL(
            "ALTER TABLE daily_travel_summaries ADD COLUMN rate_per_km_cents INTEGER",
        )
        db.execSQL(
            "ALTER TABLE daily_travel_summaries ADD COLUMN amount_cents INTEGER",
        )
        db.execSQL(
            "ALTER TABLE daily_travel_summaries ADD COLUMN currency TEXT",
        )
        db.execSQL(
            "ALTER TABLE daily_travel_summaries ADD COLUMN approved_by_id TEXT",
        )
        db.execSQL(
            "ALTER TABLE daily_travel_summaries ADD COLUMN approved_at INTEGER",
        )
        db.execSQL(
            "ALTER TABLE daily_travel_summaries ADD COLUMN rejection_comment TEXT",
        )
        db.execSQL("ALTER TABLE monthly_claims ADD COLUMN submitted_at INTEGER")
        db.execSQL("ALTER TABLE monthly_claims ADD COLUMN rejection_comment TEXT")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `claim_payments` (
                `id` TEXT NOT NULL,
                `claim_id` TEXT NOT NULL,
                `amount_cents` INTEGER NOT NULL,
                `currency` TEXT NOT NULL,
                `paid_on` INTEGER NOT NULL,
                `reference` TEXT NOT NULL,
                `paid_by_id` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`claim_id`) REFERENCES `monthly_claims`(`id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_claim_payments_claim_id` " +
                "ON `claim_payments` (`claim_id`)",
        )
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE expenses ADD COLUMN approval_status TEXT " +
                "NOT NULL DEFAULT 'PENDING'",
        )
        db.execSQL("ALTER TABLE expenses ADD COLUMN rejection_comment TEXT")
    }
}
