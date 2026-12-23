package com.personalfinance.notifications

enum class ProcessingOutcome {
    IGNORED,
    PENDING_REVIEW,
    PROCESSED,
}

data class NotificationIntakeResult(
    val outcome: ProcessingOutcome,
    val bankCode: BankCode? = null,
    val altersBalance: Boolean = false,
    val reason: String? = null,
)

/**
 * Callback invoked for notifications that passed [NotificationFilter].
 * In Fase 1, unknown or unparseable bank notifications return [ProcessingOutcome.PENDING_REVIEW]
 * with altersBalance = false. Fase 3 plugs in BankParserRegistry here.
 */
fun interface NotificationIntakeHandler {
    fun handle(bankCode: BankCode, notification: RawBankNotification): NotificationIntakeResult
}

/**
 * Sanitized metadata logger (never logs titles, descriptions, amounts, or references).
 */
fun interface SafeEventLogger {
    fun logDecision(decision: FilterDecision, outcome: ProcessingOutcome)
}

class NotificationProcessor(
    private val filter: NotificationFilter,
    private val intakeHandler: NotificationIntakeHandler = NotificationIntakeHandler { bankCode, _ ->
        NotificationIntakeResult(
            outcome = ProcessingOutcome.PENDING_REVIEW,
            bankCode = bankCode,
            altersBalance = false,
        )
    },
    private val logger: SafeEventLogger = SafeEventLogger { _, _ -> },
) {
    fun process(notification: RawBankNotification): NotificationIntakeResult {
        val decision = filter.evaluate(notification)
        return when (decision) {
            is FilterDecision.Accepted -> {
                val result = intakeHandler.handle(decision.bankCode, notification)
                logger.logDecision(decision, result.outcome)
                result
            }
            else -> {
                val ignored = NotificationIntakeResult(
                    outcome = ProcessingOutcome.IGNORED,
                    bankCode = null,
                    altersBalance = false,
                )
                logger.logDecision(decision, ignored.outcome)
                ignored
            }
        }
    }
}
