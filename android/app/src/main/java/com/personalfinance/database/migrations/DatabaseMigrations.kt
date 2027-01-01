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

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `idx_transactions_status_date` ON `transactions` (`status`, `transaction_at`)",
            )
        }
    }

    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "INSERT OR IGNORE INTO `banks` (`code`, `name`, `active`) VALUES ('CASH', 'Efectivo', 1)",
            )
        }
    }

    /** Adds the optional credit-card billing cycle columns (non destructive, nullable). */
    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `billing_closing_day` INTEGER")
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `payment_due_day` INTEGER")
        }
    }

    /** Adds per-account 4x1000 (GMF) flag and seeds the system GMF expense category (non destructive). */
    val MIGRATION_5_6: Migration = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `gmf_enabled` INTEGER NOT NULL DEFAULT 0")
            val now = System.currentTimeMillis()
            db.execSQL(
                "INSERT OR IGNORE INTO `categories` (`id`, `name`, `type`, `icon`, `color`, `is_system`, `created_at`, `updated_at`) VALUES (?, ?, 'EXPENSE', ?, ?, 1, ?, ?)",
                arrayOf("exp-gmf-4x1000", "Impuestos / 4x1000", "receipt-outline", "#d97706", now, now),
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
    )
}
