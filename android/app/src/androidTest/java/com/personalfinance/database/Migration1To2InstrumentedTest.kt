package com.personalfinance.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.personalfinance.database.migrations.DatabaseMigrations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented Room migration test verifying MIGRATION_1_2 directly against the
 * exported schemas (1.json -> 2.json) and ensuring zero loss of existing v1 data.
 */
@RunWith(AndroidJUnit4::class)
class Migration1To2InstrumentedTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FinanceDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate1To2_validatesSchemaAndPreservesExistingData() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL("INSERT INTO banks (code, name, active) VALUES ('NEQUI', 'Nequi', 1)")
            execSQL(
                """
                INSERT INTO accounts (id, bank_code, name, product_type, initial_balance_minor, cutoff_date, currency, status, created_at, updated_at)
                VALUES ('acc-1', 'NEQUI', 'Nequi Principal', 'DEPOSIT', 10000000, 1700000000000, 'COP', 'ACTIVE', 1700000000000, 1700000000000)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO categories (id, name, type, icon, color, is_system, created_at, updated_at)
                VALUES ('exp-food', 'Alimentación', 'EXPENSE', 'restaurant-outline', '#ea580c', 1, 1700000000000, 1700000000000)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO transactions (id, account_id, category_id, direction, type, amount_minor, currency, description, reference, transaction_at, status, created_at, updated_at)
                VALUES ('tx-1', 'acc-1', 'exp-food', 'DEBIT', 'EXPENSE', 2500000, 'COP', 'Almuerzo', 'REF-1', 1700000100000, 'CONFIRMED', 1700000100000, 1700000100000)
                """.trimIndent(),
            )
            close()
        }

        val migratedDb = helper.runMigrationsAndValidate(
            TEST_DB,
            5,
            true,
            DatabaseMigrations.MIGRATION_1_2,
            DatabaseMigrations.MIGRATION_2_3,
            DatabaseMigrations.MIGRATION_3_4,
            DatabaseMigrations.MIGRATION_4_5,
        )

        migratedDb.query("SELECT id, description, amount_minor FROM transactions WHERE id = 'tx-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("tx-1", cursor.getString(0))
            assertEquals("Almuerzo", cursor.getString(1))
            assertEquals(2_500_000L, cursor.getLong(2))
        }

        migratedDb.query("SELECT billing_closing_day, payment_due_day FROM accounts WHERE id = 'acc-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
            assertTrue(cursor.isNull(1))
        }

        // Verify unique index (source_identifier, content_hash) on new table.
        migratedDb.execSQL(
            """
            INSERT INTO pending_notification_events (
                id, bank_code, package_name, source_identifier, content_hash,
                redacted_summary, reason, status, notification_id,
                posted_at_utc_millis, created_at, updated_at
            ) VALUES (
                'ev-1', 'NEQUI', 'com.nequi.MobileApp', 'src-1', 'hash-1',
                'Envío por Nequi', 'MISSING_AMOUNT', 'PENDING', 10001,
                1700000200000, 1700000200000, 1700000200000
            )
            """.trimIndent(),
        )
        migratedDb.execSQL(
            """
            INSERT OR IGNORE INTO pending_notification_events (
                id, bank_code, package_name, source_identifier, content_hash,
                redacted_summary, reason, status, notification_id,
                posted_at_utc_millis, created_at, updated_at
            ) VALUES (
                'ev-dup', 'NEQUI', 'com.nequi.MobileApp', 'src-1', 'hash-1',
                'Envío por Nequi', 'MISSING_AMOUNT', 'PENDING', 10002,
                1700000200000, 1700000200000, 1700000200000
            )
            """.trimIndent(),
        )
        migratedDb.query("SELECT COUNT(*) FROM pending_notification_events").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        migratedDb.close()
    }

    companion object {
        private const val TEST_DB = "migration-1-to-2-test.db"
    }
}
