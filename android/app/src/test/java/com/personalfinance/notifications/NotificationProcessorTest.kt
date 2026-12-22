package com.personalfinance.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationProcessorTest {

    private val fakeBankPackage = "test.synthetic.bank.b"

    @Test
    fun `unknown notification from authorized bank goes to PENDING_REVIEW without altering balance`() {
        val registry = AuthorizedBankRegistry(
            initialVerifiedPackages = mapOf(fakeBankPackage to BankCode.NU),
        )
        val processor = NotificationProcessor(NotificationFilter(registry))

        val result = processor.process(
            RawBankNotification(
                packageName = fakeBankPackage,
                title = "Movimiento",
                text = "Mensaje con formato aún no validado",
                postedAtUtcMillis = 1_766_431_800_000L,
            ),
        )

        assertEquals(ProcessingOutcome.PENDING_REVIEW, result.outcome)
        assertEquals(BankCode.NU, result.bankCode)
        assertFalse(result.altersBalance)
    }

    @Test
    fun `ignored notification never invokes intake handler`() {
        var handlerCalled = false
        val registry = AuthorizedBankRegistry(
            initialVerifiedPackages = mapOf(fakeBankPackage to BankCode.CAJA_SOCIAL),
        )
        val processor = NotificationProcessor(
            filter = NotificationFilter(registry),
            intakeHandler = NotificationIntakeHandler { _, _ ->
                handlerCalled = true
                NotificationIntakeResult(ProcessingOutcome.PROCESSED)
            },
        )

        val result = processor.process(
            RawBankNotification(
                packageName = "com.whatsapp",
                title = "Chat",
                text = "Pago pendiente 50000",
                postedAtUtcMillis = 1_766_431_800_000L,
            ),
        )

        assertFalse(handlerCalled)
        assertEquals(ProcessingOutcome.IGNORED, result.outcome)
        assertNull(result.bankCode)
        assertFalse(result.altersBalance)
    }
}
