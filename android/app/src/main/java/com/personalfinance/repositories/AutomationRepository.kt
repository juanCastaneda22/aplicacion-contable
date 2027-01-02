package com.personalfinance.repositories

import android.util.Base64
import com.personalfinance.database.FinanceDatabase
import com.personalfinance.database.entities.ClassificationRuleEntity
import com.personalfinance.database.entities.ImportEntity
import com.personalfinance.database.entities.PendingNotificationEventEntity
import com.personalfinance.database.entities.ReconciliationEntity
import com.personalfinance.database.entities.TransactionEntity
import com.personalfinance.database.entities.TransactionSourceEntity
import com.personalfinance.database.entities.TransferEntity
import com.personalfinance.domain.classification.ClassificationEngine
import com.personalfinance.domain.classification.ClassificationRuleRecord
import com.personalfinance.domain.classification.RuleMatchType
import com.personalfinance.domain.deduplication.ExistingSourceRef
import com.personalfinance.domain.deduplication.ExistingTxSnapshot
import com.personalfinance.domain.deduplication.Sha256Hasher
import com.personalfinance.domain.models.MovementPipeline
import com.personalfinance.domain.models.PipelineDecision
import com.personalfinance.domain.reconciliation.ReconciliationPreview
import com.personalfinance.domain.reconciliation.ReconciliationRecord
import com.personalfinance.domain.reconciliation.ReconciliationService
import com.personalfinance.domain.transfers.TransferConfidence
import com.personalfinance.domain.transfers.TransferDetector
import com.personalfinance.importers.ImportHistoryRecord
import com.personalfinance.importers.PreviewRowStatus
import com.personalfinance.importers.StatementFormat
import com.personalfinance.importers.StatementImportPreview
import com.personalfinance.importers.StatementImportService
import com.personalfinance.integrations.NormalizedMovement
import com.personalfinance.integrations.ParserResult
import com.personalfinance.integrations.wallet.GoogleWalletParseResult
import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.ProcessingOutcome
import java.util.UUID
import kotlin.math.abs

data class PendingNotificationEventView(
    val id: String,
    val bankCode: String,
    val bankName: String,
    val packageName: String,
    val sourceIdentifier: String,
    val detectedDirection: String?,
    val detectedType: String?,
    val detectedAmountMinor: Long?,
    val suggestedAccountId: String?,
    val suggestedCategoryId: String?,
    val productHint: String?,
    val redactedSummary: String,
    val reference: String?,
    val reason: String,
    val status: String,
    val resolvedTransactionId: String?,
    val notificationId: Int,
    val postedAtUtcMillis: Long,
    val missingFields: List<String>,
    val senderName: String? = null,
    val isPossibleSelfTransfer: Boolean = false,
)

sealed class PendingEventRecordResult {
    data class Inserted(val event: PendingNotificationEventView) : PendingEventRecordResult()
    data class AlreadyExists(val event: PendingNotificationEventView) : PendingEventRecordResult()
}

sealed class PendingResolutionResult {
    data class Resolved(
        val transactionId: String,
        val event: PendingNotificationEventView,
    ) : PendingResolutionResult()

    data class StillMissingFields(
        val event: PendingNotificationEventView,
        val missingFields: List<String>,
    ) : PendingResolutionResult()

    data class InvalidInput(val message: String) : PendingResolutionResult()
    data class NotFoundOrClosed(val eventId: String) : PendingResolutionResult()
}

data class SuggestedTransferView(
    val id: String,
    val debitTransactionId: String,
    val creditTransactionId: String,
    val debitAccountId: String,
    val creditAccountId: String,
    val debitAccountName: String,
    val creditAccountName: String,
    val amountMinor: Long,
    val transactionAt: Long,
    val isCreditCardPayment: Boolean,
    val confidence: String,
    val status: String, // SUGGESTED | CONFIRMED | REJECTED
)

/**
 * Coordinates Fase 3 automation operations atomically against encrypted Room/SQLite.
 */
