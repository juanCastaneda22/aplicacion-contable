# Reglas financieras (`FinancialCalculator.kt`)

Todas las reglas se ejecutan exclusivamente en Kotlin usando aritmética entera en centavos (`Long`).

## Elegibilidad
- Solo los movimientos con estado `CONFIRMED` afectan saldos e indicadores.
- Movimientos `PENDING`, `REVERSED` (anulados lógicamente) y `REJECTED` se conservan para trazabilidad, pero no alteran saldos ni KPIs.

## Cálculo de saldo por cuenta
Solo se consideran movimientos con `transaction_at >= account.cutoff_date`:
- **Cuentas de dinero (`SAVINGS`, `DEPOSIT`):** `saldo_inicial + créditos_confirmados − débitos_confirmados`.
- **Tarjetas de crédito (`CREDIT_CARD`):** `deuda_inicial + compras_débito_confirmadas − pagos_crédito_confirmados`.

## Indicadores del periodo
- **Ingresos:** suma de movimientos confirmados con `type = INCOME`.
- **Gastos netos:** `max(0, suma(EXPENSE) − suma(REFUND))`.
- **Flujo neto:** `ingresos − gastos_netos`.
- **Tasa de ahorro estimada:** `(flujo_neto / ingresos) × 100` cuando `ingresos > 0`; de lo contrario `0`.
- **Activos:** suma de saldos de cuentas activas `SAVINGS` y `DEPOSIT`.
- **Pasivos:** suma de saldos de deuda (`>= 0`) de tarjetas de crédito activas.
- **Patrimonio neto registrado:** `activos − pasivos`.

## Exclusiones anti-duplicación
- `TRANSFER` (transferencias propias y pagos de tarjeta desde cuentas propias) nunca se contabiliza como ingreso ni gasto real.
- `ADJUSTMENT` (ajustes de conciliación) nunca se contabiliza como ingreso ni gasto real.

## Aviso obligatorio en interfaz
Todos los saldos se presentan explícitamente como **Saldo registrado** / **Saldo de deuda registrado**, nunca como saldo bancario en tiempo real.
