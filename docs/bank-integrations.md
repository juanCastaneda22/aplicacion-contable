# Integraciones bancarias — Validación de notificaciones

> **Estado general:** Pendiente de muestras reales anonimizadas.
> No se han inventado nombres de paquete (`packageName`), expresiones regulares ni formatos bancarios.

## Bancos en alcance
- **Nequi** (`NEQUI`)
- **Nu** (`NU`)
- **Banco Caja Social** (`CAJA_SOCIAL`)

## Matriz de validación de notificaciones (Fase 1.2)

| Tipo de movimiento | Nequi | Nu | Banco Caja Social |
| --- | --- | --- | --- |
| Dinero recibido | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada |
| Dinero enviado | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada |
| Compra con tarjeta | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada |
| Retiro de efectivo | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada |
| Pago de servicios | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada |
| Rendimientos financieros | Pendiente (validar si aplica) | Pendiente de muestra real anonimizada | Pendiente (validar si aplica) |
| Cobro de comisiones | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada |
| Devoluciones | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada |
| Transacciones rechazadas | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada | Pendiente de muestra real anonimizada |

## Campos requeridos por muestra anonimizada

Para cada muestra proporcionada por el usuario se debe validar:

1. `packageName` — Aplicación Android de origen (verificada en dispositivo real).
2. `title` — Título exacto de la notificación (anonimizado).
3. `text` / `bigText` — Cuerpo completo del mensaje (anonimizado).
4. `amount` — Valor de la transacción y formato numérico.
5. `timestamp` — Fecha y hora (`postedAtUtcMillis` y zona `America/Bogota`).
6. `description` — Comercio, contraparte o concepto.
7. `product` — Cuenta de ahorro, depósito o tarjeta de crédito asociada.
8. `reference` — Referencia bancaria, si aparece.
9. `status` — Confirmada, pendiente, reversada o rechazada.

## Registro de paquetes verificados

| Banco | `packageName` | Estado | Versión Android validada |
| --- | --- | --- | --- |
| Nequi | `com.nequi.MobileApp` | Verificado en Google Play y dispositivo real (`RF8X10FWKNB`) | Android 17 |
| Nu | `com.nu.production` | Verificado en Google Play y dispositivo real (`RF8X10FWKNB`) | Android 17 |
| Banco Caja Social | `com.bcs.retail` | Verificado en Google Play y dispositivo real (`RF8X10FWKNB`) | Android 17 |

Los paquetes oficiales están registrados en `AuthorizedBankRegistry.DEFAULT_OFFICIAL_PACKAGES` (compartido por el filtro y los parsers). Sin embargo, **las reglas de parseo de texto permanecen vacías (`PENDING_SAMPLES`) hasta validar muestras reales anonimizadas** de cada banco; no se inventan formatos ni se marca `VERIFIED` sin evidencia real.

## Nota de cobertura
La captura mediante notificaciones Android (`NotificationListenerService`) no garantiza el 100 % de los movimientos. En Fase 3 se complementará con importación de extractos y conciliación bancaria.
