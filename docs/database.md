# Base de datos local cifrada (Room + SQLCipher)

La aplicación utiliza una **única base de datos Room/SQLite** (`personal_finance_encrypted.db`) cifrada con **SQLCipher `4.6.1`**, administrada exclusivamente desde Kotlin. Angular/Ionic nunca accede directamente a SQLite.

Esquema exportado por KSP: `android/app/schemas/com.personalfinance.database.FinanceDatabase/1.json`.

## Convenciones
- **Identificadores:** UUID (`TEXT PRIMARY KEY NOT NULL`).
- **Dinero:** enteros en centavos (`INTEGER` / `Long`). Ejemplo: `$85.000 COP` = `8500000`. Nunca `FLOAT` ni `DOUBLE`.
- **Fechas:** timestamps UTC en milisegundos (`INTEGER` / `Long`), presentadas en zona horaria `America/Bogota`.
- **Migraciones:** versionadas en `DatabaseMigrations.kt`. Las migraciones destructivas están deshabilitadas para proteger el historial financiero.

## Tablas (10)
1. `banks` — Entidades soportadas (`NEQUI`, `NU`, `CAJA_SOCIAL`).
2. `accounts` — Productos bancarios (`SAVINGS`, `DEPOSIT`, `CREDIT_CARD`), saldo inicial, fecha de corte y estado (`ACTIVE`, `ARCHIVED`).
3. `categories` — Categorías de ingresos (6 base) y gastos (10 base), más categorías personalizadas.
4. `transactions` — Movimientos financieros con separación entre `direction` (`CREDIT`/`DEBIT`) y `type` (`INCOME`/`EXPENSE`/`TRANSFER`/`REFUND`/`ADJUSTMENT`). Índices: `(account_id, transaction_at)`, `(type)`, `(category_id)`.
5. `transaction_sources` — Trazabilidad de origen (`MANUAL`, `NOTIFICATION`, `IMPORT_CSV`, `IMPORT_PDF`, `IMPORT_XLSX`, `RECONCILIATION`) con índice único `(source_type, source_identifier)`.
6. `classification_rules` — Reglas priorizadas para Fase 3 (`EXACT`, `CONTAINS`, `REGEX`).
7. `transfers` — Vínculo entre débito/crédito de cuentas propias para Fase 3.
8. `imports` — Historial de archivos importados con `file_hash_sha256` único para Fase 3.
9. `reconciliations` — Conciliaciones de saldo real vs calculado y ajuste opcional para Fase 3.
10. `settings` — Configuración clave-valor de la aplicación.

## Datos semilla (`onCreate`)
- **Bancos:** Nequi, Nu, Banco Caja Social.
- **Ingresos:** Salario, Ingresos adicionales, Rendimientos, Ventas, Regalos, Otros ingresos.
- **Gastos:** Alimentación, Transporte, Vivienda, Servicios, Salud, Educación, Entretenimiento, Suscripciones, Compras, Otros gastos.
