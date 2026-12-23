package com.personalfinance.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Versioned database migrations registry.
 * Destructive migrations are intentionally disabled to prevent loss of financial history.
 */
object DatabaseMigrations {
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `pending_notification_events` (
                    `id` TEXT NOT NULL,
                    `bank_code` TEXT NOT NULL,
                    `package_name` TEXT NOT NULL,
                    `source_identifier` TEXT NOT NULL,
                    `content_hash` TEXT NOT NULL,
                    `detected_direction` TEXT,
                    `detected_type` TEXT,
                    `detected_amount_minor` INTEGER,
                    `suggested_account_id` TEXT,
                    `suggested_category_id` TEXT,
                    `product_hint` TEXT,
                    `redacted_summary` TEXT NOT NULL,
                    `reference` TEXT,
                    `reason` TEXT NOT NULL,
                    `status` TEXT NOT NULL,
                    `resolved_transaction_id` TEXT,
                    `notification_id` INTEGER NOT NULL,
                    `posted_at_utc_millis` INTEGER NOT NULL,
                    `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `idx_pending_notif_source_hash` ON `pending_notification_events` (`source_identifier`, `content_hash`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `idx_pending_notif_status_date` ON `pending_notification_events` (`status`, `posted_at_utc_millis`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `idx_pending_notif_bank` ON `pending_notification_events` (`bank_code`)",
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_2,
    )
}
