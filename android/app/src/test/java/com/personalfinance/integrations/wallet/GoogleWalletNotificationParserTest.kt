package com.personalfinance.integrations.wallet

import androidx.room.DatabaseConfiguration
import androidx.room.InvalidationTracker
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.personalfinance.database.FinanceDatabase
import com.personalfinance.database.dao.AccountDao
import com.personalfinance.database.dao.AccountDirectionTotal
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
import com.personalfinance.database.entities.CategoryEntity
import com.personalfinance.database.entities.ClassificationRuleEntity
import com.personalfinance.database.entities.PendingNotificationEventEntity
import com.personalfinance.database.entities.TransactionEntity
import com.personalfinance.database.entities.TransactionSourceEntity
import com.personalfinance.notifications.AuthorizedBankRegistry
import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.RawBankNotification
import com.personalfinance.repositories.AccountType
import com.personalfinance.repositories.AutomationRepository
import com.personalfinance.repositories.InMemoryFinanceRepository
import com.personalfinance.repositories.PendingEventRecordResult
import com.personalfinance.repositories.PendingResolutionResult
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.concurrent.Callable

class GoogleWalletNotificationParserTest {

    private val parser = GoogleWalletNotificationParser()
    private val walletPkg = AuthorizedBankRegistry.GOOGLE_WALLET_PACKAGE
    private val baseTime = 1_767_180_000_000L

    @Test
    fun `formatValidated is false and GOOGLE_WALLET is not added to BankCode enum`() {
        assertFalse(GoogleWalletNotificationParser.FORMAT_VALIDATED)
        assertEquals("com.google.android.apps.walletnfcrel", walletPkg)
        assertNull(BankCode.fromCode("GOOGLE_WALLET"))
        assertTrue(BankCode.entries.none { it.name == "GOOGLE_WALLET" })
    }

    @Test
    fun `parses valid Colombian COP payment amounts in minor units and always emits PendingReview`() {
        val cases = listOf(
            Triple("Tiendas D1", "\$ 45.000 con Mastercard •••• 1234", 4_500_000L),
            Triple("Juan Valdez", "\$45.000,00 • Visa **** 5678", 4_500_000L),
            Triple("Farmatodo", "Pagaste COP 45.000 con ••9012", 4_500_000L),
            Triple("Uber", "Compra por \$45,000 con tarjeta terminada en 3456", 4_500_000L),
            Triple("Éxito", "125.900,50 COP con Mastercard •••• 7788", 12_590_050L),
        )

        cases.forEachIndexed { index, (title, text, expectedMinor) ->
            val result = parser.parse(
                RawBankNotification(
                    packageName = walletPkg,
                    title = title,
                    text = text,
                    postedAtUtcMillis = baseTime + index * 1_000L,
                    notificationKey = "gw-valid-$index",
                ),
            )
            assertTrue("Expected PendingReview for '$text'", result is GoogleWalletParseResult.PendingReview)
            val pending = result as GoogleWalletParseResult.PendingReview
            assertEquals("GOOGLE_WALLET_REVIEW", pending.reason)
            assertEquals(TransactionDirection.DEBIT, pending.detectedDirection)
            assertEquals(TransactionType.EXPENSE, pending.detectedType)
            assertEquals(expectedMinor, pending.detectedAmountMinor)
            assertEquals(baseTime + index * 1_000L, pending.transactionAtUtcMillis)
            assertTrue(pending.sourceIdentifier.startsWith("gwallet:"))
        }
    }

