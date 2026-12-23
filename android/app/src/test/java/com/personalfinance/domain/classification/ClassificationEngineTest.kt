package com.personalfinance.domain.classification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClassificationEngineTest {

    private val engine = ClassificationEngine()

    @Test
    fun `classifies default merchants respecting priority and accents`() {
        val rules = ClassificationEngine.DEFAULT_RULES
        assertEquals("exp-suscripciones", engine.classify("Pago mensual Netflix", rules))
        assertEquals("exp-suscripciones", engine.classify("Spotify Colombia", rules))
        assertEquals("exp-alimentacion", engine.classify("Compra en D1 Calle 80", rules))
        assertEquals("exp-alimentacion", engine.classify("Tiendas Ara", rules))
        assertEquals("exp-transporte", engine.classify("Viaje Uber", rules))
        assertEquals("exp-transporte", engine.classify("Estación Gasolina Terpel", rules))
        assertEquals("inc-salario", engine.classify("Pago de nomina empresa", rules))
        assertEquals("inc-rendimientos", engine.classify("Rendimientos diarios", rules))
        assertEquals("exp-salud", engine.classify("Compra Farmacia Cruz Verde", rules))
    }

    @Test
    fun `short tokens use word boundaries to avoid false positives`() {
        val rules = ClassificationEngine.DEFAULT_RULES
        assertNull(engine.classify("Compra para cumpleaños", rules))
        assertEquals("exp-alimentacion", engine.classify("Compra Ara", rules))
    }

    @Test
    fun `supports higher-priority exact and regex rules`() {
        val rules = ClassificationEngine.DEFAULT_RULES + listOf(
            ClassificationRuleRecord("custom-1", "^UBER\\s*EATS", RuleMatchType.REGEX, "exp-alimentacion", 120),
            ClassificationRuleRecord("custom-2", "Uber", RuleMatchType.EXACT, "exp-transporte", 110),
        )
        assertEquals("exp-alimentacion", engine.classify("Uber Eats Pedido 45", rules))
        assertEquals("exp-transporte", engine.classify("Uber", rules))
    }
}
