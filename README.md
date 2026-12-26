# Personal Finance v1.1.0

Aplicación Android **local-first** y **offline** de uso personal para registrar, clasificar y consultar ingresos, gastos y transferencias de **Nequi**, **Nu** y **Banco Caja Social**.

## Stack tecnológico (versiones fijadas)
- **Frontend:** Angular `20.3.36`, Ionic `8.8.21`, TypeScript `~5.8.3`, Signals/RxJS, Chart.js `4.4.9`
- **Puente nativo:** Capacitor `7.6.11` (`FinanceBridgePlugin`)
- **Backend local:** Kotlin `2.0.21`, Room `2.6.1` (esquema `v2`), KSP `2.0.21-1.0.28`, SQLCipher `4.6.1`, Android Keystore AES-256-GCM
- **Android:** JDK 21, `minSdk 26`, `targetSdk 35`, `compileSdk 35`
- **Pruebas:** JUnit 4 + `MigrationTestHelper` (Room `androidTest`) + Vitest `^3.2.7` / Angular TestBed

## Estado del proyecto (`PLAN_DESARROLLO.md`)
- **Fase 1 — Integración bancaria:** Infraestructura, `BankNotificationListenerService`, `NotificationFilter`, soporte SMS Banco Caja Social, `FinanceBridgePlugin` y onboarding completados. *Pendiente validar paquetes y muestras reales en dispositivo.*
- **Fase 2 — Sistema principal:** BD Room + SQLCipher + Keystore (11 tablas, esquemas exportados `1.json` y `2.json` con `MIGRATION_1_2` para `pending_notification_events`), `FinancialCalculator`, Cuentas, Movimientos, Categorías, Dashboard con Chart.js, modo oscuro y manejo nativo del gesto Atrás completados.
- **Fase 3 — Automatización y hardening:** `BankParserRegistry` + adaptadores independientes, `DeduplicationEngine` indexado (3 niveles + SHA-256), `ClassificationEngine` (reglas + aprendizaje al corregir categoría), `TransferDetector`, `MovementPipeline`, bandeja dedicada `/pending`, fechas `America/Bogota`, salud de captura y guía de batería por fabricante, captura local de muestras ofuscadas en memoria, respaldo/restauración cifrada offline `PFBK01` (SAF), importación CSV con vista previa atómica y conciliación bancaria completados.

## Documentación
- [Arquitectura](docs/architecture.md)
- [Base de datos](docs/database.md)
- [Integraciones bancarias](docs/bank-integrations.md)
- [Reglas financieras](docs/business-rules.md)
- [Seguridad](docs/security.md)
- [Plan de pruebas](docs/test-plan.md)
- [Análisis y mejoras](docs/analisis-y-mejoras.md)
- [Continuar en otro PC](docs/continuar-en-otro-pc.md)

## Comandos
```powershell
npm install
npm test
npm run build
npx cap sync android
cd android; .\gradlew.bat testDebugUnitTest compileDebugAndroidTestKotlin assembleDebug assembleRelease
```

## Validaciones pendientes
- Muestras reales anonimizadas/ofuscadas de Nequi, Nu y Banco Caja Social (entrada, salida, compra y rechazo) para poblar `validatedRules` y `validatedSenders` (SMS).
- Extractos PDF/XLSX reales anonimizados de cada entidad.
- Siguientes fases opcionales: lectura local de comprobantes en imagen (`ACTION_SEND` + OCR), bloqueo biométrico/PIN, ciclo de tarjeta de crédito y presupuestos/metas/suscripciones.