    @Test
    fun `extracts amount from textLines when main text is empty`() {
        val result = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Google Wallet",
                text = "",
                textLines = listOf("Crepes & Waffles", "\$ 68.500 con Visa •••• 4321"),
                postedAtUtcMillis = baseTime,
                notificationKey = "gw-lines-1",
            ),
        ) as GoogleWalletParseResult.PendingReview

        assertEquals(6_850_000L, result.detectedAmountMinor)
        assertEquals("CREDIT_CARD •••• 4321", result.productHint)
        assertTrue(result.redactedSummary.contains("Crepes & Waffles"))
    }

    @Test
    fun `extracts optional last 4 card digits into productHint or defaults to CREDIT_CARD`() {
        val withDots = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Ara",
                text = "\$ 22.000 con •••• 1234",
                postedAtUtcMillis = baseTime,
            ),
        ) as GoogleWalletParseResult.PendingReview
        assertEquals("CREDIT_CARD •••• 1234", withDots.productHint)

        val withStars = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Ara",
                text = "\$ 22.000 con **** 9876",
                postedAtUtcMillis = baseTime + 1,
            ),
        ) as GoogleWalletParseResult.PendingReview
        assertEquals("CREDIT_CARD •••• 9876", withStars.productHint)

        val withTwoBullets = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Ara",
                text = "\$ 22.000 con ••4567",
                postedAtUtcMillis = baseTime + 2,
            ),
        ) as GoogleWalletParseResult.PendingReview
        assertEquals("CREDIT_CARD •••• 4567", withTwoBullets.productHint)

        val withTerminadaEn = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Ara",
                text = "\$ 22.000 con tarjeta terminada en 6543",
                postedAtUtcMillis = baseTime + 3,
            ),
        ) as GoogleWalletParseResult.PendingReview
        assertEquals("CREDIT_CARD •••• 6543", withTerminadaEn.productHint)

        val withoutDigits = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Ara",
                text = "Pago sin contacto por \$ 22.000",
                postedAtUtcMillis = baseTime + 4,
            ),
        ) as GoogleWalletParseResult.PendingReview
        assertEquals("CREDIT_CARD", withoutDigits.productHint)
    }

    @Test
    fun `redacts full PAN numbers, caps summary at 120 chars, and produces deterministic sourceIdentifier`() {
        val raw = RawBankNotification(
            packageName = walletPkg,
            title = "Google Wallet",
            text = "Compra en Supermercado Central con tarjeta 4111 2222 3333 4444 ref 987654321 por \$ 90.000 " +
                "con descripcion muy extensa adicional para verificar el limite maximo de caracteres",
            postedAtUtcMillis = baseTime,
            notificationKey = "gw-pan-1",
        )
        val first = parser.parse(raw) as GoogleWalletParseResult.PendingReview
        val second = parser.parse(raw) as GoogleWalletParseResult.PendingReview
        val later = parser.parse(raw.copy(postedAtUtcMillis = baseTime + 600_000L)) as GoogleWalletParseResult.PendingReview

        assertFalse(first.redactedSummary.contains("4111 2222 3333 4444"))
        assertFalse(first.redactedSummary.contains("987654321"))
        assertTrue(first.redactedSummary.length <= 120)
        assertEquals(first.sourceIdentifier, second.sourceIdentifier)
        assertNotEquals(first.sourceIdentifier, later.sourceIdentifier)
    }

    @Test
    fun `rejects group summaries, empty content, wrong packages, OTPs, passes, promos, and missing amounts`() {
        val wrongPkg = parser.parse(
            RawBankNotification(
                packageName = "com.nu.production",
                title = "Nu",
                text = "Compra por \$ 30.000",
                postedAtUtcMillis = baseTime,
            ),
        )
        assertEquals("UNSUPPORTED_PACKAGE", (wrongPkg as GoogleWalletParseResult.Ignored).reason)

        val groupSummary = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Google Wallet",
                text = "\$ 30.000",
                postedAtUtcMillis = baseTime,
                isGroupSummary = true,
            ),
        )
        assertEquals("GROUP_SUMMARY", (groupSummary as GoogleWalletParseResult.Ignored).reason)

        val empty = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "   ",
                text = "",
                postedAtUtcMillis = baseTime,
            ),
        )
        assertEquals("EMPTY_CONTENT", (empty as GoogleWalletParseResult.Ignored).reason)

        val otpSamples = listOf(
            "Tu código de seguridad para Google Wallet es 482910",
            "Ingresa tu clave para confirmar \$ 50.000",
            "Verificación requerida para tu tarjeta •••• 1234",
            "Código OTP 918273",
            "Ingresa tu PIN en el datáfono para \$ 120.000",
        )
        otpSamples.forEach { sample ->
            val res = parser.parse(
                RawBankNotification(
                    packageName = walletPkg,
                    title = "Google Wallet",
                    text = sample,
                    postedAtUtcMillis = baseTime,
                ),
            )
            assertTrue("Expected Ignored OTP for '$sample'", res is GoogleWalletParseResult.Ignored)
            assertEquals("SENSITIVE_OTP", (res as GoogleWalletParseResult.Ignored).reason)
        }

        val passAndPromoSamples = listOf(
            "Tu pase está listo para usar",
            "Puerta de abordaje B12 abierta",
            "Actualización de tu vuelo AV9524",
            "Recarga tu tarjeta de transporte por \$ 20.000",
            "Promoción: recibe \$ 10.000 pagando con Google Wallet",
            "Agregaste tu tarjeta •••• 1234 a la Billetera",
            "Añadiste una nueva tarjeta Mastercard",
            "Configura los pagos sin contacto en tu teléfono",
            "Vinculaste tu tarjeta correctamente",
        )
        passAndPromoSamples.forEach { sample ->
            val res = parser.parse(
                RawBankNotification(
                    packageName = walletPkg,
                    title = "Google Wallet",
                    text = sample,
                    postedAtUtcMillis = baseTime,
                ),
            )
            assertTrue("Expected Ignored pass/promo for '$sample'", res is GoogleWalletParseResult.Ignored)
            assertEquals("NON_PAYMENT_PASS_OR_PROMO", (res as GoogleWalletParseResult.Ignored).reason)
        }

        val noAmount = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Google Wallet",
                text = "Pago sin contacto realizado con •••• 1234",
                postedAtUtcMillis = baseTime,
            ),
        )
        assertEquals("NO_PAYMENT_AMOUNT", (noAmount as GoogleWalletParseResult.Ignored).reason)

        val foreignUsd = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "DigitalOcean",
                text = "US\$ 12.00 con Visa •••• 1234",
                postedAtUtcMillis = baseTime,
            ),
        )
        assertEquals("NO_PAYMENT_AMOUNT", (foreignUsd as GoogleWalletParseResult.Ignored).reason)
    }

    @Test
    fun `preselects single active CREDIT_CARD, classifies category, and allows one-tap resolution`() {
        val fakeDb = FakeFinanceDatabase()
        fakeDb.insertCategory(
            CategoryEntity("exp-alimentacion", "Alimentación", "EXPENSE", "restaurant-outline", "#ea580c", true, 1L, 1L),
        )
        val nuCc = AccountEntity(
            id = "acc-nu-cc",
            bankCode = "NU",
            name = "Tarjeta de Crédito Nu",
            productType = AccountType.CREDIT_CARD.name,
            initialBalanceMinor = 0L,
            cutoffDate = 0L,
            status = "ACTIVE",
            createdAt = 1L,
            updatedAt = 1L,
        )
        val bcsSavings = AccountEntity(
            id = "acc-bcs-sav",
            bankCode = "CAJA_SOCIAL",
            name = "Ahorros Caja Social",
            productType = AccountType.SAVINGS.name,
            initialBalanceMinor = 50_000_000L,
            cutoffDate = 0L,
            status = "ACTIVE",
            createdAt = 1L,
            updatedAt = 1L,
        )
        val archivedCc = AccountEntity(
            id = "acc-old-cc",
            bankCode = "CAJA_SOCIAL",
            name = "TC Archivada",
            productType = AccountType.CREDIT_CARD.name,
            initialBalanceMinor = 0L,
            cutoffDate = 0L,
            status = "ARCHIVED",
            createdAt = 1L,
            updatedAt = 1L,
        )
        fakeDb.accountDao().insert(nuCc)
        fakeDb.accountDao().insert(bcsSavings)
        fakeDb.accountDao().insert(archivedCc)

        val repo = AutomationRepository(
            database = fakeDb,
            financeRepository = InMemoryFinanceRepository(),
            clockUtcMillis = { baseTime },
        )

        val parsed = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Tiendas D1",
                text = "\$ 45.000 con Mastercard •••• 1234",
                postedAtUtcMillis = baseTime,
                notificationKey = "gw-single-cc",
            ),
        ) as GoogleWalletParseResult.PendingReview

        val recorded = repo.recordGoogleWalletPendingEvent(
            packageName = walletPkg,
            postedAtUtcMillis = parsed.transactionAtUtcMillis,
            pending = parsed,
        )
        assertTrue(recorded is PendingEventRecordResult.Inserted)
        val view = (recorded as PendingEventRecordResult.Inserted).event
        assertEquals("GOOGLE_WALLET", view.bankCode)
        assertEquals("Google Wallet", view.bankName)
        assertEquals(nuCc.id, view.suggestedAccountId)
        assertEquals("exp-alimentacion", view.suggestedCategoryId)
        assertFalse(view.missingFields.contains("ACCOUNT"))
        assertTrue(view.missingFields.isEmpty())

        // Resolve using pre-suggested Nu credit card (simulating one-tap confirm or default accept).
        val resolved = repo.resolvePendingNotificationEvent(eventId = view.id)
        assertTrue(resolved is PendingResolutionResult.Resolved)
        val tx = fakeDb.transactionDao().getById((resolved as PendingResolutionResult.Resolved).transactionId)
        assertNotNull(tx)
        assertEquals(nuCc.id, tx!!.accountId)
        assertEquals(4_500_000L, tx.amountMinor)
        assertEquals(TransactionDirection.DEBIT.name, tx.direction)
        assertEquals(TransactionType.EXPENSE.name, tx.type)
        assertEquals(TransactionStatus.CONFIRMED.name, tx.status)

        // Exact source deduplication after resolution into transaction_sources.
        val duplicateAfterResolve = repo.recordGoogleWalletPendingEvent(
            packageName = walletPkg,
            postedAtUtcMillis = parsed.transactionAtUtcMillis,
            pending = parsed,
        )
        assertTrue(duplicateAfterResolve is PendingEventRecordResult.AlreadyExists)
        assertEquals(1, fakeDb.pendingNotificationEventDao().getAll().size)
    }

    @Test
    fun `requires manual account selection when 0 or 2+ active credit cards exist and resolves with Caja Social CC`() {
        val fakeDb = FakeFinanceDatabase()
        val repo = AutomationRepository(
            database = fakeDb,
            financeRepository = InMemoryFinanceRepository(),
            clockUtcMillis = { baseTime },
        )

        // Case A: 0 active credit cards
        val parsedZeroCc = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Uber",
                text = "\$ 18.000 con •••• 1111",
                postedAtUtcMillis = baseTime,
                notificationKey = "gw-zero-cc",
            ),
        ) as GoogleWalletParseResult.PendingReview

        val insertedZero = repo.recordGoogleWalletPendingEvent(
            packageName = walletPkg,
            postedAtUtcMillis = parsedZeroCc.transactionAtUtcMillis,
            pending = parsedZeroCc,
        ) as PendingEventRecordResult.Inserted
        assertNull(insertedZero.event.suggestedAccountId)
        assertTrue(insertedZero.event.missingFields.contains("ACCOUNT"))

        // Case B: 2 active credit cards (Nu + Caja Social)
        val nuCc = AccountEntity("acc-nu-cc", "NU", "TC Nu", AccountType.CREDIT_CARD.name, 0L, 0L, "COP", "ACTIVE", 1L, 1L)
        val bcsCc = AccountEntity("acc-bcs-cc", "CAJA_SOCIAL", "TC Caja Social", AccountType.CREDIT_CARD.name, 0L, 0L, "COP", "ACTIVE", 1L, 1L)
        fakeDb.accountDao().insert(nuCc)
        fakeDb.accountDao().insert(bcsCc)

        val parsedTwoCc = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Farmacia Pasteur",
                text = "\$ 62.000 con Visa •••• 2222",
                postedAtUtcMillis = baseTime + 600_000L,
                notificationKey = "gw-two-cc",
            ),
        ) as GoogleWalletParseResult.PendingReview

        val insertedTwo = repo.recordGoogleWalletPendingEvent(
            packageName = walletPkg,
            postedAtUtcMillis = parsedTwoCc.transactionAtUtcMillis,
            pending = parsedTwoCc,
        ) as PendingEventRecordResult.Inserted
        assertNull(insertedTwo.event.suggestedAccountId)
        assertTrue(insertedTwo.event.missingFields.contains("ACCOUNT"))

        // Resolving without accountId reports ACCOUNT still missing.
        val missingRes = repo.resolvePendingNotificationEvent(eventId = insertedTwo.event.id)
        assertTrue(missingRes is PendingResolutionResult.StillMissingFields)

        // Resolving with explicit Caja Social credit card succeeds cleanly even though event.bankCode == "GOOGLE_WALLET".
        val resolvedBcs = repo.resolvePendingNotificationEvent(
            eventId = insertedTwo.event.id,
            accountId = bcsCc.id,
        )
        assertTrue(resolvedBcs is PendingResolutionResult.Resolved)
        val createdTx = fakeDb.transactionDao().getById((resolvedBcs as PendingResolutionResult.Resolved).transactionId)
        assertNotNull(createdTx)
        assertEquals(bcsCc.id, createdTx!!.accountId)
        assertEquals(6_200_000L, createdTx.amountMinor)
    }

    @Test
    fun `suppresses cross-source duplicate within 5 minutes of existing bank transaction or pending event`() {
        val fakeDb = FakeFinanceDatabase()
        val nuCc = AccountEntity("acc-nu-cc", "NU", "TC Nu", AccountType.CREDIT_CARD.name, 0L, 0L, "COP", "ACTIVE", 1L, 1L)
        fakeDb.accountDao().insert(nuCc)

        // 1) Bank notification already persisted a CONFIRMED DEBIT transaction 2 minutes earlier.
        fakeDb.transactionDao().insert(
            TransactionEntity(
                id = "tx-bank-1",
                accountId = nuCc.id,
                categoryId = null,
                direction = TransactionDirection.DEBIT.name,
                type = TransactionType.EXPENSE.name,
                amountMinor = 4_500_000L,
                currency = "COP",
                description = "Compra aprobada",
                reference = "NU-REF-1",
                transactionAt = baseTime - 120_000L,
                status = TransactionStatus.CONFIRMED.name,
                createdAt = baseTime - 120_000L,
                updatedAt = baseTime - 120_000L,
            ),
        )

        val repo = AutomationRepository(
            database = fakeDb,
            financeRepository = InMemoryFinanceRepository(),
            clockUtcMillis = { baseTime },
        )

        val walletSamePurchase = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Éxito",
                text = "\$ 45.000 con Mastercard •••• 1234",
                postedAtUtcMillis = baseTime,
                notificationKey = "gw-dup-tx",
            ),
        ) as GoogleWalletParseResult.PendingReview

        val dedupedAgainstTx = repo.recordGoogleWalletPendingEvent(
            packageName = walletPkg,
            postedAtUtcMillis = walletSamePurchase.transactionAtUtcMillis,
            pending = walletSamePurchase,
        )
        assertTrue(dedupedAgainstTx is PendingEventRecordResult.AlreadyExists)
        assertEquals(0, fakeDb.pendingNotificationEventDao().getAll().size)

        // 2) Same amount OUTSIDE ±5 minutes (e.g. +5m 1s = +301_000 ms) IS recorded as a separate purchase.
        val walletLaterPurchase = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Éxito",
                text = "\$ 45.000 con Mastercard •••• 1234",
                postedAtUtcMillis = (baseTime - 120_000L) + 301_000L,
                notificationKey = "gw-outside-window",
            ),
        ) as GoogleWalletParseResult.PendingReview

        val recordedOutsideWindow = repo.recordGoogleWalletPendingEvent(
            packageName = walletPkg,
            postedAtUtcMillis = walletLaterPurchase.transactionAtUtcMillis,
            pending = walletLaterPurchase,
        )
        assertTrue(recordedOutsideWindow is PendingEventRecordResult.Inserted)
        assertEquals(1, fakeDb.pendingNotificationEventDao().getAll().size)

        // 3) Bank SMS pending event already in pending_notification_events within ±5 minutes -> suppresses duplicate.
        val smsTime = baseTime + 1_000_000L
        fakeDb.pendingNotificationEventDao().insert(
            PendingNotificationEventEntity(
                id = "ev-sms-1",
                bankCode = BankCode.CAJA_SOCIAL.name,
                packageName = "SMS",
                sourceIdentifier = "sms:bcs:1",
                contentHash = "hash-sms-1",
                detectedDirection = TransactionDirection.DEBIT.name,
                detectedType = TransactionType.EXPENSE.name,
                detectedAmountMinor = 7_500_000L,
                suggestedAccountId = null,
                suggestedCategoryId = null,
                productHint = "CREDIT_CARD",
                redactedSummary = "Compra TC *9988",
                reference = null,
                reason = "SMS_CONFIRMATION_REQUIRED",
                status = "PENDING",
                resolvedTransactionId = null,
                notificationId = 1001,
                postedAtUtcMillis = smsTime,
                createdAt = smsTime,
                updatedAt = smsTime,
            ),
        )

        val walletMatchingSms = parser.parse(
            RawBankNotification(
                packageName = walletPkg,
                title = "Restaurante",
                text = "\$ 75.000 con Visa •••• 9988",
                postedAtUtcMillis = smsTime + 45_000L,
                notificationKey = "gw-dup-sms",
            ),
        ) as GoogleWalletParseResult.PendingReview

        val dedupedAgainstPending = repo.recordGoogleWalletPendingEvent(
            packageName = walletPkg,
            postedAtUtcMillis = walletMatchingSms.transactionAtUtcMillis,
            pending = walletMatchingSms,
        )
        assertTrue(dedupedAgainstPending is PendingEventRecordResult.AlreadyExists)
        assertEquals(1, fakeDb.pendingNotificationEventDao().getAll().count { it.bankCode == "GOOGLE_WALLET" })
    }

    /**
     * Lightweight pure-JVM in-memory [FinanceDatabase] implementation for fast unit testing
     * of [AutomationRepository] without requiring Android SQLite native binaries.
     */
    private class FakeFinanceDatabase : FinanceDatabase() {
        private val accounts = mutableListOf<AccountEntity>()
        private val categories = mutableListOf<CategoryEntity>()
        private val rules = mutableListOf<ClassificationRuleEntity>()
        private val transactions = mutableListOf<TransactionEntity>()
        private val sources = mutableListOf<TransactionSourceEntity>()
        private val pendingEvents = mutableListOf<PendingNotificationEventEntity>()

        fun insertCategory(category: CategoryEntity) {
            categories.add(category)
        }

        private val accountDaoImpl = object : AccountDao {
            override fun getAll(): List<AccountEntity> = accounts.sortedBy { it.name }
            override fun getActive(): List<AccountEntity> = accounts.filter { it.status == "ACTIVE" }.sortedBy { it.name }
            override fun getById(id: String): AccountEntity? = accounts.firstOrNull { it.id == id }
            override fun insert(account: AccountEntity) {
                accounts.add(account)
            }
            override fun update(account: AccountEntity) {
                val idx = accounts.indexOfFirst { it.id == account.id }
                if (idx >= 0) accounts[idx] = account
            }
        }

        private val categoryDaoImpl = object : CategoryDao {
            override fun getAll(): List<CategoryEntity> = categories.toList()
            override fun getByType(type: String): List<CategoryEntity> = categories.filter { it.type == type }
            override fun getById(id: String): CategoryEntity? = categories.firstOrNull { it.id == id }
            override fun insertAll(categories: List<CategoryEntity>) {
                categories.forEach { cat ->
                    if (this@FakeFinanceDatabase.categories.none { it.id == cat.id }) {
                        this@FakeFinanceDatabase.categories.add(cat)
                    }
                }
            }
            override fun insert(category: CategoryEntity) {
                categories.add(category)
            }
            override fun update(category: CategoryEntity) {
                val idx = categories.indexOfFirst { it.id == category.id }
                if (idx >= 0) categories[idx] = category
            }
            override fun deleteCustomById(id: String): Int {
                val before = categories.size
                categories.removeAll { it.id == id && !it.isSystem }
                return before - categories.size
            }
        }

        private val ruleDaoImpl = object : ClassificationRuleDao {
            override fun getEnabledByPriority(): List<ClassificationRuleEntity> =
                rules.filter { it.enabled }.sortedByDescending { it.priority }
            override fun getAll(): List<ClassificationRuleEntity> =
                rules.sortedByDescending { it.priority }
            override fun getById(id: String): ClassificationRuleEntity? = rules.firstOrNull { it.id == id }
            override fun insert(rule: ClassificationRuleEntity) {
                rules.add(rule)
            }
            override fun update(rule: ClassificationRuleEntity) {
                val idx = rules.indexOfFirst { it.id == rule.id }
                if (idx >= 0) rules[idx] = rule
            }
            override fun deleteById(id: String): Int {
                val before = rules.size
                rules.removeAll { it.id == id }
                return before - rules.size
            }
        }

        private val txDaoImpl = object : TransactionDao {
            override fun getAll(): List<TransactionEntity> = transactions.sortedByDescending { it.transactionAt }
            override fun getById(id: String): TransactionEntity? = transactions.firstOrNull { it.id == id }
            override fun getByAccount(accountId: String): List<TransactionEntity> =
                transactions.filter { it.accountId == accountId }.sortedByDescending { it.transactionAt }
            override fun getByStatus(status: String): List<TransactionEntity> =
                transactions.filter { it.status == status }.sortedByDescending { it.transactionAt }
            override fun getConfirmedInRange(fromUtcMillis: Long?, toUtcMillis: Long?): List<TransactionEntity> =
                transactions.filter {
                    it.status == "CONFIRMED" &&
                        (fromUtcMillis == null || it.transactionAt >= fromUtcMillis) &&
                        (toUtcMillis == null || it.transactionAt <= toUtcMillis)
                }
            override fun sumConfirmedByAccountAfterCutoff(includeArchived: Boolean): List<AccountDirectionTotal> = emptyList()
            override fun sumConfirmedForSingleAccountAfterCutoff(accountId: String): List<AccountDirectionTotal> = emptyList()
            override fun queryFilteredTransactions(
                includeArchivedAccounts: Boolean,
                bankCode: String?,
                accountId: String?,
                categoryId: String?,
                type: String?,
                status: String?,
                fromUtcMillis: Long?,
                toUtcMillis: Long?,
                search: String?,
                limit: Int,
                offset: Int,
            ): List<TransactionEntity> = emptyList()
            override fun countByCategoryId(categoryId: String): Int = transactions.count { it.categoryId == categoryId }
            override fun findByAccountInWindow(accountId: String, fromUtcMillis: Long, toUtcMillis: Long): List<TransactionEntity> =
                transactions.filter { it.accountId == accountId && it.transactionAt in fromUtcMillis..toUtcMillis }
            override fun findByAccountAndReference(accountId: String, reference: String): List<TransactionEntity> =
                transactions.filter { it.accountId == accountId && it.reference?.trim()?.equals(reference.trim(), ignoreCase = true) == true }
            override fun findPotentialDuplicates(
                accountIds: List<String>,
                amountMinor: Long,
                fromUtcMillis: Long,
                toUtcMillis: Long,
                reference: String?,
            ): List<TransactionEntity> =
                transactions.filter { tx ->
                    accountIds.contains(tx.accountId) &&
                        tx.status != "REVERSED" &&
                        tx.status != "REJECTED" &&
                        tx.amountMinor == amountMinor &&
                        (
                            (!reference.isNullOrBlank() && tx.reference?.trim()?.equals(reference.trim(), ignoreCase = true) == true) ||
                                tx.transactionAt in fromUtcMillis..toUtcMillis
                        )
                }.sortedByDescending { it.transactionAt }
            override fun existsMatchingDebit(
                excludeAccountId: String?,
                amountMinor: Long,
                fromUtcMillis: Long,
                toUtcMillis: Long,
                reference: String?,
            ): Boolean = false
            override fun insert(transaction: TransactionEntity) {
                transactions.add(transaction)
            }
            override fun update(transaction: TransactionEntity) {
                val idx = transactions.indexOfFirst { it.id == transaction.id }
                if (idx >= 0) transactions[idx] = transaction
            }
        }

        private val sourceDaoImpl = object : TransactionSourceDao {
            override fun getByTransaction(transactionId: String): List<TransactionSourceEntity> =
                sources.filter { it.transactionId == transactionId }
            override fun getByTransactionIds(transactionIds: List<String>): List<TransactionSourceEntity> =
                sources.filter { transactionIds.contains(it.transactionId) }
            override fun getAll(): List<TransactionSourceEntity> = sources.toList()
            override fun findByOrigin(sourceType: String, sourceIdentifier: String): TransactionSourceEntity? =
                sources.firstOrNull { it.sourceType == sourceType && it.sourceIdentifier == sourceIdentifier }
            override fun findByPayloadHash(payloadHash: String): TransactionSourceEntity? =
                sources.firstOrNull { it.payloadHash == payloadHash }
            override fun insert(source: TransactionSourceEntity) {
                sources.add(source)
            }
        }

        private val pendingDaoImpl = object : PendingNotificationEventDao {
            override fun insert(event: PendingNotificationEventEntity): Long {
                val conflict = pendingEvents.any {
                    it.id == event.id ||
                        (it.sourceIdentifier == event.sourceIdentifier && it.contentHash == event.contentHash)
                }
                if (conflict) return -1L
                pendingEvents.add(event)
                return pendingEvents.size.toLong()
            }
            override fun update(event: PendingNotificationEventEntity) {
                val idx = pendingEvents.indexOfFirst { it.id == event.id }
                if (idx >= 0) pendingEvents[idx] = event
            }
            override fun getAll(): List<PendingNotificationEventEntity> =
                pendingEvents.sortedByDescending { it.postedAtUtcMillis }
            override fun getById(id: String): PendingNotificationEventEntity? =
                pendingEvents.firstOrNull { it.id == id }
            override fun getPending(): List<PendingNotificationEventEntity> =
                pendingEvents.filter { it.status == "PENDING" }.sortedByDescending { it.postedAtUtcMillis }
            override fun findPendingDuplicates(
                bankCode: String,
                amountMinor: Long,
                fromUtcMillis: Long,
                toUtcMillis: Long,
                reference: String?,
            ): List<PendingNotificationEventEntity> =
                pendingEvents.filter { ev ->
                    ev.status == "PENDING" &&
                        ev.bankCode == bankCode &&
                        ev.detectedAmountMinor == amountMinor &&
                        (
                            (!reference.isNullOrBlank() && ev.reference?.equals(reference, ignoreCase = true) == true) ||
                                ev.postedAtUtcMillis in fromUtcMillis..toUtcMillis
                        )
                }.sortedByDescending { it.postedAtUtcMillis }
            override fun countPending(): Int = pendingEvents.count { it.status == "PENDING" }
            override fun getBySourceAndHash(sourceIdentifier: String, contentHash: String): PendingNotificationEventEntity? =
                pendingEvents.firstOrNull { it.sourceIdentifier == sourceIdentifier && it.contentHash == contentHash }
        }

        override fun bankDao(): BankDao = unsupportedDao()
        override fun accountDao(): AccountDao = accountDaoImpl
        override fun categoryDao(): CategoryDao = categoryDaoImpl
        override fun transactionDao(): TransactionDao = txDaoImpl
        override fun transactionSourceDao(): TransactionSourceDao = sourceDaoImpl
        override fun classificationRuleDao(): ClassificationRuleDao = ruleDaoImpl
        override fun transferDao(): TransferDao = unsupportedDao()
        override fun importDao(): ImportDao = unsupportedDao()
        override fun reconciliationDao(): ReconciliationDao = unsupportedDao()
        override fun settingDao(): SettingDao = unsupportedDao()
        override fun pendingNotificationEventDao(): PendingNotificationEventDao = pendingDaoImpl

        override fun runInTransaction(body: Runnable) {
            body.run()
        }

        override fun <V> runInTransaction(body: Callable<V>): V = body.call()

        override fun createOpenHelper(config: DatabaseConfiguration): SupportSQLiteOpenHelper =
            throw UnsupportedOperationException()

        override fun createInvalidationTracker(): InvalidationTracker =
            InvalidationTracker(
                this,
                emptyMap(),
                emptyMap(),
                "accounts",
                "categories",
                "classification_rules",
                "transactions",
                "transaction_sources",
                "pending_notification_events",
            )

        override fun clearAllTables() {
            accounts.clear()
            categories.clear()
            rules.clear()
            transactions.clear()
            sources.clear()
            pendingEvents.clear()
        }

        private inline fun <reified T> unsupportedDao(): T =
            Proxy.newProxyInstance(
                T::class.java.classLoader,
                arrayOf(T::class.java),
            ) { _, method, _ ->
                throw UnsupportedOperationException("Unexpected DAO call: ${method.name}")
            } as T
    }
}
