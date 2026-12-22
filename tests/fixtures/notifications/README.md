# Fixtures anonimizadas de notificaciones

Coloca aquí únicamente muestras **anonimizadas** (nunca credenciales, números de documento, números de cuenta completos ni códigos OTP reales).

## Esquema JSON recomendado

```json
{
  "bank": "NEQUI | NU | CAJA_SOCIAL",
  "sampleType": "RECEIVED | SENT | CARD_PURCHASE | WITHDRAWAL | BILL_PAYMENT | YIELD | FEE | REFUND | REJECTED",
  "androidVersion": "14",
  "packageName": "paquete.verificado.del.banco",
  "title": "Título anonimizado",
  "text": "Texto completo anonimizado",
  "subText": null,
  "postedAtUtcMillis": 1766431800000,
  "expected": {
    "direction": "CREDIT | DEBIT",
    "type": "INCOME | EXPENSE | TRANSFER | REFUND | ADJUSTMENT",
    "amountMinor": 8500000,
    "currency": "COP",
    "description": "Descripción esperada",
    "productHint": "Opcional",
    "reference": null,
    "status": "CONFIRMED | PENDING | REVERSED | REJECTED"
  }
}
```
