package com.personalfinance.ai

/**
 * Prompts Qwen3-1.7B with a concise Spanish few-shot instruction and strict JSON schema
 * to extract movement metadata from bank/SMS/Google Wallet notifications.
 */
class AiNotificationExtractor(
    private val engine: LocalLlmEngine,
) {
    suspend fun extract(
        bankName: String,
        sourceType: String,
        rawText: String,
        categoryNames: List<String>,
    ): AiExtractionOutput? {
        val safeText = rawText.trim().take(600)
        if (safeText.isEmpty()) return null

        val userPrompt = buildString {
            append("Entidad: ").append(bankName).append('\n')
            append("Canal: ").append(sourceType).append('\n')
            if (categoryNames.isNotEmpty()) {
                append("Categorías disponibles: ").append(categoryNames.take(20).joinToString(", ")).append('\n')
            }
            append("Notificación: \"").append(safeText).append("\"\n")
            append("JSON:")
        }

        val rawResponse = engine.extractJson(
            systemPrompt = SYSTEM_PROMPT,
            userPrompt = userPrompt,
            jsonSchema = JSON_SCHEMA,
        ) ?: return null

        return parseJsonOutput(rawResponse)
    }

    companion object {
        val SYSTEM_PROMPT = """
Eres un extractor contable estricto para notificaciones bancarias de Colombia (COP).
Reglas:
1. Ignora saldos disponibles, publicidad, códigos OTP, extractos o transacciones rechazadas (isFinancialMovement=false).
2. Usa direction="INCOME" solo si entra dinero real a la cuenta.
3. Usa direction="EXPENSE" solo si sale dinero por compra, pago o retiro.
4. Usa direction="TRANSFER" si menciona transferencia entre cuentas propias o pago a tarjeta de crédito.
5. Si no estás seguro de si es ingreso o gasto, usa direction="UNKNOWN" y baja confidence (<0.7).
6. amountCop es un número entero en pesos colombianos (sin puntos ni signos).
7. Nunca inventes un monto que no esté escrito en la notificación.
8. Responde SOLO JSON válido sin markdown ni explicaciones.

Ejemplo gasto:
Notificación: "Compra aprobada por $45.000 en Exito. Saldo disponible $1.200.000"
{"isFinancialMovement":true,"direction":"EXPENSE","movementType":"EXPENSE","amountCop":45000,"merchant":"Exito","categoryHint":"Alimentación","reference":null,"confidence":0.95,"ambiguityReason":null}

Ejemplo ingreso:
Notificación: "Recibiste $120.000 de Carlos Perez en tu cuenta"
{"isFinancialMovement":true,"direction":"INCOME","movementType":"INCOME","amountCop":120000,"merchant":"Carlos Perez","categoryHint":"Ingresos","reference":null,"confidence":0.94,"ambiguityReason":null}

Ejemplo ambiguo:
Notificación: "Movimiento procesado en tu cuenta por $30.000"
{"isFinancialMovement":true,"direction":"UNKNOWN","movementType":"UNKNOWN","amountCop":30000,"merchant":null,"categoryHint":null,"reference":null,"confidence":0.45,"ambiguityReason":"No indica si entra o sale dinero"}
        """.trimIndent()

        val JSON_SCHEMA = """
{
  "type": "object",
  "required": ["isFinancialMovement", "direction", "movementType", "amountCop", "confidence"],
  "properties": {
    "isFinancialMovement": { "type": "boolean" },
    "direction": { "type": "string", "enum": ["INCOME", "EXPENSE", "TRANSFER", "UNKNOWN"] },
    "movementType": { "type": "string", "enum": ["INCOME", "EXPENSE", "TRANSFER", "REFUND", "UNKNOWN"] },
    "amountCop": { "type": ["integer", "null"] },
    "merchant": { "type": ["string", "null"] },
    "categoryHint": { "type": ["string", "null"] },
    "reference": { "type": ["string", "null"] },
    "confidence": { "type": "number", "minimum": 0, "maximum": 1 },
    "ambiguityReason": { "type": ["string", "null"] }
  }
}
        """.trimIndent()

        private val THINK_BLOCK_REGEX = Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
        private val CODE_FENCE_REGEX = Regex("""```(?:json)?\s*([\s\S]*?)\s*```""", RegexOption.IGNORE_CASE)

        internal fun parseJsonOutput(raw: String): AiExtractionOutput? {
            var cleaned = THINK_BLOCK_REGEX.replace(raw, "").trim()
            CODE_FENCE_REGEX.find(cleaned)?.let { cleaned = it.groupValues[1].trim() }
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val jsonSlice = cleaned.substring(start, end + 1)

            return runCatching {
                val map = parseFlatJsonObject(jsonSlice) ?: return null
                val isFinancial = (map["isFinancialMovement"] as? Boolean) ?: false
                val direction = ((map["direction"] as? String) ?: "UNKNOWN").trim().uppercase()
                val movementType = ((map["movementType"] as? String) ?: "UNKNOWN").trim().uppercase()
                val amountCop = when (val rawAmt = map["amountCop"]) {
                    is Number -> rawAmt.toDouble().let { if (it.isNaN() || it <= 0.0) null else Math.round(it) }
                    is String -> rawAmt.trim().toDoubleOrNull()?.let { if (it <= 0.0) null else Math.round(it) }
                    else -> null
                }
                val merchant = map.optCleanString("merchant")
                val categoryHint = map.optCleanString("categoryHint")
                val reference = map.optCleanString("reference")
                val confidence = when (val rawConf = map["confidence"]) {
                    is Number -> rawConf.toDouble().let { if (it.isNaN()) 0.0 else it.coerceIn(0.0, 1.0) }
                    is String -> rawConf.trim().toDoubleOrNull()?.coerceIn(0.0, 1.0) ?: 0.0
                    else -> 0.0
                }
                val ambiguityReason = map.optCleanString("ambiguityReason")

                AiExtractionOutput(
                    isFinancialMovement = isFinancial,
                    direction = direction,
                    movementType = movementType,
                    amountCop = amountCop,
                    merchant = merchant,
                    categoryHint = categoryHint,
                    reference = reference,
                    confidence = confidence,
                    ambiguityReason = ambiguityReason,
                )
            }.getOrNull()
        }

        private fun Map<String, Any?>.optCleanString(key: String): String? =
            (this[key] as? String)?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

        /**
         * Minimal pure-Kotlin parser for flat JSON objects (strings, numbers, booleans, null).
         * Avoids Android JVM stub failures on `org.json.JSONObject` during local unit tests.
         */
        private fun parseFlatJsonObject(json: String): Map<String, Any?>? {
            val trimmed = json.trim()
            if (!trimmed.startsWith('{') || !trimmed.endsWith('}')) return null
            val result = mutableMapOf<String, Any?>()
            var i = 1
            val n = trimmed.length - 1
            while (i < n) {
                while (i < n && trimmed[i].isWhitespace()) i++
                if (i >= n) break
                if (trimmed[i] == ',') {
                    i++
                    continue
                }
                if (trimmed[i] != '"') return null
                val (key, nextAfterKey) = readJsonString(trimmed, i) ?: return null
                i = nextAfterKey
                while (i < n && trimmed[i].isWhitespace()) i++
                if (i >= n || trimmed[i] != ':') return null
                i++
                while (i < n && trimmed[i].isWhitespace()) i++
                if (i >= n) return null

                val value: Any?
                when {
                    trimmed[i] == '"' -> {
                        val (str, nextIdx) = readJsonString(trimmed, i) ?: return null
                        value = str
                        i = nextIdx
                    }
                    trimmed.startsWith("true", startIndex = i) -> {
                        value = true
                        i += 4
                    }
                    trimmed.startsWith("false", startIndex = i) -> {
                        value = false
                        i += 5
                    }
                    trimmed.startsWith("null", startIndex = i) -> {
                        value = null
                        i += 4
                    }
                    else -> {
                        val numStart = i
                        while (i < n && (trimmed[i].isDigit() || trimmed[i] in "-+.eE")) i++
                        val token = trimmed.substring(numStart, i)
                        if (token.isEmpty()) return null
                        value = token.toDoubleOrNull() ?: return null
                    }
                }
                result[key] = value
            }
            return result
        }

        private fun readJsonString(src: String, startQuote: Int): Pair<String, Int>? {
            val sb = StringBuilder()
            var i = startQuote + 1
            while (i < src.length) {
                val ch = src[i]
                when (ch) {
                    '\\' -> {
                        if (i + 1 >= src.length) return null
                        val esc = src[i + 1]
                        when (esc) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 5 >= src.length) return null
                                val code = src.substring(i + 2, i + 6).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                i += 4
                            }
                            else -> sb.append(esc)
                        }
                        i += 2
                    }
                    '"' -> return sb.toString() to (i + 1)
                    else -> {
                        sb.append(ch)
                        i++
                    }
                }
            }
            return null
        }
    }
}
