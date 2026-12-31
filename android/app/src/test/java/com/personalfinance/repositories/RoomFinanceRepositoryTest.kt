package com.personalfinance.repositories

import androidx.room.DatabaseConfiguration
import androidx.room.InvalidationTracker
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.personalfinance.database.FinanceDatabase
import com.personalfinance.database.dao.AccountDao
import com.personalfinance.database.dao.BankDao
import com.personalfinance.database.dao.CategoryDao
import com.personalfinance.database.dao.ClassificationRuleDao
import com.personalfinance.database.dao.ImportDao
import com.personalfinance.database.dao.PendingNotificationEventDao
import com.personalfinance.database.dao.ReconciliationDao
import com.personalfinance.database.dao.SettingDao
import com.personalfinance.database.dao.TransactionDao
import com.personalfinance.database.dao.TransactionSourceDao
import com.personalfinance.database.dao.TransferDao
import com.personalfinance.database.entities.AccountEntity
import com.personalfinance.database.entities.BankEntity
import com.personalfinance.security.BackupDatabaseCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomFinanceRepositoryTest {

    @Test
    fun `createAccount defensively seeds CASH bank when missing so Efectivo creation never fails`() {
        val db = FakeFinanceDatabase(
            initialBanks = listOf(
                BankEntity(code = "NEQUI", name = "Nequi", active = true),
                BankEntity(code = "NU", name = "Nu", active = true),
                BankEntity(code = "CAJA_SOCIAL", name = "Banco Caja Social", active = true),
            ),
        )
        val repo = RoomFinanceRepository(database = db, clockUtcMillis = { 1_798_779_600_000L })

        val created = repo.createAccount(
            CreateAccountInput(
                bankCode = " cash ",
                name = "Efectivo Billetera",
                type = AccountType.CASH,
                initialBalanceMinor = 25_000_000L,
                cutoffDate = 0L,
            ),
        )

        assertEquals("CASH", created.bankCode)
        assertEquals("Efectivo Billetera", created.name)
        assertEquals(AccountType.CASH, created.type)
        assertEquals(25_000_000L, created.currentBalanceMinor)

        val seededCash = db.bankDao().getByCode("CASH")
        assertNotNull(seededCash)
        assertEquals("Efectivo", seededCash!!.name)
        assertTrue(seededCash.active)
    }

    @Test
    fun `pre-v4 backup restore without CASH plus createAccount CASH succeeds cleanly`() {
        val db = FakeFinanceDatabase(
            initialBanks = listOf(
                BankEntity(code = "CASH", name = "Efectivo", active = true),
            ),
        )
        // Simulate restoreEncrypted() DELETE FROM banks followed by insertAll(ensureRequiredBanks(preV4Banks))
        db.fakeBankDao.clear()
        val preV4Banks = listOf(
            BankEntity(code = "NEQUI", name = "Nequi", active = true),
            BankEntity(code = "NU", name = "Nu", active = true),
        )
        db.bankDao().insertAll(BackupDatabaseCodec.ensureRequiredBanks(preV4Banks))

        assertNotNull(db.bankDao().getByCode("CASH"))

        val repo = RoomFinanceRepository(database = db, clockUtcMillis = { 1_798_779_600_000L })
        val cashAccount = repo.createAccount(
            CreateAccountInput(
                bankCode = "CASH",
                name = "Caja menor",
                type = AccountType.CASH,
                initialBalanceMinor = 10_000_000L,
                cutoffDate = 0L,
            ),
        )
        assertEquals("CASH", cashAccount.bankCode)
        assertEquals(1, db.accountDao().getAll().size)
    }

    @Test
    fun `createAccount still rejects missing non-CASH bank row`() {
        val db = FakeFinanceDatabase(initialBanks = emptyList())
        val repo = RoomFinanceRepository(database = db)

        val ex = assertThrows(IllegalArgumentException::class.java) {
            repo.createAccount(
                CreateAccountInput(
                    bankCode = "NU",
                    name = "Cuenta Nu",
                    type = AccountType.SAVINGS,
                    initialBalanceMinor = 0L,
                    cutoffDate = 0L,
                ),
            )
        }
        assertEquals("Bank not found: NU", ex.message)
    }

    private class FakeBankDao(initialBanks: List<BankEntity>) : BankDao {
        private val rows = LinkedHashMap<String, BankEntity>().apply {
            initialBanks.forEach { put(it.code, it) }
        }

        fun clear() = rows.clear()

        override fun getAll(): List<BankEntity> = rows.values.sortedBy { it.name }

        override fun getByCode(code: String): BankEntity? = rows[code]

        override fun insertAll(banks: List<BankEntity>) {
            banks.forEach { bank ->
                rows.putIfAbsent(bank.code, bank)
            }
        }
    }

    private class FakeAccountDao : AccountDao {
        private val rows = LinkedHashMap<String, AccountEntity>()

        override fun getAll(): List<AccountEntity> = rows.values.sortedBy { it.name }

        override fun getActive(): List<AccountEntity> =
            rows.values.filter { it.status == "ACTIVE" }.sortedBy { it.name }

        override fun getById(id: String): AccountEntity? = rows[id]

        override fun insert(account: AccountEntity) {
            check(!rows.containsKey(account.id)) { "Duplicate account id: ${account.id}" }
            rows[account.id] = account
        }

        override fun update(account: AccountEntity) {
            rows[account.id] = account
        }
    }

    private class FakeFinanceDatabase(initialBanks: List<BankEntity>) : FinanceDatabase() {
        val fakeBankDao = FakeBankDao(initialBanks)
        val fakeAccountDao = FakeAccountDao()

        override fun bankDao(): BankDao = fakeBankDao
        override fun accountDao(): AccountDao = fakeAccountDao

        override fun categoryDao(): CategoryDao = throw UnsupportedOperationException()
        override fun transactionDao(): TransactionDao = throw UnsupportedOperationException()
        override fun transactionSourceDao(): TransactionSourceDao = throw UnsupportedOperationException()
        override fun classificationRuleDao(): ClassificationRuleDao = throw UnsupportedOperationException()
        override fun transferDao(): TransferDao = throw UnsupportedOperationException()
        override fun importDao(): ImportDao = throw UnsupportedOperationException()
        override fun reconciliationDao(): ReconciliationDao = throw UnsupportedOperationException()
        override fun settingDao(): SettingDao = throw UnsupportedOperationException()
        override fun pendingNotificationEventDao(): PendingNotificationEventDao = throw UnsupportedOperationException()

        override fun createOpenHelper(config: DatabaseConfiguration): SupportSQLiteOpenHelper =
            throw UnsupportedOperationException()

        override fun createInvalidationTracker(): InvalidationTracker =
            InvalidationTracker(this, emptyMap(), emptyMap(), "banks", "accounts")

        override fun clearAllTables() {
            fakeAccountDao.getAll()
            fakeBankDao.clear()
        }
    }
}
