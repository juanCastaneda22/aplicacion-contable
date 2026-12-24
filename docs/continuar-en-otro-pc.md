# Guía para continuar en otro PC

Última actualización: 2026-12-23

## Estado actual del repositorio

- **Repositorio:** `https://github.com/juanCastaneda22/aplicacion-contable.git`
- **Rama activa:** `develop`
- **Último commit subido:** `7c67510` (`feat: add sample capture, encrypted backup, capture health, Bogota dates, indexed dedup and /pending inbox`)
- **Commits recientes:**
  - `7c67510` — Captura local de muestras ofuscadas, respaldo/restauración cifrada SAF, salud de captura y guía de batería, fechas `America/Bogota`, deduplicación indexada, bandeja `/pending` y prueba `Migration1To2InstrumentedTest`.
  - `d3c3294` — Documento [analisis-y-mejoras.md](./analisis-y-mejoras.md).
  - `f418d86` — Manejo nativo del gesto Atrás (`OnBackPressedCallback` + `BackNavigationService`) y mejoras de flujo P0/P1/P2.
  - `8f1ab5f` — Rediseño UI/UX con modo oscuro, `SheetPickerModal`, ingresos asistidos y soporte SMS Banco Caja Social.
  - `c917887` — `MIGRATION_1_2` (`pending_notification_events`), `RemoteInput`, deep-link a categoría.

## Requisitos en el otro PC

- **Git**
- **Node.js** LTS y **npm**
- **JDK 21** (`jvmTarget = '21'` en `android/app/build.gradle`)
- **Android Studio / Android SDK** con:
  - `compileSdkVersion = 35` / `targetSdkVersion = 35` / `minSdkVersion = 26`
  - `platform-tools` (`adb`)

## Pasos de configuración inicial

```bash
git clone https://github.com/juanCastaneda22/aplicacion-contable.git
cd aplicacion-contable
git checkout develop
git pull origin develop
npm install
npx cap sync android
```

Si ya tenías el repositorio clonado:

```bash
git checkout develop
git pull origin develop
npm install
npx cap sync android
```

## Clave de firma `release` (muy importante)

El teléfono real (`RF8X10FWKNB`) tiene instalada la compilación **`release`** firmada con el keystore local (`android/keystore.properties`). Esos archivos **no están en Git** por seguridad.

- Para actualizar el teléfono encima sin perder datos (`adb install -r`), copia **por un medio privado y seguro** (nunca por Git):
  1. `android/keystore.properties`
  2. El archivo keystore (`.jks` / `.keystore`) al que apunta `storeFile` dentro de `keystore.properties`.
- Antes de reinstalar en un celular nuevo, exporta un respaldo desde la app: **Más → Seguridad y respaldo → Respaldo cifrado**.

> No instales `app-debug.apk` sobre el teléfono con datos `release`: fallará con `INSTALL_FAILED_UPDATE_INCOMPATIBLE`.

## Comandos de verificación y compilación

### Web y pruebas unitarias (Angular / Vitest)
```bash
npm test
npm run build
npx cap sync android
```
Último resultado verificado: **11 suites / 35 pruebas Vitest aprobadas**.

### Android (PowerShell, dentro de `android/`)
```powershell
cd android
.\gradlew.bat testDebugUnitTest compileDebugAndroidTestKotlin assembleDebug
```
Último resultado verificado: **18 suites / 76 pruebas JUnit aprobadas** (`0` fallos) y `Migration1To2InstrumentedTest` compilada.

### APK release firmado e instalación sin borrar datos
```powershell
cd android
.\gradlew.bat assembleRelease
cd ..
adb install -r android\app\build\outputs\apk\release\app-release.apk
adb shell am start -n com.personalfinance.app/.MainActivity
```

*(En Windows, si `adb` no está en `PATH`, usa `"$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"`.)*

## Qué está implementado

- **Captura de muestras local (ofuscada):** en **Más → Bancos y notificaciones → Modo captura de muestras (local)**. Solo vive en memoria (máx. 20), oculta nombres, montos, teléfonos, referencias, correos, fechas y horas; omite OTP y no guarda ni envía nada.
- **Respaldo cifrado offline (SAF):** en **Más → Seguridad y respaldo → Respaldo cifrado**. Cifrado `PFBK01` (`PBKDF2WithHmacSHA256` 120.000 iteraciones + `AES-256-GCM` con AAD en cabecera). Restaura de forma atómica dentro de `runInTransaction`.
- **Salud de captura y batería:** indicador de última notificación recibida, alerta si lleva ≥7 días sin capturar y guía según fabricante (Samsung, Xiaomi, Huawei, OPPO, Android general) en **Más → Bancos y notificaciones**.
- **Fechas `America/Bogota` y deduplicación indexada:** helpers de fecha UTC-5 en `src/app/shared/utils/format.utils.ts` y consultas indexadas en `TransactionDao`, `TransactionSourceDao` y `PendingNotificationEventDao`.
- **Bandeja `/pending` dedicada:** `src/app/features/pending/pending.page.ts` accesible desde la campana de **Resumen** y desde **Más → Bandeja de pendientes**.
- **Prueba real de migración Room:** `android/app/src/androidTest/java/com/personalfinance/database/Migration1To2InstrumentedTest.kt` usando `MigrationTestHelper` contra `1.json` → `2.json`.

## Qué falta por hacer

1. **Validar formatos bancarios reales** (`NequiParser`, `NuParser`, `CajaSocialParser`, `CajaSocialSmsParser`):
   - Activar el **Modo captura de muestras (local)** en el celular.
   - Recibir/realizar movimientos cotidianos (entrada, salida, compra, rechazo).
   - Copiar las plantillas ofuscadas y usarlas para escribir reglas validadas con pruebas unitarias.
2. **Ejecutar `Migration1To2InstrumentedTest`** en un emulador Android o dispositivo de pruebas (sin app `release` instalada).
3. **Evaluar siguientes fases** listadas en [analisis-y-mejoras.md](./analisis-y-mejoras.md):
   - Bloqueo biométrico / PIN.
   - Ciclo de tarjeta de crédito (fecha de corte, pago, cuotas, intereses).
   - Presupuestos, metas y detección de suscripciones.
   - Actualización de `versionCode` y `README.md`.

## Prompt sugerido para retomar en el otro PC

> Lee `docs/continuar-en-otro-pc.md` y `docs/analisis-y-mejoras.md`. Estamos en la rama `develop` (último commit `7c67510`). Quiero continuar con: [describe aquí tu siguiente tarea o pega las plantillas ofuscadas de Nequi/Nu/Caja Social].
