# Base de datos local cifrada (Room + SQLCipher)

La aplicación utiliza una **única base de datos Room/SQLite** (`personal_finance_encrypted.db`) cifrada con **SQLCipher `4.6.1`**, administrada exclusivamente desde Kotlin. Angular/Ionic nunca accede directamente a SQLite.

Esquemas exportados por KSP:
- `android/app/schemas/com.personalfinance.database.FinanceDatabase/1.json`
- `android/app/schemas/com.personalfinance.database.FinanceDatabase/2.json`
- `android/app/schemas/com.personalfinance.database.FinanceDatabase/3.json`
- `android/app/schemas/com.personalfinance.database.FinanceDatabase/4.json`

## Convenciones
- **Identificadores:** UUID (`TEXT PRIMARY KEY NOT NULL`).
- **Dinero:** enteros en centavos (`INTEGER` / `Long`). Ejemplo: `$85.000 COP` = `8500000`. Nunca `FLOAT` ni `DOUBLE`.
- **Fechas:** timestamps UTC en milisegundos (`INTEGER` / `Long`), evaluados y presentados en zona horaria `America/Bogota` (`UTC-5`).
- **Migraciones:** versionadas en `DatabaseMigrations.kt` (`MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`). Las migraciones destructivas están deshabilitadas para proteger el historial financiero.

## Tablas (11 en esquema v4)
1. `banks` — Entidades soportadas (`NEQUI`, `NU`, `CAJA_SOCIAL`) y billetera manual de efectivo (`CASH`, agregada en `MIGRATION_3_4`).
2. `accounts` — Productos bancarios y efectivo (`SAVINGS`, `DEPOSIT`, `CREDIT_CARD`, `CASH`), saldo inicial, fecha de corte y estado (`ACTIVE`, `ARCHIVED`). Índice: `(bank_code)`.
3. `categories` — Categorías de ingresos (6 base) y gastos (10 base), más categorías personalizadas (eliminables únicamente si no son base y no tienen movimientos asociados).
4. `transactions` — Movimientos financieros con separación entre `direction` (`CREDIT`/`DEBIT`) y `type` (`INCOME`/`EXPENSE`/`TRANSFER`/`REFUND`/`ADJUSTMENT`). Índices:
   - `idx_transactions_account_date`: `(account_id, transaction_at)`
   - `idx_transactions_type`: `(type)`
   - `idx_transactions_category`: `(category_id)`
   - `idx_transactions_status_date` (`MIGRATION_2_3`): `(status, transaction_at)`
5. `transaction_sources` — Trazabilidad de origen (`MANUAL`, `NOTIFICATION`, `NOTIFICATION_ASSISTED`, `SMS_ASSISTED`, `RECEIPT_IMAGE`, `IMPORT_CSV`, `IMPORT_PDF`, `IMPORT_XLSX`, `RECONCILIATION`) con índice único `(source_type, source_identifier)`.
6. `classification_rules` — Reglas priorizadas editables (`EXACT`, `CONTAINS`, `REGEX`) con validación de conflictos.
7. `transfers` — Vínculo entre débito/crédito de cuentas propias (`SUGGESTED`, `CONFIRMED`, `REJECTED`).
8. `imports` — Historial de archivos importados con `file_hash_sha256` único.
9. `reconciliations` — Conciliaciones de saldo real vs calculado y ajuste opcional (`ADJUSTMENT`).
10. `settings` — Configuración clave-valor de la aplicación.
11. `pending_notification_events` (`MIGRATION_1_2`) — Bandeja cifrada de candidatos pendientes provenientes de notificaciones, SMS asistidos o comprobantes OCR en imagen (`ACTION_SEND`). Índices: único `(source_identifier, content_hash)`, `(status, posted_at_utc_millis)` y `(bank_code)`.

## Optimización de consultas SQL
- Los saldos por cuenta se agregan en SQLite (`TransactionDao.sumConfirmedByAccountAfterCutoff`) respetando `status = 'CONFIRMED'` y `transaction_at >= cutoff_date`, evitando cargar toda la tabla `transactions` en memoria.
- `getTransactions` filtra y busca por `description` y `reference` directamente en SQL con soporte de `LIMIT` y `OFFSET`, y carga `transaction_sources` únicamente para los IDs devueltos.
