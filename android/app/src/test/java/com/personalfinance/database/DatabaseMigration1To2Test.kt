package com.personalfinance.database

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteTransactionListener
import android.os.CancellationSignal
import android.util.Pair
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.SupportSQLiteStatement
import com.personalfinance.database.migrations.DatabaseMigrations
import com.personalfinance.domain.deduplication.Sha256Hasher
import com.personalfinance.integrations.ParserResult
import com.personalfinance.integrations.nequi.NequiParser
import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.RawBankNotification
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class DatabaseMigration1To2Test {

    @Test
    fun `MIGRATION_1_2 creates pending_notification_events non-destructively with required indices`() {
        val executedSql = mutableListOf<String>()
        val recordingDb = RecordingSupportSQLiteDatabase(executedSql)

        assertEquals(1, DatabaseMigrations.MIGRATION_1_2.startVersion)
        assertEquals(2, DatabaseMigrations.MIGRATION_1_2.endVersion)
        assertTrue(DatabaseMigrations.ALL.contains(DatabaseMigrations.MIGRATION_1_2))

        DatabaseMigrations.MIGRATION_1_2.migrate(recordingDb)

        // Never drops or alters existing v1 tables (preserves all existing financial data)
        assertTrue(executedSql.none { it.contains("DROP TABLE", ignoreCase = true) })
        assertTrue(executedSql.none { it.contains("DELETE FROM", ignoreCase = true) })

        val createTable = executedSql.firstOrNull {
            it.contains("CREATE TABLE IF NOT EXISTS `pending_notification_events`")
        }
        assertTrue("Expected CREATE TABLE pending_notification_events", createTable != null)
        assertTrue(createTable!!.contains("`bank_code` TEXT NOT NULL"))
        assertTrue(createTable.contains("`source_identifier` TEXT NOT NULL"))
        assertTrue(createTable.contains("`content_hash` TEXT NOT NULL"))
        assertTrue(createTable.contains("`detected_direction` TEXT"))
        assertTrue(createTable.contains("`detected_amount_minor` INTEGER"))
        assertTrue(createTable.contains("`suggested_account_id` TEXT"))
        assertTrue(createTable.contains("`notification_id` INTEGER NOT NULL"))

        assertTrue(
            executedSql.any {
                it.contains("CREATE UNIQUE INDEX IF NOT EXISTS `idx_pending_notif_source_hash`")
            },
        )
        assertTrue(
            executedSql.any {
                it.contains("CREATE INDEX IF NOT EXISTS `idx_pending_notif_status_date`")
            },
        )
        assertTrue(
            executedSql.any {
                it.contains("CREATE INDEX IF NOT EXISTS `idx_pending_notif_bank`")
            },
        )
    }

    @Test
    fun `detects outflow without amount as MISSING_AMOUNT without inventing amount`() {
        val parser = NequiParser()
        val raw = RawBankNotification(
            packageName = "com.nequi.MobileApp",
            title = "Nequi",
            text = "Enviaste dinero a un contacto",
            postedAtUtcMillis = 1_766_431_800_000L,
            notificationKey = "nequi-out-1",
        )
        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals(BankCode.NEQUI, result.bank)
        assertEquals("MISSING_AMOUNT", result.reason)
        assertEquals(TransactionDirection.DEBIT, result.detectedDirection)
        assertEquals(TransactionType.EXPENSE, result.detectedType)
        assertNull(result.detectedAmountMinor)
    }

    @Test
    fun `detects inflow without amount as MISSING_AMOUNT with CREDIT direction`() {
        val parser = NequiParser()
        val raw = RawBankNotification(
            packageName = "com.nequi.MobileApp",
            title = "Nequi",
            text = "Recibiste dinero en tu cuenta",
            postedAtUtcMillis = 1_766_431_800_000L,
            notificationKey = "nequi-in-1",
        )
        val result = parser.parse(raw) as ParserResult.PendingReview
        assertEquals("MISSING_AMOUNT", result.reason)
        assertEquals(TransactionDirection.CREDIT, result.detectedDirection)
        assertEquals(TransactionType.INCOME, result.detectedType)
        assertNull(result.detectedAmountMinor)
    }

    @Test
    fun `never defaults to DEBIT when direction is ambiguous and masks long digit sequences`() {
        val parser = NequiParser()
        val raw = RawBankNotification(
            packageName = "com.nequi.MobileApp",
            title = "Aviso",
            text = "Movimiento registrado en producto 3001234567",
            postedAtUtcMillis = 1_766_431_800_000L,
            notificationKey = "nequi-amb-1",
        )
        val result = parser.parse(raw) as ParserResult.PendingReview
        assertNull(result.detectedDirection)
        assertNull(result.detectedType)
        assertFalse(result.redactedSummary.contains("3001234567"))
        assertTrue(result.redactedSummary.contains("****"))
    }

    @Test
    fun `two legitimate notifications with identical text at different timestamps produce distinct content hashes`() {
        val hash1 = Sha256Hasher.sha256Hex("NEQUI|k1|1000|Enviaste dinero|DEBIT|")
        val hash2 = Sha256Hasher.sha256Hex("NEQUI|k2|60000|Enviaste dinero|DEBIT|")
        assertNotEquals(hash1, hash2)
    }

    @Test
    fun `MIGRATION_2_3 adds status_date composite index non-destructively`() {
        val executedSql = mutableListOf<String>()
        val recordingDb = RecordingSupportSQLiteDatabase(executedSql)

        assertEquals(2, DatabaseMigrations.MIGRATION_2_3.startVersion)
        assertEquals(3, DatabaseMigrations.MIGRATION_2_3.endVersion)
        assertTrue(DatabaseMigrations.ALL.contains(DatabaseMigrations.MIGRATION_2_3))

        DatabaseMigrations.MIGRATION_2_3.migrate(recordingDb)

        assertTrue(executedSql.none { it.contains("DROP ", ignoreCase = true) })
        assertTrue(executedSql.none { it.contains("DELETE ", ignoreCase = true) })
        assertTrue(
            executedSql.any {
                it.contains("CREATE INDEX IF NOT EXISTS `idx_transactions_status_date` ON `transactions` (`status`, `transaction_at`)")
            },
        )
    }

    @Test
    fun `MIGRATION_3_4 seeds CASH bank row non-destructively`() {
        val executedSql = mutableListOf<String>()
        val recordingDb = RecordingSupportSQLiteDatabase(executedSql)

        assertEquals(3, DatabaseMigrations.MIGRATION_3_4.startVersion)
        assertEquals(4, DatabaseMigrations.MIGRATION_3_4.endVersion)
        assertTrue(DatabaseMigrations.ALL.contains(DatabaseMigrations.MIGRATION_3_4))

        DatabaseMigrations.MIGRATION_3_4.migrate(recordingDb)

        assertTrue(executedSql.none { it.contains("DROP ", ignoreCase = true) })
        assertTrue(executedSql.none { it.contains("DELETE ", ignoreCase = true) })
        assertTrue(
            executedSql.any {
                it.contains("INSERT OR IGNORE INTO `banks` (`code`, `name`, `active`) VALUES ('CASH', 'Efectivo', 1)")
            },
        )
    }

    @Test
    fun `MIGRATION_4_5 adds nullable credit card billing cycle columns non-destructively`() {
        val executedSql = mutableListOf<String>()
        val recordingDb = RecordingSupportSQLiteDatabase(executedSql)

        assertEquals(4, DatabaseMigrations.MIGRATION_4_5.startVersion)
        assertEquals(5, DatabaseMigrations.MIGRATION_4_5.endVersion)
        assertTrue(DatabaseMigrations.ALL.contains(DatabaseMigrations.MIGRATION_4_5))

        DatabaseMigrations.MIGRATION_4_5.migrate(recordingDb)

        assertTrue(executedSql.none { it.contains("DROP ", ignoreCase = true) })
        assertTrue(executedSql.none { it.contains("DELETE ", ignoreCase = true) })
        assertTrue(
            executedSql.any {
                it.contains("ALTER TABLE `accounts` ADD COLUMN `billing_closing_day` INTEGER")
            },
        )
        assertTrue(
            executedSql.any {
                it.contains("ALTER TABLE `accounts` ADD COLUMN `payment_due_day` INTEGER")
            },
        )
    }

    private class RecordingSupportSQLiteDatabase(
        private val statements: MutableList<String>,
    ) : SupportSQLiteDatabase {
        override fun execSQL(sql: String) {
            statements.add(sql)
        }

        override fun execSQL(sql: String, bindArgs: Array<out Any?>) {
            statements.add(sql)
        }

        override fun compileStatement(sql: String): SupportSQLiteStatement = throw UnsupportedOperationException()
        override fun beginTransaction() = Unit
        override fun beginTransactionNonExclusive() = Unit
        override fun beginTransactionWithListener(transactionListener: SQLiteTransactionListener) = Unit
        override fun beginTransactionWithListenerNonExclusive(transactionListener: SQLiteTransactionListener) = Unit
        override fun endTransaction() = Unit
        override fun setTransactionSuccessful() = Unit
        override fun inTransaction(): Boolean = false
        override val isDbLockedByCurrentThread: Boolean = false
        override fun yieldIfContendedSafely(): Boolean = false
        override fun yieldIfContendedSafely(sleepAfterYieldDelayMillis: Long): Boolean = false
        override var version: Int = 1
        override val maximumSize: Long = 0L
        override fun setMaximumSize(numBytes: Long): Long = numBytes
        override var pageSize: Long = 4096L
        override fun query(query: String): Cursor = throw UnsupportedOperationException()
        override fun query(query: String, bindArgs: Array<out Any?>): Cursor = throw UnsupportedOperationException()
        override fun query(query: SupportSQLiteQuery): Cursor = throw UnsupportedOperationException()
        override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor = throw UnsupportedOperationException()
        override fun insert(table: String, conflictAlgorithm: Int, values: ContentValues): Long = 0L
        override fun delete(table: String, whereClause: String?, whereArgs: Array<out Any?>?): Int = 0
        override fun update(table: String, conflictAlgorithm: Int, values: ContentValues, whereClause: String?, whereArgs: Array<out Any?>?): Int = 0
        override val isReadOnly: Boolean = false
        override val isOpen: Boolean = true
        override fun needUpgrade(newVersion: Int): Boolean = false
        override val path: String = ":memory:"
        override fun setLocale(locale: Locale) = Unit
        override fun setMaxSqlCacheSize(cacheSize: Int) = Unit
        override fun setForeignKeyConstraintsEnabled(enabled: Boolean) = Unit
        override fun enableWriteAheadLogging(): Boolean = false
        override fun disableWriteAheadLogging() = Unit
        override val isWriteAheadLoggingEnabled: Boolean = false
        override val attachedDbs: List<Pair<String, String>>? = null
        override val isDatabaseIntegrityOk: Boolean = true
        override fun close() = Unit
    }
}
