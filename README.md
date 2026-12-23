# Personal Finance v1.0.0

Aplicación Android **local-first** y **offline** de uso personal para registrar, clasificar y consultar ingresos, gastos y transferencias de **Nequi**, **Nu** y **Banco Caja Social**.

## Stack tecnológico (versiones fijadas)
- **Frontend:** Angular `20.3.36`, Ionic `8.8.21`, TypeScript `~5.8.3`, Signals/RxJS, Chart.js `4.4.9`
- **Puente nativo:** Capacitor `7.6.11` (`FinanceBridgePlugin`)
- **Backend local:** Kotlin `2.0.21`, Room `2.6.1`, KSP `2.0.21-1.0.28`, SQLCipher `4.6.1`, Android Keystore AES-256-GCM
- **Android:** JDK 21, `minSdk 26`, `targetSdk 35`, `compileSdk 35`
- **Pruebas:** JUnit 4 + Vitest `^3.2.7` / Angular TestBed

## Estado del proyecto (`PLAN_DESARROLLO.md`)
- **Fase 1 — Integración bancaria:** Infraestructura, `BankNotificationListenerService`, `NotificationFilter`, `FinanceBridgePlugin` y onboarding completados. *Pendiente validar paquetes y muestras reales en dispositivo.*
- **Fase 2 — Sistema principal:** BD Room + SQLCipher + Keystore (10 tablas, esquema exportado `1.json`), `FinancialCalculator`, Cuentas, Movimientos, Categorías y Dashboard con Chart.js completados y probados.
- **Fase 3 — Automatización financiera:** `BankParserRegistry` + adaptadores independientes, `DeduplicationEngine` (3 niveles + SHA-256), `ClassificationEngine` (reglas + aprendizaje al corregir categoría), `TransferDetector`, `MovementPipeline`, importación CSV con vista previa atómica (PDF/XLSX en espera de muestras reales) y conciliación bancaria completados.

## Documentación
- [Arquitectura](docs/architecture.md)
- [Base de datos](docs/database.md)
- [Integraciones bancarias](docs/bank-integrations.md)
- [Reglas financieras](docs/business-rules.md)
- [Seguridad](docs/security.md)
- [Plan de pruebas](docs/test-plan.md)

## Comandos
```powershell
npm install
npm test
npm run build
npx cap sync android
cd android; .\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
```

## Validaciones pendientes
- Versión exacta de Android del dispositivo físico.
- Paquetes Android y muestras anonimizadas reales de Nequi, Nu y Banco Caja Social.
- Extractos PDF/XLSX reales anonimizados de cada entidad.
- Remoto GitHub (`origin` devolvió `Repository not found` durante la inspección inicial).