class AutomationRepository(
    private val database: FinanceDatabase,
    private val financeRepository: FinanceRepository = RoomFinanceRepository(database),
    private val importService: StatementImportService = StatementImportService(),
    private val transferDetector: TransferDetector = TransferDetector(),
    private val reconciliationService: ReconciliationService = ReconciliationService(),
    private val pipeline: MovementPipeline = MovementPipeline(),
    private val clockUtcMillis: () -> Long = { System.currentTimeMillis() },
) {
    fun getClassificationRules(): List<ClassificationRuleRecord> {
        ensureDefaultRulesSeeded()
        return database.classificationRuleDao().getAll().map {
            ClassificationRuleRecord(
                id = it.id,
                pattern = it.pattern,
                matchType = RuleMatchType.valueOf(it.matchType),
                categoryId = it.categoryId,
                priority = it.priority,
                enabled = it.enabled,
            )
        }
    }

    fun createClassificationRule(
        pattern: String,
        matchType: RuleMatchType,
        categoryId: String,
        priority: Int = 95,
    ): ClassificationRuleRecord {
        val cleanPattern = pattern.trim()
        require(cleanPattern.isNotEmpty()) { "Ingresa un texto o patrón para la regla." }
        require(priority in 1..1_000) { "La prioridad debe estar entre 1 y 1000." }
        require(database.categoryDao().getById(categoryId) != null) { "Categoría no encontrada: $categoryId" }
        validateRulePatternAndConflicts(cleanPattern, matchType, excludeRuleId = null)

        val now = clockUtcMillis()
        val entity = ClassificationRuleEntity(
            id = UUID.randomUUID().toString(),
            pattern = cleanPattern,
            matchType = matchType.name,
            categoryId = categoryId,
            priority = priority,
            enabled = true,
            createdAt = now,
            updatedAt = now,
        )
        database.classificationRuleDao().insert(entity)
        return ClassificationRuleRecord(entity.id, entity.pattern, matchType, entity.categoryId, entity.priority, true)
    }

    fun updateClassificationRule(
        id: String,
        pattern: String? = null,
        matchType: RuleMatchType? = null,
        categoryId: String? = null,
        priority: Int? = null,
        enabled: Boolean? = null,
    ): ClassificationRuleRecord {
        val existing = database.classificationRuleDao().getById(id)
            ?: throw NoSuchElementException("Regla no encontrada: $id")
        val nextPattern = pattern?.trim()?.also {
            require(it.isNotEmpty()) { "Ingresa un texto o patrón para la regla." }
        } ?: existing.pattern
        val nextMatchType = matchType ?: RuleMatchType.valueOf(existing.matchType)
        val nextCategoryId = categoryId?.trim()?.also {
            require(database.categoryDao().getById(it) != null) { "Categoría no encontrada: $it" }
        } ?: existing.categoryId
        val nextPriority = priority?.also {
            require(it in 1..1_000) { "La prioridad debe estar entre 1 y 1000." }
        } ?: existing.priority
        val nextEnabled = enabled ?: existing.enabled

        validateRulePatternAndConflicts(nextPattern, nextMatchType, excludeRuleId = existing.id)

        val updated = existing.copy(
            pattern = nextPattern,
            matchType = nextMatchType.name,
            categoryId = nextCategoryId,
            priority = nextPriority,
            enabled = nextEnabled,
            updatedAt = clockUtcMillis(),
        )
        database.classificationRuleDao().update(updated)
        return ClassificationRuleRecord(
            id = updated.id,
            pattern = updated.pattern,
            matchType = nextMatchType,
            categoryId = updated.categoryId,
            priority = updated.priority,
            enabled = updated.enabled,
        )
    }

    fun deleteClassificationRule(id: String) {
        val deleted = database.classificationRuleDao().deleteById(id)
        if (deleted == 0) {
            throw NoSuchElementException("Regla no encontrada: $id")
        }
    }

    private fun validateRulePatternAndConflicts(
        cleanPattern: String,
        matchType: RuleMatchType,
        excludeRuleId: String?,
    ) {
        if (matchType == RuleMatchType.REGEX) {
            runCatching { Regex(cleanPattern, RegexOption.IGNORE_CASE) }.getOrElse {
                throw IllegalArgumentException("La expresión regular no es válida.")
            }
        }
        val normalizedTarget = normalizeRuleKey(cleanPattern, matchType)
        val conflict = database.classificationRuleDao().getAll().any { other ->
            other.id != excludeRuleId &&
                other.matchType == matchType.name &&
                normalizeRuleKey(other.pattern, matchType) == normalizedTarget
        }
        require(!conflict) { "Ya existe una regla con ese mismo patrón y tipo de coincidencia." }
    }

    private fun normalizeRuleKey(pattern: String, matchType: RuleMatchType): String {
        if (matchType == RuleMatchType.REGEX) return pattern.trim()
        val decomposed = java.text.Normalizer.normalize(pattern.trim(), java.text.Normalizer.Form.NFD)
        return Regex("\\p{InCombiningDiacriticalMarks}+").replace(decomposed, "").lowercase()
    }

    fun ingestNotificationMovement(
        movement: NormalizedMovement,
        onPendingEventInserted: (PendingNotificationEventView) -> Unit = {},
    ): ProcessingOutcome {
        val rules = getClassificationRules()
        val bankAccounts = activeAccountRecordsForBank(movement.bank.name)
        val targetAccountId = resolveTargetAccountId(bankAccounts, movement.productHint)

        // Business rule: incoming movements from Nequi and Nu, and ALL SMS movements,
        // always require user confirmation before affecting account balances.
        val requiresConfirmation =
            movement.sourceType.equals("SMS", ignoreCase = true) ||
                ((movement.bank == BankCode.NEQUI || movement.bank == BankCode.NU) &&
                    movement.direction == TransactionDirection.CREDIT &&
                    movement.type == TransactionType.INCOME)

        if (requiresConfirmation) {
            val recorded = recordPendingNotificationEvent(
                bankCode = movement.bank,
                packageName = movement.sourceType,
                sourceIdentifier = movement.sourceIdentifier,
                postedAtUtcMillis = movement.transactionAtUtcMillis,
                pending = ParserResult.PendingReview(
                    bank = movement.bank,
                    reason = if (targetAccountId == null) {
                        if (bankAccounts.isEmpty()) "ACCOUNT_NOT_MAPPED" else "MULTIPLE_ACCOUNTS"
                    } else if (movement.sourceType.equals("SMS", ignoreCase = true)) {
                        "SMS_CONFIRMATION_REQUIRED"
                    } else {
                        "CONFIRMATION_REQUIRED"
                    },
                    transactionAtUtcMillis = movement.transactionAtUtcMillis,
                    sourceIdentifier = movement.sourceIdentifier,
                    detectedDirection = movement.direction,
                    detectedType = movement.type,
                    detectedAmountMinor = movement.amountMinor,
                    senderName = movement.senderName,
                    productHint = movement.productHint,
                    redactedSummary = movement.description,
                    reference = movement.reference,
                ),
            )
            if (recorded is PendingEventRecordResult.Inserted) {
                onPendingEventInserted(recorded.event)
            }
            return ProcessingOutcome.PENDING_REVIEW
        }

        // Indexed deduplication lookup — avoids full-table scans on transactions/sources.
        val payloadHash = pipeline.computePayloadHash(movement)
        val existingSources = buildList {
            database.transactionSourceDao().findByOrigin(movement.sourceType, movement.sourceIdentifier)
                ?.let { add(ExistingSourceRef(it.transactionId, it.sourceType, it.sourceIdentifier, it.payloadHash)) }
            database.transactionSourceDao().findByPayloadHash(payloadHash)
                ?.let { s ->
                    if (none { it.transactionId == s.transactionId && it.sourceIdentifier == s.sourceIdentifier }) {
                        add(ExistingSourceRef(s.transactionId, s.sourceType, s.sourceIdentifier, s.payloadHash))
                    }
                }
        }
        val windowMs = 24L * 60L * 60L * 1000L
        val existingTxs = if (targetAccountId != null) {
            val byWindow = database.transactionDao().findByAccountInWindow(
                accountId = targetAccountId,
                fromUtcMillis = movement.transactionAtUtcMillis - windowMs,
                toUtcMillis = movement.transactionAtUtcMillis + windowMs,
            )
            val byRef = movement.reference?.trim()?.takeIf { it.isNotEmpty() }?.let { ref ->
                database.transactionDao().findByAccountAndReference(targetAccountId, ref)
            }.orEmpty()
            (byWindow + byRef).distinctBy { it.id }.map {
                ExistingTxSnapshot(
                    it.id,
                    it.accountId,
                    it.amountMinor,
                    TransactionDirection.valueOf(it.direction),
                    it.description,
                    it.reference,
                    it.transactionAt,
                )
            }
        } else {
            emptyList()
        }

        val decision = pipeline.evaluate(movement, targetAccountId, existingSources, existingTxs, rules)
        return when (decision) {
            is PipelineDecision.IgnoreDuplicate -> ProcessingOutcome.IGNORED
            is PipelineDecision.LinkExistingSource -> {
                database.transactionSourceDao().insert(
                    TransactionSourceEntity(
                        id = UUID.randomUUID().toString(),
                        transactionId = decision.existingTransactionId,
                        sourceType = movement.sourceType,
                        sourceIdentifier = movement.sourceIdentifier,
                        payloadHash = decision.payloadHash,
                        createdAt = clockUtcMillis(),
                    ),
                )
                ProcessingOutcome.PROCESSED
            }
            is PipelineDecision.SavePendingReview -> {
                if (targetAccountId != null) {
                    val now = clockUtcMillis()
                    val txId = UUID.randomUUID().toString()
                    database.runInTransaction {
                        database.transactionDao().insert(
                            TransactionEntity(
                                id = txId,
                                accountId = targetAccountId,
                                categoryId = decision.suggestedCategoryId,
                                direction = movement.direction.name,
                                type = movement.type.name,
                                amountMinor = movement.amountMinor,
                                currency = movement.currency,
                                description = movement.description,
                                reference = movement.reference,
                                transactionAt = movement.transactionAtUtcMillis,
                                status = TransactionStatus.PENDING.name,
                                createdAt = now,
                                updatedAt = now,
                            ),
                        )
                        database.transactionSourceDao().insert(
                            TransactionSourceEntity(
                                id = UUID.randomUUID().toString(),
                                transactionId = txId,
                                sourceType = movement.sourceType,
                                sourceIdentifier = movement.sourceIdentifier,
                                payloadHash = decision.payloadHash,
                                createdAt = now,
                            ),
                        )
                    }
                } else {
                    val reason = if (bankAccounts.isEmpty()) "ACCOUNT_NOT_MAPPED" else "MULTIPLE_ACCOUNTS"
                    val recorded = recordPendingNotificationEvent(
                        bankCode = movement.bank,
                        packageName = movement.sourceType,
                        sourceIdentifier = movement.sourceIdentifier,
                        postedAtUtcMillis = movement.transactionAtUtcMillis,
                        pending = ParserResult.PendingReview(
                            bank = movement.bank,
                            reason = reason,
                            transactionAtUtcMillis = movement.transactionAtUtcMillis,
                            sourceIdentifier = movement.sourceIdentifier,
                            detectedDirection = movement.direction,
                            detectedType = movement.type,
                            detectedAmountMinor = movement.amountMinor,
                            productHint = movement.productHint,
                            redactedSummary = movement.description,
                            reference = movement.reference,
                        ),
                    )
                    if (recorded is PendingEventRecordResult.Inserted) {
                        onPendingEventInserted(recorded.event)
                    }
                }
                ProcessingOutcome.PENDING_REVIEW
            }
            is PipelineDecision.SaveMovement -> {
                val now = clockUtcMillis()
                val txId = UUID.randomUUID().toString()
                database.runInTransaction {
                    database.transactionDao().insert(
                        TransactionEntity(
                            id = txId,
                            accountId = targetAccountId!!,
                            categoryId = decision.categoryId,
                            direction = movement.direction.name,
                            type = movement.type.name,
                            amountMinor = movement.amountMinor,
                            currency = movement.currency,
                            description = movement.description,
                            reference = movement.reference,
                            transactionAt = movement.transactionAtUtcMillis,
                            status = decision.status.name,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    database.transactionSourceDao().insert(
                        TransactionSourceEntity(
                            id = UUID.randomUUID().toString(),
                            transactionId = txId,
                            sourceType = movement.sourceType,
                            sourceIdentifier = movement.sourceIdentifier,
                            payloadHash = decision.payloadHash,
                            createdAt = now,
                        ),
                    )
                }
                ProcessingOutcome.PROCESSED
            }
        }
    }

    fun recordPendingNotificationEvent(
        bankCode: BankCode,
        packageName: String,
        sourceIdentifier: String,
        postedAtUtcMillis: Long,
        pending: ParserResult.PendingReview,
    ): PendingEventRecordResult {
        val contentHash = Sha256Hasher.sha256Hex(
            "${bankCode.name}|$sourceIdentifier|$postedAtUtcMillis|${pending.redactedSummary}|" +
                "${pending.detectedDirection?.name.orEmpty()}|${pending.detectedAmountMinor?.toString().orEmpty()}",
        )
        val existing = database.pendingNotificationEventDao().getBySourceAndHash(sourceIdentifier, contentHash)
        if (existing != null) {
            return PendingEventRecordResult.AlreadyExists(existing.toView())
        }

        // Cross-source deduplication (SMS vs app notification vs statement import).
        val duplicatePending = findCrossSourcePendingDuplicate(
            bankCode = bankCode,
            direction = pending.detectedDirection,
            amountMinor = pending.detectedAmountMinor,
            reference = pending.reference,
            postedAtUtcMillis = postedAtUtcMillis,
        )
        if (duplicatePending != null) {
            return PendingEventRecordResult.AlreadyExists(duplicatePending.toView())
        }

        val bankAccounts = activeAccountRecordsForBank(bankCode.name)
        val suggestedAccountId = resolveTargetAccountId(bankAccounts, pending.productHint)
        val suggestedCategoryId = ClassificationEngine().classify(pending.redactedSummary, getClassificationRules())

        val possibleSelfTransfer = isPossibleSelfTransfer(
            bankCode = bankCode,
            direction = pending.detectedDirection,
            amountMinor = pending.detectedAmountMinor,
            reference = pending.reference,
            targetAccountId = suggestedAccountId,
            postedAtUtcMillis = postedAtUtcMillis,
        )

        val finalReason = when {
            possibleSelfTransfer && pending.detectedDirection == TransactionDirection.CREDIT -> "POSSIBLE_TRANSFER"
            pending.reason == "CONFIRMATION_REQUIRED" && suggestedAccountId == null ->
                if (bankAccounts.isEmpty()) "ACCOUNT_NOT_MAPPED" else "MULTIPLE_ACCOUNTS"
            else -> pending.reason
        }

        val id = UUID.randomUUID().toString()
        val now = clockUtcMillis()
        val notifId = ((id.hashCode() and 0x7FFFFFFF) % 900_000) + 10_000
        val entity = PendingNotificationEventEntity(
            id = id,
            bankCode = bankCode.name,
            packageName = packageName,
            sourceIdentifier = sourceIdentifier,
            contentHash = contentHash,
            detectedDirection = pending.detectedDirection?.name,
            detectedType = pending.detectedType?.name,
            detectedAmountMinor = pending.detectedAmountMinor,
            suggestedAccountId = suggestedAccountId,
            suggestedCategoryId = suggestedCategoryId,
            productHint = pending.productHint,
            redactedSummary = pending.redactedSummary.ifBlank { "Movimiento ${bankCode.displayName}" },
            reference = pending.reference,
            reason = finalReason,
            status = "PENDING",
            resolvedTransactionId = null,
            notificationId = notifId,
            postedAtUtcMillis = postedAtUtcMillis,
            createdAt = now,
            updatedAt = now,
        )

        val rowId = database.pendingNotificationEventDao().insert(entity)
        if (rowId == -1L) {
            val race = database.pendingNotificationEventDao().getBySourceAndHash(sourceIdentifier, contentHash)
                ?: entity
            return PendingEventRecordResult.AlreadyExists(race.toView())
        }
        return PendingEventRecordResult.Inserted(entity.toView(senderNameOverride = pending.senderName, selfTransferOverride = possibleSelfTransfer))
    }

    /**
     * Records a Google Wallet payment candidate into the encrypted pending review inbox.
     *
     * Invariants:
     * - Never auto-confirms or modifies account balances.
     * - Exact source deduplication across `pending_notification_events` and `transaction_sources`.
     * - Cross-source deduplication (±5 minutes = 300,000 ms) against existing non-reversed/non-rejected
     *   DEBIT transactions or non-dismissed pending notification events of the same amount.
     * - Pre-selects [PendingNotificationEventEntity.suggestedAccountId] ONLY when the user has
     *   exactly 1 active [AccountType.CREDIT_CARD] account; otherwise leaves it `null` (`ACCOUNT` missing).
     */
    fun recordGoogleWalletPendingEvent(
        packageName: String,
        postedAtUtcMillis: Long,
        pending: GoogleWalletParseResult.PendingReview,
    ): PendingEventRecordResult {
        val sourceIdentifier = pending.sourceIdentifier
        val summary = pending.redactedSummary.ifBlank { "Pago Google Wallet" }
        val contentHash = Sha256Hasher.sha256Hex(
            "$GOOGLE_WALLET_BANK_CODE|$sourceIdentifier|$postedAtUtcMillis|$summary|" +
                "${pending.detectedDirection.name}|${pending.detectedAmountMinor}",
        )

        // 1. Exact source deduplication against pending_notification_events & transaction_sources.
        val existingByHash = database.pendingNotificationEventDao().getBySourceAndHash(sourceIdentifier, contentHash)
        if (existingByHash != null) {
            return PendingEventRecordResult.AlreadyExists(existingByHash.toView())
        }
        val allPendingEvents = database.pendingNotificationEventDao().getAll()
        val existingBySource = allPendingEvents.firstOrNull { it.sourceIdentifier == sourceIdentifier }
        if (existingBySource != null) {
            return PendingEventRecordResult.AlreadyExists(existingBySource.toView())
        }
        val existingTxSource = database.transactionSourceDao().findByOrigin("NOTIFICATION_ASSISTED", sourceIdentifier)
            ?: database.transactionSourceDao().findByOrigin(GOOGLE_WALLET_BANK_CODE, sourceIdentifier)
            ?: database.transactionSourceDao().findByPayloadHash(contentHash)
            ?: database.transactionSourceDao().getAll().firstOrNull {
                it.sourceIdentifier == sourceIdentifier || it.sourceIdentifier.startsWith("$sourceIdentifier#")
            }
        if (existingTxSource != null) {
            val matchedTx = database.transactionDao().getById(existingTxSource.transactionId)
            return PendingEventRecordResult.AlreadyExists(
                buildGoogleWalletDuplicateView(
                    id = "dup-src-${existingTxSource.transactionId}",
                    packageName = packageName,
                    sourceIdentifier = sourceIdentifier,
                    amountMinor = matchedTx?.amountMinor ?: pending.detectedAmountMinor,
                    accountId = matchedTx?.accountId,
                    categoryId = matchedTx?.categoryId,
                    productHint = pending.productHint,
                    summary = matchedTx?.description ?: summary,
                    reference = matchedTx?.reference ?: pending.reference,
                    resolvedTransactionId = existingTxSource.transactionId,
                    postedAtUtcMillis = matchedTx?.transactionAt ?: postedAtUtcMillis,
                ),
            )
        }

        // 2. Cross-source deduplication (±5 minutes = 300,000 ms) against bank transactions & pending events.
        val amountMinor = pending.detectedAmountMinor
        if (amountMinor > 0L) {
            val fromMs = postedAtUtcMillis - GOOGLE_WALLET_CROSS_SOURCE_WINDOW_MS
            val toMs = postedAtUtcMillis + GOOGLE_WALLET_CROSS_SOURCE_WINDOW_MS
            val allAccountIds = database.accountDao().getAll().map { it.id }
            val matchingTx = if (allAccountIds.isNotEmpty()) {
                database.transactionDao()
                    .findPotentialDuplicates(
                        accountIds = allAccountIds,
                        amountMinor = amountMinor,
                        fromUtcMillis = fromMs,
                        toUtcMillis = toMs,
                        reference = null,
                    )
                    .firstOrNull { tx ->
                        (tx.status == TransactionStatus.CONFIRMED.name || tx.status == TransactionStatus.PENDING.name) &&
                            tx.direction == TransactionDirection.DEBIT.name &&
                            abs(tx.transactionAt - postedAtUtcMillis) <= GOOGLE_WALLET_CROSS_SOURCE_WINDOW_MS
                    }
            } else {
                null
            }
            if (matchingTx != null) {
                return PendingEventRecordResult.AlreadyExists(
                    buildGoogleWalletDuplicateView(
                        id = "dup-tx-${matchingTx.id}",
                        packageName = packageName,
                        sourceIdentifier = "dup:${matchingTx.id}",
                        amountMinor = matchingTx.amountMinor,
                        accountId = matchingTx.accountId,
                        categoryId = matchingTx.categoryId,
                        productHint = pending.productHint,
                        summary = matchingTx.description,
                        reference = matchingTx.reference,
                        resolvedTransactionId = matchingTx.id,
                        postedAtUtcMillis = matchingTx.transactionAt,
                    ),
                )
            }

            val matchingPending = allPendingEvents.firstOrNull { ev ->
                ev.status != "DISMISSED" &&
                    ev.detectedAmountMinor == amountMinor &&
                    abs(ev.postedAtUtcMillis - postedAtUtcMillis) <= GOOGLE_WALLET_CROSS_SOURCE_WINDOW_MS
            }
            if (matchingPending != null) {
                return PendingEventRecordResult.AlreadyExists(matchingPending.toView())
            }
        }

        // 3. Smart Credit Card suggestion: pre-fill ONLY when exactly 1 active CREDIT_CARD exists.
        val activeCreditCards = database.accountDao().getActive()
            .filter { it.productType == AccountType.CREDIT_CARD.name }
        val suggestedAccountId = if (activeCreditCards.size == 1) activeCreditCards.first().id else null

        // 4. Automatic category suggestion via user & system classification rules.
        val suggestedCategoryId = ClassificationEngine().classify(summary, getClassificationRules())

        val id = UUID.randomUUID().toString()
        val now = clockUtcMillis()
        val notifId = ((id.hashCode() and 0x7FFFFFFF) % 900_000) + 10_000
        val entity = PendingNotificationEventEntity(
            id = id,
            bankCode = GOOGLE_WALLET_BANK_CODE,
            packageName = packageName,
            sourceIdentifier = sourceIdentifier,
            contentHash = contentHash,
            detectedDirection = pending.detectedDirection.name,
            detectedType = pending.detectedType.name,
            detectedAmountMinor = amountMinor,
            suggestedAccountId = suggestedAccountId,
            suggestedCategoryId = suggestedCategoryId,
            productHint = pending.productHint,
            redactedSummary = summary,
            reference = pending.reference,
            reason = pending.reason,
            status = "PENDING",
            resolvedTransactionId = null,
            notificationId = notifId,
            postedAtUtcMillis = postedAtUtcMillis,
            createdAt = now,
            updatedAt = now,
        )

        val rowId = database.pendingNotificationEventDao().insert(entity)
        if (rowId == -1L) {
            val race = database.pendingNotificationEventDao().getBySourceAndHash(sourceIdentifier, contentHash)
                ?: entity
            return PendingEventRecordResult.AlreadyExists(race.toView())
        }
        return PendingEventRecordResult.Inserted(entity.toView())
    }

    private fun buildGoogleWalletDuplicateView(
        id: String,
        packageName: String,
        sourceIdentifier: String,
        amountMinor: Long,
        accountId: String?,
        categoryId: String?,
        productHint: String?,
        summary: String,
        reference: String?,
        resolvedTransactionId: String?,
        postedAtUtcMillis: Long,
    ): PendingNotificationEventView =
        PendingNotificationEventEntity(
            id = id,
            bankCode = GOOGLE_WALLET_BANK_CODE,
            packageName = packageName,
            sourceIdentifier = sourceIdentifier,
            contentHash = "",
            detectedDirection = TransactionDirection.DEBIT.name,
            detectedType = TransactionType.EXPENSE.name,
            detectedAmountMinor = amountMinor,
            suggestedAccountId = accountId,
            suggestedCategoryId = categoryId,
            productHint = productHint,
            redactedSummary = summary,
            reference = reference,
            reason = "DUPLICATE",
            status = "RESOLVED",
            resolvedTransactionId = resolvedTransactionId,
            notificationId = 0,
            postedAtUtcMillis = postedAtUtcMillis,
            createdAt = postedAtUtcMillis,
            updatedAt = postedAtUtcMillis,
        ).toView()

    fun getPendingNotificationEvents(): List<PendingNotificationEventView> =
        database.pendingNotificationEventDao().getPending().map { it.toView() }

    fun getPendingNotificationEventById(eventId: String): PendingNotificationEventView? =
        database.pendingNotificationEventDao().getById(eventId)?.toView()

    fun getOpenPendingCount(): Int {
        val openEvents = database.pendingNotificationEventDao().getPending()
        val eventSourceIds = openEvents.map { it.sourceIdentifier }.toSet()
        val pendingTxs = database.transactionDao().getByStatus(TransactionStatus.PENDING.name)
        if (pendingTxs.isEmpty()) return openEvents.size
        val sourcesByTx = database.transactionSourceDao()
            .getByTransactionIds(pendingTxs.map { it.id })
            .groupBy { it.transactionId }
        val openPendingTxCount = pendingTxs.count { tx ->
            sourcesByTx[tx.id].orEmpty().none { eventSourceIds.contains(it.sourceIdentifier) }
        }
        return openEvents.size + openPendingTxCount
    }

    /**
     * Updates ONLY the draft amount of a pending notification event (used by RemoteInput).
     * Never inserts a transaction and never modifies account balances.
     */
    fun updatePendingEventDraftAmount(
        eventId: String,
        amountMinor: Long,
    ): PendingNotificationEventView? {
        if (amountMinor <= 0L) return null
        val current = database.pendingNotificationEventDao().getById(eventId) ?: return null
        if (current.status != "PENDING") return null

        val isGoogleWallet = current.bankCode.equals(GOOGLE_WALLET_BANK_CODE, ignoreCase = true)
        val bankAccounts = activeAccountRecordsForBank(current.bankCode)
        val suggestedAccountId = if (isGoogleWallet) {
            current.suggestedAccountId
                ?.takeIf { id -> database.accountDao().getById(id)?.status == "ACTIVE" }
                ?: database.accountDao().getActive()
                    .filter { it.productType == AccountType.CREDIT_CARD.name }
                    .singleOrNull()
                    ?.id
        } else {
            current.suggestedAccountId
                ?.takeIf { id -> bankAccounts.any { it.id == id } }
                ?: resolveTargetAccountId(bankAccounts, current.productHint)
        }

        val nextReason = when {
            isGoogleWallet -> current.reason
            suggestedAccountId == null && bankAccounts.isEmpty() -> "ACCOUNT_NOT_MAPPED"
            suggestedAccountId == null -> "MULTIPLE_ACCOUNTS"
            current.detectedDirection == null -> "UNVALIDATED_FORMAT"
            else -> "CONFIRMATION_REQUIRED"
        }

        val updated = current.copy(
            detectedAmountMinor = amountMinor,
            suggestedAccountId = suggestedAccountId,
            reason = nextReason,
            updatedAt = clockUtcMillis(),
        )
        database.pendingNotificationEventDao().update(updated)
        return updated.toView()
    }

    fun resolvePendingNotificationEvent(
        eventId: String,
        amountMinor: Long? = null,
        accountId: String? = null,
        direction: TransactionDirection? = null,
        type: TransactionType? = null,
        categoryId: String? = null,
        explicitNoCategory: Boolean = false,
        description: String? = null,
    ): PendingResolutionResult {
        val current = database.pendingNotificationEventDao().getById(eventId)
            ?: return PendingResolutionResult.NotFoundOrClosed(eventId)
        if (current.status != "PENDING") {
            return PendingResolutionResult.NotFoundOrClosed(eventId)
        }

        if (amountMinor != null && amountMinor <= 0L) {
            return PendingResolutionResult.InvalidInput("El monto debe ser mayor a cero")
        }

        val finalAmount = amountMinor ?: current.detectedAmountMinor
        val finalDirection = direction ?: current.detectedDirection?.let { TransactionDirection.valueOf(it) }
        val finalType = type
            ?: current.detectedType?.let { TransactionType.valueOf(it) }
            ?: when (finalDirection) {
                TransactionDirection.CREDIT -> TransactionType.INCOME
                TransactionDirection.DEBIT -> TransactionType.EXPENSE
                null -> null
            }

        val isReceiptImage = current.reason.equals("RECEIPT_IMAGE_REVIEW", ignoreCase = true) ||
            current.sourceIdentifier.startsWith("receipt:")
        val isGoogleWallet = current.bankCode.equals(GOOGLE_WALLET_BANK_CODE, ignoreCase = true) ||
            current.reason.equals("GOOGLE_WALLET_REVIEW", ignoreCase = true) ||
            current.sourceIdentifier.startsWith("gwallet:")
        val allowAnyBankAccount = isReceiptImage || isGoogleWallet ||
            current.bankCode.equals("OTHER", ignoreCase = true)

        val bankAccounts = activeAccountRecordsForBank(current.bankCode)
        val resolvedAccountId = accountId?.takeIf { it.isNotBlank() }
            ?: current.suggestedAccountId?.takeIf { id ->
                if (allowAnyBankAccount) {
                    database.accountDao().getById(id)?.status == "ACTIVE"
                } else {
                    bankAccounts.any { it.id == id }
                }
            }
            ?: if (isGoogleWallet) {
                database.accountDao().getActive()
                    .filter { it.productType == AccountType.CREDIT_CARD.name }
                    .singleOrNull()
                    ?.id
            } else {
                resolveTargetAccountId(bankAccounts, current.productHint)
            }

        val validAccount = resolvedAccountId
            ?.let { database.accountDao().getById(it) }
            ?.takeIf {
                it.status == "ACTIVE" &&
                    (allowAnyBankAccount || it.bankCode.equals(current.bankCode, ignoreCase = true))
            }
        if (!accountId.isNullOrBlank() && validAccount == null) {
            val errorMsg = if (allowAnyBankAccount) {
                "Selecciona una cuenta activa"
            } else {
                "Selecciona una cuenta activa de ${displayBankName(current.bankCode)}"
            }
            return PendingResolutionResult.InvalidInput(errorMsg)
        }
        val finalAccountId = validAccount?.id

        val finalDescription = description?.trim()?.takeIf { it.isNotEmpty() } ?: current.redactedSummary

        // Respect explicit "Sin categoría" choice; validate category compatibility otherwise.
        val rawCategoryId = when {
            explicitNoCategory -> null
            !categoryId.isNullOrBlank() -> categoryId.trim()
            else -> current.suggestedCategoryId
                ?: ClassificationEngine().classify(finalDescription, getClassificationRules())
        }
        val finalCategoryId = rawCategoryId?.let { cid ->
            val cat = database.categoryDao().getById(cid)
            val compatible = when {
                cat == null -> false
                finalType == TransactionType.INCOME -> cat.type == CategoryType.INCOME.name
                finalType == TransactionType.EXPENSE -> cat.type == CategoryType.EXPENSE.name
                else -> true
            }
            if (compatible) cid else if (!categoryId.isNullOrBlank()) {
                return PendingResolutionResult.InvalidInput("La categoría seleccionada no es compatible con el tipo de movimiento")
            } else {
                null
            }
        }

        val missing = buildList {
            if (finalAmount == null || finalAmount <= 0L) add("AMOUNT")
            if (finalDirection == null || finalType == null) add("DIRECTION")
            if (finalAccountId == null) add("ACCOUNT")
        }

        val now = clockUtcMillis()
        if (missing.isNotEmpty()) {
            val updated = current.copy(
                detectedAmountMinor = finalAmount,
                detectedDirection = finalDirection?.name,
                detectedType = finalType?.name,
                suggestedAccountId = finalAccountId,
                suggestedCategoryId = finalCategoryId,
                redactedSummary = finalDescription,
                updatedAt = now,
            )
            database.pendingNotificationEventDao().update(updated)
            return PendingResolutionResult.StillMissingFields(updated.toView(), missing)
        }

        val txId = UUID.randomUUID().toString()
        val resolvedEntity = current.copy(
            detectedAmountMinor = finalAmount,
            detectedDirection = finalDirection!!.name,
            detectedType = finalType!!.name,
            suggestedAccountId = finalAccountId,
            suggestedCategoryId = finalCategoryId,
            redactedSummary = finalDescription,
            status = "RESOLVED",
            resolvedTransactionId = txId,
            updatedAt = now,
        )

        var alreadyClosed = false
        database.runInTransaction {
            val latest = database.pendingNotificationEventDao().getById(eventId)
            if (latest == null || latest.status != "PENDING") {
                alreadyClosed = true
                return@runInTransaction
            }
            database.transactionDao().insert(
                TransactionEntity(
                    id = txId,
                    accountId = finalAccountId!!,
                    categoryId = finalCategoryId,
                    direction = finalDirection.name,
                    type = finalType.name,
                    amountMinor = finalAmount!!,
                    currency = "COP",
                    description = finalDescription,
                    reference = current.reference,
                    transactionAt = current.postedAtUtcMillis,
                    status = TransactionStatus.CONFIRMED.name,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            val sourceType = when {
                current.packageName.equals("SMS", ignoreCase = true) ||
                    current.sourceIdentifier.startsWith("sms:") -> "SMS_ASSISTED"
                current.sourceIdentifier.startsWith("receipt:") ||
                    current.reason.equals("RECEIPT_IMAGE_REVIEW", ignoreCase = true) -> "RECEIPT_IMAGE"
                else -> "NOTIFICATION_ASSISTED"
            }
            val existingOrigin = database.transactionSourceDao().findByOrigin(sourceType, current.sourceIdentifier)
            val resolvedSourceIdentifier = when {
                existingOrigin == null -> current.sourceIdentifier
                // Messaging apps reuse notificationKey across SMS messages in the same thread,
                // so append a content-hash suffix when the payload differs.
                existingOrigin.payloadHash != current.contentHash ->
                    "${current.sourceIdentifier}#${current.contentHash.take(16)}"
                else -> "${current.sourceIdentifier}#${eventId.take(8)}"
            }
            database.transactionSourceDao().insert(
                TransactionSourceEntity(
                    id = UUID.randomUUID().toString(),
                    transactionId = txId,
                    sourceType = sourceType,
                    sourceIdentifier = resolvedSourceIdentifier,
                    payloadHash = current.contentHash,
                    createdAt = now,
                ),
            )
            database.pendingNotificationEventDao().update(resolvedEntity)
        }

        if (alreadyClosed) {
            return PendingResolutionResult.NotFoundOrClosed(eventId)
        }

        return PendingResolutionResult.Resolved(txId, resolvedEntity.toView())
    }

    fun dismissPendingNotificationEvent(eventId: String): PendingNotificationEventView? {
        val current = database.pendingNotificationEventDao().getById(eventId) ?: return null
        if (current.status != "PENDING") return current.toView()
        val dismissed = current.copy(status = "DISMISSED", updatedAt = clockUtcMillis())
        database.pendingNotificationEventDao().update(dismissed)
        return dismissed.toView()
    }

    private fun findCrossSourcePendingDuplicate(
        bankCode: BankCode,
        direction: TransactionDirection?,
        amountMinor: Long?,
        reference: String?,
        postedAtUtcMillis: Long,
    ): PendingNotificationEventEntity? {
        if (amountMinor == null || amountMinor <= 0L) return null
        val sameRefOrCloseTimeWindowMs = 10L * 60L * 1000L
        val fromMs = postedAtUtcMillis - sameRefOrCloseTimeWindowMs
        val toMs = postedAtUtcMillis + sameRefOrCloseTimeWindowMs
        val cleanRef = reference?.trim()?.takeIf { it.isNotEmpty() }

        // Indexed lookup across pending events from the same bank (e.g. app notification vs SMS).
        val matchingPending = database.pendingNotificationEventDao()
            .findPendingDuplicates(
                bankCode = bankCode.name,
                amountMinor = amountMinor,
                fromUtcMillis = fromMs,
                toUtcMillis = toMs,
                reference = cleanRef,
            )
            .firstOrNull { ev -> direction == null || ev.detectedDirection == direction.name }
        if (matchingPending != null) return matchingPending

        // Cross-source check against an already-captured Google Wallet tap within ±5 minutes.
        if (direction == null || direction == TransactionDirection.DEBIT) {
            val matchingWalletPending = database.pendingNotificationEventDao()
                .findPendingDuplicates(
                    bankCode = GOOGLE_WALLET_BANK_CODE,
                    amountMinor = amountMinor,
                    fromUtcMillis = postedAtUtcMillis - GOOGLE_WALLET_CROSS_SOURCE_WINDOW_MS,
                    toUtcMillis = postedAtUtcMillis + GOOGLE_WALLET_CROSS_SOURCE_WINDOW_MS,
                    reference = null,
                )
                .firstOrNull { ev -> abs(ev.postedAtUtcMillis - postedAtUtcMillis) <= GOOGLE_WALLET_CROSS_SOURCE_WINDOW_MS }
            if (matchingWalletPending != null) return matchingWalletPending
        }

        // Indexed lookup across persisted transactions for this bank (avoids loading all accounts/txs).
        val bankAccountIds = database.accountDao().getAll()
            .filter { it.bankCode.equals(bankCode.name, ignoreCase = true) }
            .map { it.id }

        val matchingTx = if (bankAccountIds.isNotEmpty()) {
            database.transactionDao()
                .findPotentialDuplicates(
                    accountIds = bankAccountIds,
                    amountMinor = amountMinor,
                    fromUtcMillis = fromMs,
                    toUtcMillis = toMs,
                    reference = cleanRef,
                )
                .firstOrNull { tx -> direction == null || tx.direction == direction.name }
        } else {
            null
        }

        if (matchingTx != null) {
            // Return synthetic closed view without persisting duplicate event.
            return PendingNotificationEventEntity(
                id = "dup-${matchingTx.id}",
                bankCode = bankCode.name,
                packageName = "DUPLICATE",
                sourceIdentifier = "dup:${matchingTx.id}",
                contentHash = "",
                detectedDirection = matchingTx.direction,
                detectedType = matchingTx.type,
                detectedAmountMinor = matchingTx.amountMinor,
                suggestedAccountId = matchingTx.accountId,
                suggestedCategoryId = matchingTx.categoryId,
                productHint = null,
                redactedSummary = matchingTx.description,
                reference = matchingTx.reference,
                reason = "DUPLICATE",
                status = "RESOLVED",
                resolvedTransactionId = matchingTx.id,
                notificationId = 0,
                postedAtUtcMillis = matchingTx.transactionAt,
                createdAt = matchingTx.createdAt,
                updatedAt = matchingTx.updatedAt,
            )
        }

        return null
    }

    private fun isPossibleSelfTransfer(
        bankCode: BankCode,
        direction: TransactionDirection?,
        amountMinor: Long?,
        reference: String?,
        targetAccountId: String?,
        postedAtUtcMillis: Long,
    ): Boolean {
        if (direction != TransactionDirection.CREDIT || amountMinor == null || amountMinor <= 0L) {
            return false
        }
        val windowMs = 48L * 60L * 60L * 1000L
        return database.transactionDao().existsMatchingDebit(
            excludeAccountId = targetAccountId,
            amountMinor = amountMinor,
            fromUtcMillis = postedAtUtcMillis - windowMs,
            toUtcMillis = postedAtUtcMillis + windowMs,
            reference = reference?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    private fun activeAccountRecordsForBank(bankCode: String): List<AccountRecord> =
        database.accountDao().getActive()
            .filter { it.bankCode.equals(bankCode, ignoreCase = true) }
            .map { entity ->
                AccountRecord(
                    id = entity.id,
                    bankCode = entity.bankCode,
                    name = entity.name,
                    type = AccountType.valueOf(entity.productType),
                    initialBalanceMinor = entity.initialBalanceMinor,
                    cutoffDate = entity.cutoffDate,
                    currentBalanceMinor = entity.initialBalanceMinor,
                    currency = entity.currency,
                    archived = entity.status != "ACTIVE",
                )
            }

    private fun PendingNotificationEventEntity.toView(
        senderNameOverride: String? = null,
        selfTransferOverride: Boolean? = null,
    ): PendingNotificationEventView {
        val bank = BankCode.fromCode(bankCode)
        val missing = buildList {
            if (detectedAmountMinor == null || detectedAmountMinor <= 0L) add("AMOUNT")
            if (detectedDirection == null || detectedType == null) add("DIRECTION")
            if (suggestedAccountId == null) add("ACCOUNT")
        }
        val derivedSender = senderNameOverride
            ?: redactedSummary
                .takeIf { it.startsWith("Ingreso de ", ignoreCase = true) }
                ?.removePrefix("Ingreso de ")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        val selfTransfer = selfTransferOverride ?: (reason == "POSSIBLE_TRANSFER")
        return PendingNotificationEventView(
            id = id,
            bankCode = bankCode,
            bankName = bank?.displayName ?: displayBankName(bankCode),
            packageName = packageName,
            sourceIdentifier = sourceIdentifier,
            detectedDirection = detectedDirection,
            detectedType = detectedType,
            detectedAmountMinor = detectedAmountMinor,
            suggestedAccountId = suggestedAccountId,
            suggestedCategoryId = suggestedCategoryId,
            productHint = productHint,
            redactedSummary = redactedSummary,
            reference = reference,
            reason = reason,
            status = status,
            resolvedTransactionId = resolvedTransactionId,
            notificationId = notificationId,
            postedAtUtcMillis = postedAtUtcMillis,
            missingFields = missing,
            senderName = derivedSender,
            isPossibleSelfTransfer = selfTransfer,
        )
    }

    fun getSuggestedTransfers(): List<SuggestedTransferView> {
        val accounts = financeRepository.getAccounts(includeArchived = false)
        val accountMap = accounts.associateBy { it.id }
        val transactions = financeRepository.getTransactions(TransactionQuery(includeArchivedAccounts = false))
        val txMap = transactions.associateBy { it.id }

        val stored = database.transferDao().getAll()
        val linkedIds = stored.flatMap { listOf(it.debitTransactionId, it.creditTransactionId) }.toSet()

        // Persist newly detected pairs as SUGGESTED.
        val detected = transferDetector.detectMatches(accounts, transactions, linkedIds)
        val now = clockUtcMillis()
        detected.forEach { match ->
            database.transferDao().insert(
                TransferEntity(
                    id = UUID.randomUUID().toString(),
                    debitTransactionId = match.debitTransactionId,
                    creditTransactionId = match.creditTransactionId,
                    status = "SUGGESTED",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }

        return database.transferDao().getAll().mapNotNull { entity ->
            val debitTx = txMap[entity.debitTransactionId] ?: return@mapNotNull null
            val creditTx = txMap[entity.creditTransactionId] ?: return@mapNotNull null
            val debitAcc = accountMap[debitTx.accountId] ?: return@mapNotNull null
            val creditAcc = accountMap[creditTx.accountId] ?: return@mapNotNull null
            val isCc = creditAcc.type == AccountType.CREDIT_CARD
            val confidence = if (isCc || (!debitTx.reference.isNullOrBlank() && debitTx.reference == creditTx.reference)) {
                TransferConfidence.HIGH.name
            } else {
                TransferConfidence.SUGGESTED.name
            }
            SuggestedTransferView(
                id = entity.id,
                debitTransactionId = debitTx.id,
                creditTransactionId = creditTx.id,
                debitAccountId = debitAcc.id,
                creditAccountId = creditAcc.id,
                debitAccountName = debitAcc.name,
                creditAccountName = creditAcc.name,
                amountMinor = debitTx.amountMinor,
                transactionAt = debitTx.transactionAt,
                isCreditCardPayment = isCc,
                confidence = confidence,
                status = entity.status,
            )
        }
    }

    fun confirmTransfer(transferId: String) {
        val transfer = database.transferDao().getAll().firstOrNull { it.id == transferId }
            ?: throw NoSuchElementException("Transfer not found: $transferId")
        val now = clockUtcMillis()
        database.runInTransaction {
            val debit = database.transactionDao().getById(transfer.debitTransactionId)
            val credit = database.transactionDao().getById(transfer.creditTransactionId)
            if (debit != null) {
                database.transactionDao().update(debit.copy(type = TransactionType.TRANSFER.name, updatedAt = now))
            }
            if (credit != null) {
                database.transactionDao().update(credit.copy(type = TransactionType.TRANSFER.name, updatedAt = now))
            }
            database.transferDao().update(transfer.copy(status = "CONFIRMED", updatedAt = now))
        }
    }

    fun dismissTransfer(transferId: String) {
        val transfer = database.transferDao().getAll().firstOrNull { it.id == transferId }
            ?: throw NoSuchElementException("Transfer not found: $transferId")
        database.transferDao().update(transfer.copy(status = "REJECTED", updatedAt = clockUtcMillis()))
    }

    fun previewStatementImport(
        accountId: String,
        fileName: String,
        format: StatementFormat,
        contentBase64: String,
    ): StatementImportPreview {
        require(database.accountDao().getById(accountId) != null) { "Account not found: $accountId" }
        val bytes = Base64.decode(contentBase64, Base64.DEFAULT)
        val existingHashes = database.importDao().getAll().map { it.fileHashSha256 }.toSet()
        val existingSources = database.transactionSourceDao().getAll().map {
            ExistingSourceRef(it.transactionId, it.sourceType, it.sourceIdentifier, it.payloadHash)
        }
        val existingTxs = database.transactionDao().getAll().map {
            ExistingTxSnapshot(
                it.id,
                it.accountId,
                it.amountMinor,
                TransactionDirection.valueOf(it.direction),
                it.description,
                it.reference,
                it.transactionAt,
            )
        }
        return importService.buildPreview(
            accountId = accountId,
            fileName = fileName,
            format = format,
            contentBytes = bytes,
            existingFileHashes = existingHashes,
            existingSources = existingSources,
            existingTransactions = existingTxs,
            rules = getClassificationRules(),
        )
    }

    fun confirmStatementImport(
        accountId: String,
        fileName: String,
        format: StatementFormat,
        contentBase64: String,
    ): ImportHistoryRecord {
        val preview = previewStatementImport(accountId, fileName, format, contentBase64)
        require(preview.supported) { preview.errorMessage ?: "Unsupported statement format" }
        require(!preview.alreadyImported) { preview.errorMessage ?: "File already imported" }

        val now = clockUtcMillis()
        var importedCount = 0
        val importEntity = ImportEntity(
            id = UUID.randomUUID().toString(),
            accountId = accountId,
            fileName = fileName.trim(),
            fileFormat = format.name,
            fileHashSha256 = preview.fileHashSha256,
            status = "COMPLETED",
            importedCount = 0,
            createdAt = now,
        )

        database.runInTransaction {
            preview.items.forEach { item ->
                when (item.status) {
                    PreviewRowStatus.LINK_SOURCE -> {
                        val existingId = item.matchedTransactionId ?: return@forEach
                        database.transactionSourceDao().insert(
                            TransactionSourceEntity(
                                id = UUID.randomUUID().toString(),
                                transactionId = existingId,
                                sourceType = "IMPORT_${format.name}",
                                sourceIdentifier = item.sourceIdentifier,
                                payloadHash = item.payloadHash,
                                createdAt = now,
                            ),
                        )
                    }
                    PreviewRowStatus.NEW -> {
                        val r = item.row
                        val txId = UUID.randomUUID().toString()
                        database.transactionDao().insert(
                            TransactionEntity(
                                id = txId,
                                accountId = accountId,
                                categoryId = item.suggestedCategoryId,
                                direction = r.direction!!.name,
                                type = r.type!!.name,
                                amountMinor = r.amountMinor!!,
                                currency = "COP",
                                description = r.description,
                                reference = r.reference,
                                transactionAt = r.transactionAtUtcMillis!!,
                                status = TransactionStatus.CONFIRMED.name,
                                createdAt = now,
                                updatedAt = now,
                            ),
                        )
                        database.transactionSourceDao().insert(
                            TransactionSourceEntity(
                                id = UUID.randomUUID().toString(),
                                transactionId = txId,
                                sourceType = "IMPORT_${format.name}",
                                sourceIdentifier = item.sourceIdentifier,
                                payloadHash = item.payloadHash,
                                createdAt = now,
                            ),
                        )
                        importedCount++
                    }
                    PreviewRowStatus.PENDING_REVIEW -> {
                        val r = item.row
                        if (r.amountMinor != null && r.amountMinor > 0L && r.transactionAtUtcMillis != null && r.direction != null && r.type != null) {
                            val txId = UUID.randomUUID().toString()
                            database.transactionDao().insert(
                                TransactionEntity(
                                    id = txId,
                                    accountId = accountId,
                                    categoryId = item.suggestedCategoryId,
                                    direction = r.direction.name,
                                    type = r.type.name,
                                    amountMinor = r.amountMinor,
                                    currency = "COP",
                                    description = r.description,
                                    reference = r.reference,
                                    transactionAt = r.transactionAtUtcMillis,
                                    status = TransactionStatus.PENDING.name,
                                    createdAt = now,
                                    updatedAt = now,
                                ),
                            )
                            database.transactionSourceDao().insert(
                                TransactionSourceEntity(
                                    id = UUID.randomUUID().toString(),
                                    transactionId = txId,
                                    sourceType = "IMPORT_${format.name}",
                                    sourceIdentifier = item.sourceIdentifier,
                                    payloadHash = item.payloadHash,
                                    createdAt = now,
                                ),
                            )
                            importedCount++
                        }
                    }
                    PreviewRowStatus.DUPLICATE -> Unit
                }
            }
            database.importDao().insert(importEntity.copy(importedCount = importedCount))
        }

        return ImportHistoryRecord(
            id = importEntity.id,
            accountId = importEntity.accountId,
            fileName = importEntity.fileName,
            fileFormat = importEntity.fileFormat,
            fileHashSha256 = importEntity.fileHashSha256,
            status = importEntity.status,
            importedCount = importedCount,
            createdAt = now,
        )
    }

    fun getImportHistory(): List<ImportHistoryRecord> =
        database.importDao().getAll().map {
            ImportHistoryRecord(it.id, it.accountId, it.fileName, it.fileFormat, it.fileHashSha256, it.status, it.importedCount, it.createdAt)
        }

    fun previewReconciliation(accountId: String, realBalanceMinor: Long): ReconciliationPreview {
        val account = financeRepository.getAccounts(includeArchived = true)
            .firstOrNull { it.id == accountId }
            ?: throw NoSuchElementException("Account not found: $accountId")
        val txs = financeRepository.getTransactions(TransactionQuery(accountId = accountId, includeArchivedAccounts = true))
        val openPendingEventsCount = database.pendingNotificationEventDao()
            .getPending()
            .count { ev ->
                ev.suggestedAccountId == accountId ||
                    (ev.suggestedAccountId == null && ev.bankCode.equals(account.bankCode, ignoreCase = true))
            }
        return reconciliationService.preview(account, txs, realBalanceMinor, openPendingEventsCount)
    }

    fun confirmReconciliation(
        accountId: String,
        realBalanceMinor: Long,
        applyAdjustment: Boolean,
        notes: String?,
    ): ReconciliationRecord {
        val preview = previewReconciliation(accountId, realBalanceMinor)
        val now = clockUtcMillis()
        var adjTxId: String? = null
        val recId = UUID.randomUUID().toString()

        database.runInTransaction {
            if (applyAdjustment && preview.differenceMinor != 0L && preview.suggestedAdjustmentDirection != null) {
                adjTxId = UUID.randomUUID().toString()
                val reason = notes?.trim()?.takeIf { it.isNotEmpty() } ?: "Ajuste de conciliación"
                database.transactionDao().insert(
                    TransactionEntity(
                        id = adjTxId!!,
                        accountId = accountId,
                        categoryId = null,
                        direction = preview.suggestedAdjustmentDirection.name,
                        type = TransactionType.ADJUSTMENT.name,
                        amountMinor = preview.suggestedAdjustmentAmountMinor,
                        currency = "COP",
                        description = reason,
                        reference = "REC-${recId.take(8)}",
                        transactionAt = now,
                        status = TransactionStatus.CONFIRMED.name,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                database.transactionSourceDao().insert(
                    TransactionSourceEntity(
                        id = UUID.randomUUID().toString(),
                        transactionId = adjTxId!!,
                        sourceType = "RECONCILIATION",
                        sourceIdentifier = recId,
                        payloadHash = null,
                        createdAt = now,
                    ),
                )
            }
            database.reconciliationDao().insert(
                ReconciliationEntity(
                    id = recId,
                    accountId = accountId,
                    reconciledAt = now,
                    realBalanceMinor = preview.realBalanceMinor,
                    calculatedBalanceMinor = preview.calculatedBalanceMinor,
                    differenceMinor = preview.differenceMinor,
                    adjustmentTransactionId = adjTxId,
                    notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                    createdAt = now,
                ),
            )
        }

        return ReconciliationRecord(
            id = recId,
            accountId = accountId,
            accountName = preview.accountName,
            reconciledAt = now,
            realBalanceMinor = preview.realBalanceMinor,
            calculatedBalanceMinor = preview.calculatedBalanceMinor,
            differenceMinor = preview.differenceMinor,
            adjustmentTransactionId = adjTxId,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() },
            createdAt = now,
        )
    }

    fun getReconciliations(accountId: String? = null): List<ReconciliationRecord> {
        val accMap = database.accountDao().getAll().associateBy { it.id }
        val entities = if (accountId.isNullOrBlank()) {
            database.reconciliationDao().getAll()
        } else {
            database.reconciliationDao().getByAccount(accountId)
        }
        return entities.map {
            ReconciliationRecord(
                id = it.id,
                accountId = it.accountId,
                accountName = accMap[it.accountId]?.name,
                reconciledAt = it.reconciledAt,
                realBalanceMinor = it.realBalanceMinor,
                calculatedBalanceMinor = it.calculatedBalanceMinor,
                differenceMinor = it.differenceMinor,
                adjustmentTransactionId = it.adjustmentTransactionId,
                notes = it.notes,
                createdAt = it.createdAt,
            )
        }
    }

    private fun ensureDefaultRulesSeeded() {
        if (database.classificationRuleDao().getAll().isNotEmpty()) return
        val now = clockUtcMillis()
        ClassificationEngine.DEFAULT_RULES.forEach { r ->
            database.classificationRuleDao().insert(
                ClassificationRuleEntity(
                    id = r.id,
                    pattern = r.pattern,
                    matchType = r.matchType.name,
                    categoryId = r.categoryId,
                    priority = r.priority,
                    enabled = r.enabled,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    /**
     * Resolves a pending event directly into a CONFIRMED transaction after passing
     * [com.personalfinance.ai.AiExtractionGuardrails] (or deterministic auto-confirm).
     * Never throws on duplicate sources; returns null if already closed or invalid.
     */
    fun autoConfirmPendingEvent(
        eventId: String,
        accountId: String,
        direction: TransactionDirection,
        type: TransactionType,
        amountMinor: Long,
        description: String,
        categoryId: String?,
        reference: String?,
        sourceType: String = "AI_NOTIFICATION",
    ): PendingResolutionResult {
        val existing = database.pendingNotificationEventDao().getById(eventId)
            ?: return PendingResolutionResult.NotFoundOrClosed(eventId)
        if (existing.status != "PENDING") {
            return PendingResolutionResult.NotFoundOrClosed(eventId)
        }
        if (amountMinor <= 0L) {
            return PendingResolutionResult.InvalidInput("El monto debe ser mayor a cero.")
        }
        val account = database.accountDao().getById(accountId)
            ?: return PendingResolutionResult.InvalidInput("Cuenta no encontrada.")
        val now = clockUtcMillis()
        val txId = UUID.randomUUID().toString()
        val cleanDesc = description.trim().ifBlank { existing.redactedSummary }.take(120)
        val cleanRef = reference?.trim()?.takeIf { it.isNotEmpty() } ?: existing.reference
        val resolvedCategoryId = categoryId ?: existing.suggestedCategoryId
            ?: ClassificationEngine().classify(cleanDesc, getClassificationRules())
        val payloadHash = Sha256Hasher.sha256Hex(
            "$sourceType|${existing.bankCode}|${direction.name}|${type.name}|$amountMinor|" +
                "$cleanDesc|${cleanRef.orEmpty()}|${existing.postedAtUtcMillis}|${existing.sourceIdentifier}",
        )
        val sourceIdentifier = "${existing.sourceIdentifier}#auto"

        var updatedView: PendingNotificationEventView? = null
        database.runInTransaction {
            val latest = database.pendingNotificationEventDao().getById(eventId)
            if (latest == null || latest.status != "PENDING") return@runInTransaction

            database.transactionDao().insert(
                TransactionEntity(
                    id = txId,
                    accountId = account.id,
                    categoryId = resolvedCategoryId,
                    direction = direction.name,
                    type = type.name,
                    amountMinor = amountMinor,
                    currency = "COP",
                    description = cleanDesc,
                    reference = cleanRef,
                    transactionAt = latest.postedAtUtcMillis,
                    status = TransactionStatus.CONFIRMED.name,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            database.transactionSourceDao().insert(
                TransactionSourceEntity(
                    id = UUID.randomUUID().toString(),
                    transactionId = txId,
                    sourceType = sourceType,
                    sourceIdentifier = sourceIdentifier,
                    payloadHash = payloadHash,
                    createdAt = now,
                ),
            )
            val updated = latest.copy(
                detectedDirection = direction.name,
                detectedType = type.name,
                detectedAmountMinor = amountMinor,
                suggestedAccountId = account.id,
                suggestedCategoryId = resolvedCategoryId,
                redactedSummary = cleanDesc,
                reference = cleanRef,
                reason = "AUTO_CONFIRMED",
                status = "RESOLVED",
                resolvedTransactionId = txId,
                updatedAt = now,
            )
            database.pendingNotificationEventDao().update(updated)
            updatedView = updated.toView()
        }
        return updatedView?.let { PendingResolutionResult.Resolved(txId, it) }
            ?: PendingResolutionResult.NotFoundOrClosed(eventId)
    }

    /**
     * Reverts an auto-confirmed transaction when the user taps "Deshacer" on the
     * informative notification, restoring balances atomically.
     */
    fun undoAutoConfirmedTransaction(transactionId: String): Boolean {
        var undone = false
        val now = clockUtcMillis()
        database.runInTransaction {
            val tx = database.transactionDao().getById(transactionId) ?: return@runInTransaction
            if (tx.status == TransactionStatus.REVERSED.name) return@runInTransaction
            database.transactionDao().update(
                tx.copy(
                    status = TransactionStatus.REVERSED.name,
                    updatedAt = now,
                ),
            )
            // Reopen linked pending event so user can correct or discard it manually if desired.
            val linkedPending = database.pendingNotificationEventDao().getAll()
                .firstOrNull { it.resolvedTransactionId == transactionId }
            if (linkedPending != null) {
                database.pendingNotificationEventDao().update(
                    linkedPending.copy(
                        status = "PENDING",
                        reason = "UNDO_AUTO_CONFIRM",
                        resolvedTransactionId = null,
                        updatedAt = now,
                    ),
                )
            }
            undone = true
        }
        return undone
    }

    /**
     * Updates a pending event with non-binding AI draft suggestions when guardrails
     * require user confirmation before recording.
     */
    fun applyAiSuggestionsToPendingEvent(
        eventId: String,
        direction: TransactionDirection?,
        type: TransactionType?,
        amountMinor: Long?,
        description: String?,
        categoryId: String?,
        reference: String?,
        reason: String,
    ): PendingNotificationEventView? {
        val existing = database.pendingNotificationEventDao().getById(eventId) ?: return null
        if (existing.status != "PENDING") return null
        val updated = existing.copy(
            detectedDirection = direction?.name ?: existing.detectedDirection,
            detectedType = type?.name ?: existing.detectedType,
            detectedAmountMinor = amountMinor ?: existing.detectedAmountMinor,
            suggestedCategoryId = categoryId ?: existing.suggestedCategoryId,
            redactedSummary = description?.trim()?.takeIf { it.isNotEmpty() }?.take(120) ?: existing.redactedSummary,
            reference = reference?.trim()?.takeIf { it.isNotEmpty() } ?: existing.reference,
            reason = reason,
            updatedAt = clockUtcMillis(),
        )
        database.pendingNotificationEventDao().update(updated)
        return updated.toView()
    }

    fun getPendingEventRawEntity(eventId: String): PendingNotificationEventEntity? =
        database.pendingNotificationEventDao().getById(eventId)

    fun getCategoryNames(): List<String> =
        database.categoryDao().getAll().map { it.name }

    fun findCategoryIdByHint(hint: String?, direction: TransactionDirection?): String? {
        val cleanHint = hint?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val expectedType = when (direction) {
            TransactionDirection.CREDIT -> "INCOME"
            TransactionDirection.DEBIT -> "EXPENSE"
            null -> null
        }
        val candidates = database.categoryDao().getAll()
            .filter { expectedType == null || it.type == expectedType }
        return candidates.firstOrNull { it.name.lowercase() == cleanHint }?.id
            ?: candidates.firstOrNull {
                it.name.lowercase().contains(cleanHint) || cleanHint.contains(it.name.lowercase())
            }?.id
    }

    fun resolveUniqueAccountIdForAi(bankCode: String, productHint: String?): String? {
        if (bankCode.equals(GOOGLE_WALLET_BANK_CODE, ignoreCase = true)) {
            val activeCards = database.accountDao().getAll()
                .filter { it.status == "ACTIVE" && it.productType == AccountType.CREDIT_CARD.name }
            return if (activeCards.size == 1) activeCards.first().id else null
        }
        return resolveTargetAccountId(activeAccountRecordsForBank(bankCode), productHint)
    }

    fun isPossibleSelfTransferForAi(
        bankCode: String,
        direction: TransactionDirection?,
        amountMinor: Long?,
        reference: String?,
        targetAccountId: String?,
        postedAtUtcMillis: Long,
    ): Boolean {
        val parsedBank = BankCode.fromCode(bankCode) ?: return false
        return isPossibleSelfTransfer(
            bankCode = parsedBank,
            direction = direction,
            amountMinor = amountMinor,
            reference = reference,
            targetAccountId = targetAccountId,
            postedAtUtcMillis = postedAtUtcMillis,
        )
    }

    fun isPossibleDuplicateForAi(
        accountId: String,
        amountMinor: Long,
        direction: TransactionDirection,
        postedAtUtcMillis: Long,
    ): Boolean {
        val windowMs = 15L * 60L * 1000L
        return database.transactionDao().findByAccountInWindow(
            accountId = accountId,
            fromUtcMillis = postedAtUtcMillis - windowMs,
            toUtcMillis = postedAtUtcMillis + windowMs,
        ).any {
            it.amountMinor == amountMinor &&
                it.direction == direction.name &&
                it.status != TransactionStatus.REVERSED.name &&
                it.status != TransactionStatus.REJECTED.name
        }
    }

    companion object {
        const val GOOGLE_WALLET_BANK_CODE = "GOOGLE_WALLET"
        const val GOOGLE_WALLET_CROSS_SOURCE_WINDOW_MS = 300_000L

        fun displayBankName(code: String): String =
            BankCode.fromCode(code)?.displayName ?: when (code.trim().uppercase()) {
                "GOOGLE_WALLET" -> "Google Wallet"
                "OTHER" -> "Banco no identificado"
                "BANCOLOMBIA" -> "Bancolombia"
                "DAVIPLATA" -> "Daviplata"
                "DAVIVIENDA" -> "Davivienda"
                "BBVA" -> "BBVA"
                "BANCO_DE_BOGOTA" -> "Banco de Bogotá"
                "BANCO_OCCIDENTE" -> "Banco de Occidente"
                "BANCO_POPULAR" -> "Banco Popular"
                "AV_VILLAS" -> "Banco AV Villas"
                "SCOTIABANK" -> "Scotiabank Colpatria"
                "LULO" -> "Lulo Bank"
                "FALABELLA" -> "Banco Falabella"
                "ITAU" -> "Itaú"
                "BANCO_AGRARIO" -> "Banco Agrario"
                "RAPPIPAY" -> "RappiPay"
                "MOVII" -> "Movii"
                "DALE" -> "dale!"
                "UALA" -> "Ualá"
                "BRE_B" -> "Bre-B"
                else -> code
            }
        /**
         * Resolves a unique active account for a bank using an optional [productHint]
         * (e.g. CREDIT_CARD, SAVINGS, DEPOSIT). Never picks an arbitrary account when
         * ambiguous or when the hint contradicts the only available account type.
         */
        fun resolveTargetAccountId(
            bankAccounts: List<AccountRecord>,
            productHint: String?,
        ): String? {
            if (bankAccounts.isEmpty()) return null
            val expectedType = parseProductHint(productHint)
            if (expectedType != null) {
                val matching = bankAccounts.filter { it.type == expectedType }
                return if (matching.size == 1) matching.first().id else null
            }
            return if (bankAccounts.size == 1) bankAccounts.first().id else null
        }

        private fun parseProductHint(hint: String?): AccountType? {
            val normalized = hint?.trim()?.uppercase() ?: return null
            return when {
                normalized.contains("CREDIT_CARD") || normalized.contains("TARJETA") || normalized == "TC" ->
                    AccountType.CREDIT_CARD
                normalized.contains("SAVINGS") || normalized.contains("AHORRO") ->
                    AccountType.SAVINGS
                normalized.contains("DEPOSIT") || normalized.contains("DEPOSITO") ->
                    AccountType.DEPOSIT
                else -> null
            }
        }
    }
}
