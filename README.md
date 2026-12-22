# Personal Finance v1.0.0

Aplicación Android **local-first** y **offline** de uso personal para registrar, clasificar y consultar ingresos, gastos y transferencias de **Nequi**, **Nu** y **Banco Caja Social**.

## Arquitectura

`Notificaciones / Extractos → Filtros y parsers Kotlin → Motor financiero → Room/SQLite cifrado (SQLCipher) → Plugin Capacitor FinanceBridge → Angular 20 / Ionic 8`

Kotlin es propietario de la persistencia y la lógica financiera. Angular/Ionic consume el plugin nativo `FinanceBridge`.

## Stack tecnológico (versiones fijadas)

- **Angular:** `20.3.36`
- **Ionic:** `8.8.21`
- **Capacitor:** `7.6.11`
- **TypeScript:** `~5.8.3`
- **Vitest:** `^3.2.7`
- **Kotlin / Android:** JDK 21, `minSdk 26`, `targetSdk 35`, `compileSdk 35`

## Estructura del proyecto

- `android/app/src/main/java/com/personalfinance/`
  - `bridge/` — Plugin Capacitor `FinanceBridgePlugin`
  - `notifications/` — `BankNotificationListenerService`, `NotificationFilter`, `NotificationProcessor`, `AuthorizedBankRegistry`
  - `integrations/{nequi,nu,cajasocial}/` — Parsers bancarios (pendientes de muestras reales)
  - `domain/{models,classification,deduplication,transfers,reconciliation}/`
  - `database/{entities,dao,migrations}/`
  - `repositories/`, `importers/`, `security/`
- `src/app/`
  - `core/{models,services,repositories,plugins,stores}/`
  - `features/{onboarding,dashboard,accounts,transactions,categories,transfers,imports,reconciliation,settings}/`
  - `shared/{components,pipes,directives,utils}/`
- `tests/fixtures/{notifications,statements}/`
- `docs/`

## Estado de desarrollo

- **Fase 1 — Integración bancaria:** En ejecución (ver `docs/bank-integrations.md`).
- **Fase 2 — Sistema principal:** Pendiente.
- **Fase 3 — Automatización financiera:** Pendiente.

## Comandos

```powershell
npm install
npm test
npm run build
npx cap sync android
cd android; .\gradlew.bat testDebugUnitTest assembleDebug
```

## Validaciones pendientes

- Versión exacta de Android del dispositivo físico.
- Paquetes Android y muestras anonimizadas reales de Nequi, Nu y Banco Caja Social.
- Estructura real de extractos PDF/XLSX anonimizados.
