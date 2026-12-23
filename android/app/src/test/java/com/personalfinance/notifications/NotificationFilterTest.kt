package com.personalfinance.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NotificationFilterTest {

    private lateinit var registry: AuthorizedBankRegistry
    private lateinit var filter: NotificationFilter
    private var enabledBanks: Set<BankCode> = BankCode.entries.toSet()

    // Synthetic package names used exclusively in unit tests.
    private val fakeBankPackage = "test.synthetic.bank.a"

    @Before
    fun setUp() {
        enabledBanks = BankCode.entries.toSet()
        registry = AuthorizedBankRegistry(
            initialVerifiedPackages = mapOf(fakeBankPackage to BankCode.NEQUI),
            enabledBanksProvider = { enabledBanks },
        )
        filter = NotificationFilter(registry)
    }

    @Test
    fun `discards WhatsApp and unauthorized packages`() {
        val notif = RawBankNotification(
            packageName = "com.whatsapp",
            title = "Contacto",
            text = "Te envié 50000",
            postedAtUtcMillis = 1_766_431_800_000L,
        )
        assertEquals(FilterDecision.IgnoredUnauthorizedPackage, filter.evaluate(notif))
    }

    @Test
    fun `discards notifications when registry has no verified packages`() {
        val emptyFilter = NotificationFilter(AuthorizedBankRegistry())
        val notif = RawBankNotification(
            packageName = fakeBankPackage,
            title = "Pago",
            text = "Compra por $85.000",
            postedAtUtcMillis = 1_766_431_800_000L,
        )
        assertEquals(FilterDecision.IgnoredUnauthorizedPackage, emptyFilter.evaluate(notif))
    }

    @Test
    fun `discards notifications from disabled bank`() {
        enabledBanks = setOf(BankCode.NU)
        val notif = RawBankNotification(
            packageName = fakeBankPackage,
            title = "Compra aprobada",
            text = "Compra en comercio por $45.000",
            postedAtUtcMillis = 1_766_431_800_000L,
        )
        assertEquals(FilterDecision.IgnoredDisabledBank, filter.evaluate(notif))
    }

    @Test
    fun `discards OTP verification codes and dynamic keys`() {
        val samples = listOf(
            "Tu código de verificación es 123456",
            "Usa tu clave dinámica 987654 para confirmar",
            "Your OTP is 456789",
            "No compartas este código de seguridad",
            "Token generado para tu transacción",
        )
        samples.forEach { text ->
            val notif = RawBankNotification(
                packageName = fakeBankPackage,
                title = "Seguridad",
                text = text,
                postedAtUtcMillis = 1_766_431_800_000L,
            )
            assertEquals("Expected OTP ignore for: $text", FilterDecision.IgnoredSensitiveOtp, filter.evaluate(notif))
        }
    }

    @Test
    fun `discards promotional and security alerts`() {
        val samples = listOf(
            "Promoción especial: aprovecha 20% de descuento hoy",
            "Alerta de seguridad: detectamos inicio de sesión en nuevo dispositivo",
            "Invita a tus amigos y gana beneficios",
            "Actualiza tu app para nuevas funciones",
        )
        samples.forEach { text ->
            val notif = RawBankNotification(
                packageName = fakeBankPackage,
                title = "Aviso",
                text = text,
                postedAtUtcMillis = 1_766_431_800_000L,
            )
            assertEquals("Expected non-financial ignore for: $text", FilterDecision.IgnoredNonFinancial, filter.evaluate(notif))
        }
    }

    @Test
    fun `discards blank notification content`() {
        val notif = RawBankNotification(
            packageName = fakeBankPackage,
            title = "  ",
            text = "",
            postedAtUtcMillis = 1_766_431_800_000L,
        )
        assertEquals(FilterDecision.IgnoredEmptyContent, filter.evaluate(notif))
    }

    @Test
    fun `accepts candidate financial notification from verified enabled bank`() {
        val notif = RawBankNotification(
            packageName = fakeBankPackage,
            title = "Compra realizada",
            text = "Pagaste $85.000 en Supermercado Ejemplo",
            postedAtUtcMillis = 1_766_431_800_000L,
        )
        val decision = filter.evaluate(notif)
        assertTrue(decision is FilterDecision.Accepted)
        assertEquals(BankCode.NEQUI, (decision as FilterDecision.Accepted).bankCode)
    }

    @Test
    fun `discards grouped summary notifications`() {
        val notif = RawBankNotification(
            packageName = fakeBankPackage,
            title = "2 notificaciones",
            text = "Resumen agrupado",
            postedAtUtcMillis = 1_766_431_800_000L,
            isGroupSummary = true,
        )
        assertEquals(FilterDecision.IgnoredGroupSummary, filter.evaluate(notif))
    }

    @Test
    fun `accepts notification using textLines when base text is blank`() {
        val notif = RawBankNotification(
            packageName = fakeBankPackage,
            title = "Movimiento",
            text = "",
            textLines = listOf("Movimiento sintético por $50.000"),
            postedAtUtcMillis = 1_766_431_800_000L,
        )
        val decision = filter.evaluate(notif)
        assertTrue(decision is FilterDecision.Accepted)
    }

    @Test
    fun `default official packages map Nequi, Nu, and Caja Social accurately`() {
        val officialRegistry = AuthorizedBankRegistry(
            initialVerifiedPackages = AuthorizedBankRegistry.DEFAULT_OFFICIAL_PACKAGES,
        )
        assertEquals(BankCode.NEQUI, officialRegistry.resolveBank("com.nequi.MobileApp"))
        assertEquals(BankCode.NU, officialRegistry.resolveBank("com.nu.production"))
        assertEquals(BankCode.CAJA_SOCIAL, officialRegistry.resolveBank("com.bcs.retail"))
        assertEquals(null, officialRegistry.resolveBank("co.com.bancocajasocial"))
    }
}
