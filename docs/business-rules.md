# Reglas financieras (`FinancialCalculator.kt`)

Todas las reglas se ejecutan en Kotlin usando aritmética entera en centavos (`Long`) y zona horaria `America/Bogota` (`UTC-5`).

## Elegibilidad
- Solo los movimientos con estado `CONFIRMED` afectan saldos e indicadores.
- Movimientos `PENDING`, `REVERSED` (anulados lógicamente) y `REJECTED` se conservan para trazabilidad, pero no alteran saldos ni KPIs.

## Cálculo de saldo por cuenta
Solo se consideran movimientos confirmados con `transaction_at >= account.cutoff_date`:
- **Cuentas de dinero (`SAVINGS`, `DEPOSIT`):** `saldo_inicial + créditos_confirmados − débitos_confirmados`.
- **Tarjetas de crédito (`CREDIT_CARD`):** `deuda_inicial + compras_débito_confirmadas − pagos_crédito_confirmados`.

## Indicadores del periodo (`DashboardData`)
- **Ingresos:** suma de movimientos confirmados con `type = INCOME`.
- **Gastos netos:** `max(0, suma(EXPENSE) − suma(REFUND))`.
- **Flujo neto:** `ingresos − gastos_netos`.
- **Tasa de ahorro estimada:** `(flujo_neto / ingresos) × 100` cuando `ingresos > 0`; de lo contrario `0`.
- **Activos, Pasivos y Patrimonio neto (`assetsMinor`, `liabilitiesMinor`, `netWorthMinor`):** se conservan en el cálculo y contrato del dominio (`activos − pasivos`) aunque la tarjeta visual de 3 columnas se retiró de `DashboardPage` para priorizar claridad visual.

## Exclusiones anti-duplicación
- `TRANSFER` (transferencias propias y pagos de tarjeta desde cuentas propias) nunca se contabiliza como ingreso ni gasto real.
- `ADJUSTMENT` (ajustes de conciliación) nunca se contabiliza como ingreso ni gasto real.

## Resumen anual informativo de ingresos (`computeAnnualIncomeTaxSummary`)
- **Universo (una sola barra bancaria):** consolida únicamente cuentas bancarias y billeteras digitales (**excluye cuentas de `CASH` / Efectivo físico**), incluyendo cuentas archivadas y sin recortar por `account.cutoff_date`, dentro de los límites exactos del año gravable en `America/Bogota` (`Y-01-01 00:00:00.000 -05:00` a `Y-12-31 23:59:59.999 -05:00`).
- **Indicador principal de la barra (`estimatedBankConsignmentsMinor`):** conforme a la doctrina de la DIAN sobre el **Art. 594-3 lit. c E.T.**, las **transferencias entre cuentas del mismo titular SÍ suman** para evaluar el tope formal de `1.400 UVT` de consignaciones bancarias, depósitos o inversiones; por ello la barra única suma todas las entradas `CONFIRMED + CREDIT` en cuentas bancarias (excluyendo Efectivo).
- **Desglose informativo (`totalIncomeMinor` vs `bankSelfTransfersCreditMinor`):** dentro del detalle se distinguen los ingresos reales bancarios (`INCOME`) de los traslados entre cuentas propias (`TRANSFER`, que **no** son ingreso gravado según Art. 26 E.T.).
- **UVT oficial verificada:** utiliza únicamente resoluciones oficiales en firme de la DIAN (ej. Año Gravable 2026 → Declaración 2027: **Resolución DIAN 000238 del 15-12-2025**, `UVT 2026 = $52.374 COP`, referencia `1.400 UVT = $73.323.600 COP` según Arts. 592, 593 y 594-3 E.T.). Si un año gravable aún no cuenta con resolución definitiva publicada, no expone valores en borrador como topes oficiales fijos.
- **Carácter informativo:** el indicador no diagnostica si el usuario está obligado o no a declarar renta ni sustituye certificados bancarios o asesoría contable.

## Aviso obligatorio en interfaz
Todos los saldos se presentan explícitamente como **Saldo registrado** / **Saldo de deuda registrado**, nunca como saldo bancario en tiempo real.
