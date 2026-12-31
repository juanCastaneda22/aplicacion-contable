# Personal Finance v1.1.0

Aplicación Android **local-first** y **100 % offline** de uso personal para registrar, clasificar y consultar ingresos, gastos y transferencias de **Nequi**, **Nu**, **Banco Caja Social**, **Efectivo** y canal asistido opcional **Google Wallet**.

## Stack tecnológico (versiones fijadas)
- **Frontend:** Angular `20.3.36`, Ionic `8.8.21`, TypeScript `~5.8.3`, Signals/RxJS, Chart.js `4.4.9`
- **Puente nativo:** Capacitor `7.6.11` (`FinanceBridgePlugin`)
- **Backend local:** Kotlin `2.0.21`, Room `2.6.1` (esquema **`v5`**), KSP `2.0.21-1.0.28`, SQLCipher `4.6.1`, Android Keystore AES-256-GCM, ML Kit Text Recognition offline (`16.0.1`), AndroidX Biometric (`1.1.0`)
- **Android:** JDK 21, `minSdk 26`, `targetSdk 35`, `compileSdk 35` (R8 `minifyEnabled true` + `shrinkResources true` en `release`)
- **Pruebas:** JUnit 4 + `MigrationTestHelper` (`1 → 2 → 3 → 4 → 5`) + Vitest `^3.2.7` / Angular TestBed

## Estado del proyecto (`v1.1.0`)
- **Fase 1 — Integración bancaria y asistida:** `BankNotificationListenerService`, `NotificationFilter`, soporte SMS Banco Caja Social, Google Wallet opcional (`formatValidated = false`), OCR offline de comprobantes en imagen (`ACTION_SEND` + ML Kit), `FinanceBridgePlugin` y onboarding completados.
- **Fase 2 — Sistema principal:** BD Room + SQLCipher + Keystore (11 tablas, esquemas exportados `1.json`..`5.json` con `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4` para `CASH`, y `MIGRATION_4_5` para ciclo de tarjetas de crédito `billing_closing_day`/`payment_due_day`), `FinancialCalculator`, Cuentas con ciclo de corte y pago guiado como transferencia propia, Movimientos con paginación `ion-infinite-scroll`, Categorías, Dashboard con Chart.js y Topes DIAN 2026/2027 (entradas bancarias + consumos TC + drill-down simétrico + indicador de pendientes), modo oscuro y manejo nativo del gesto Atrás.
- **Fase 3 — Automatización, calibración y hardening:** `BankParserRegistry`, `DeduplicationEngine`, `ClassificationEngine` (CRUD completo + regla inline desde `/pending`), `TransferDetector`, `MovementPipeline`, bandeja dedicada `/pending` (calibración ofuscada opt-in, prevención `POSSIBLE_TRANSFER`, aprobación en lote), respaldo/restauración cifrada offline `PFBK01` (`snapshotVersion = 2` con normalizador retrocompatible `v1 → v2` y recordatorio pasivo), bloqueo biométrico/PIN solo en capa UI (`setUserAuthenticationRequired(false)` intacto en Keystore), importación CSV y conciliación bancaria guiada.

## Documentación
- [Plan de mejoras y auditoría](PLAN_MEJORAS.md)
- [Arquitectura](docs/architecture.md)
- [Base de datos](docs/database.md)
- [Integraciones bancarias](docs/bank-integrations.md)
- [Reglas financieras](docs/business-rules.md)
- [Seguridad](docs/security.md)
- [Plan de pruebas](docs/test-plan.md)
- [Continuar en otro PC](docs/continuar-en-otro-pc.md)

## Comandos
```powershell
npm install
npm test
npm run build
npx cap sync android
cd android; .\gradlew.bat testDebugUnitTest compileDebugAndroidTestKotlin assembleDebug
```

## Validaciones pendientes en dispositivo
- Muestras reales anonimizadas/ofuscadas de Nequi, Nu, Banco Caja Social y Google Wallet para poblar `validatedRules` y `validatedSenders` (SMS).
- Extractos PDF/XLSX reales anonimizados de cada entidad.
- Ejecución instrumentada en dispositivo/emulador de `Migration1To2InstrumentedTest` (`1 → 5`).
