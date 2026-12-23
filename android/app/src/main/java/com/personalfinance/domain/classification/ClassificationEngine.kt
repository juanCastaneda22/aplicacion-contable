package com.personalfinance.domain.classification

import java.text.Normalizer

enum class RuleMatchType {
    EXACT,
    CONTAINS,
    REGEX,
}

data class ClassificationRuleRecord(
    val id: String,
    val pattern: String,
    val matchType: RuleMatchType,
    val categoryId: String,
    val priority: Int,
    val enabled: Boolean = true,
)

/**
 * Deterministic rule-based classification engine (no AI).
 * Evaluates enabled rules ordered by priority DESC supporting EXACT, CONTAINS, and REGEX.
 */
class ClassificationEngine {

    fun classify(description: String, rules: List<ClassificationRuleRecord>): String? {
        val normalizedDesc = normalize(description)
        if (normalizedDesc.isEmpty()) return null

        val ordered = rules.asSequence()
            .filter { it.enabled && it.pattern.isNotBlank() }
            .sortedByDescending { it.priority }

        for (rule in ordered) {
            val matched = when (rule.matchType) {
                RuleMatchType.EXACT -> normalizedDesc == normalize(rule.pattern)
                RuleMatchType.CONTAINS -> containsControlled(normalizedDesc, normalize(rule.pattern))
                RuleMatchType.REGEX -> runCatching {
                    Regex(rule.pattern, RegexOption.IGNORE_CASE).containsMatchIn(description)
                }.getOrDefault(false)
            }
            if (matched) return rule.categoryId
        }
        return null
    }

    private fun containsControlled(normalizedDesc: String, normalizedPattern: String): Boolean {
        if (normalizedPattern.isEmpty()) return false
        // Short patterns (like "D1" or "Ara") match on word boundaries to avoid false positives.
        return if (normalizedPattern.length <= 3) {
            Regex("""(?<![a-z0-9])${Regex.escape(normalizedPattern)}(?![a-z0-9])""")
                .containsMatchIn(normalizedDesc)
        } else {
            normalizedDesc.contains(normalizedPattern)
        }
    }

    private fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
        return DIACRITICS.replace(decomposed, "").lowercase()
    }

    companion object {
        private val DIACRITICS = Regex("\\p{InCombiningDiacriticalMarks}+")

        val DEFAULT_RULES: List<ClassificationRuleRecord> = listOf(
            ClassificationRuleRecord("rule-netflix", "Netflix", RuleMatchType.CONTAINS, "exp-suscripciones", 100),
            ClassificationRuleRecord("rule-spotify", "Spotify", RuleMatchType.CONTAINS, "exp-suscripciones", 100),
            ClassificationRuleRecord("rule-d1", "D1", RuleMatchType.CONTAINS, "exp-alimentacion", 90),
            ClassificationRuleRecord("rule-ara", "Ara", RuleMatchType.CONTAINS, "exp-alimentacion", 90),
            ClassificationRuleRecord("rule-uber", "Uber", RuleMatchType.CONTAINS, "exp-transporte", 90),
            ClassificationRuleRecord("rule-gasolina", "Gasolina", RuleMatchType.CONTAINS, "exp-transporte", 80),
            ClassificationRuleRecord("rule-nomina", "Nómina", RuleMatchType.CONTAINS, "inc-salario", 90),
            ClassificationRuleRecord("rule-rendimientos", "Rendimientos", RuleMatchType.CONTAINS, "inc-rendimientos", 90),
            ClassificationRuleRecord("rule-farmacia", "Farmacia", RuleMatchType.CONTAINS, "exp-salud", 80),
        )
    }
}
