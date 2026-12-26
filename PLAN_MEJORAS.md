# PLAN_MEJORAS.md — Plan Maestro de Mejoras v1.2 (Post-v1.1.0)

**Proyecto:** Personal Finance (`aplicacion-contable`) — Android local-first offline (Nequi, Nu, Banco Caja Social)  
**Fecha:** 2026-12-26  
**Rama base inspeccionada:** `feat/migration-test-and-docs` (con cambios en progreso sin commit sobre `814f862`)  
**Documento predecesor:** `PLAN_DESARROLLO.md` (v1.0.0 congelado) + auditorías y análisis en `AUDITORIA_FLUJO_DISENO_Y_NOTIFICACIONES.md` y `docs/*.md`

---

## 1. Propósito, alcance y reglas de integridad

Este documento consolida el **plan maestro de mejoras v1.2** para la aplicación **Personal Finance** a partir de la revisión integral del código fuente actual (Angular/Ionic + Capacitor + Kotlin/Room/SQLCipher), los pendientes heredados de auditorías y documentos previos, el trabajo en progreso sin commit (`v1.1.0` + OCR de comprobantes) y los cuatro requerimientos solicitados (`R1`–`R4`).

### Principios arquitectónicos invariables
- **Local-first y 100 % offline:** toda la lógica financiera y de persistencia reside en Android (`Room` + `SQLCipher 4.6.1` + `Android Keystore AES-256-GCM`), sin backend ni acceso directo a credenciales o APIs bancarias.
- **Integridad monetaria y horaria:** importes en centavos enteros `Long` / `number` (`COP` sin decimales flotantes) y zona horaria de negocio `America/Bogota` (`UTC-5` todo el año) sobre timestamps `UTC` epoch millis.
- **Regla estricta de esta entrega:** este documento **únicamente planifica y especifica** las mejoras. **No modifica ningún archivo de código fuente, pruebas, configuraciones ni documentos históricos existentes** (`src/**`, `android/**`, `package.json`, `PLAN_DESARROLLO.md`, `docs/**`).

### Línea base verificada del repositorio
- **Stack actual:** Angular `20.3.36`, Ionic `8.8.21`, TypeScript `~5.8.3`, Capacitor `7.6.11`, Chart.js `4.4.9`, Vitest `^3.2.7`; Kotlin `2.0.21`, Room `2.6.1` (esquema `v2`, 11 entidades en `FinanceDatabase.kt`), SQLCipher `4.6.1`, JDK `21`, `minSdk 26`, `targetSdk 35`, `com.google.mlkit:text-recognition:16.0.1` (en WIP `v1.1.0`).
- **Suite web Vitest (`npm test`):** **11 archivos de prueba / 35 pruebas aprobadas**, 0 fallos.
- **Suite Kotlin JUnit (`docs/continuar-en-otro-pc.md` + nuevas pruebas WIP):** 18 suites / 76 pruebas previas + `ReceiptTextParserTest.kt` y ampliación de `CajaSocialSmsParserTest.kt` en WIP (`v1.1.0`).
- **Cambios en progreso sin commit (`git status` actual en `feat/migration-test-and-docs`):**
  - `android/app/build.gradle`: `versionCode 2`, `versionName "1.1.0"`, `applicationIdSuffix ".debug"`, dependencia `com.google.mlkit:text-recognition:16.0.1`.
  - `android/app/src/main/AndroidManifest.xml` y `MainActivity.kt`: `intent-filter` `ACTION_SEND` (`image/*`) enrutado hacia `ReceiptOcrProcessor`.
  - `ReceiptOcrProcessor.kt`, `ReceiptTextParser.kt` y `ReceiptTextParserTest.kt`: OCR 100 % offline con ML Kit para enviar capturas de comprobantes hacia `/pending` (`reason = "RECEIPT_IMAGE_REVIEW"` o `"MISSING_AMOUNT"`).
  - `CajaSocialSmsParser.kt`, `CajaSocialSmsParserTest.kt` y `AutomationRepository.kt`: mejoras en parsing SMS e inserción de origen `"RECEIPT_IMAGE"`.
  - `src/app/features/pending/pending.page.ts`: etiqueta `"Comprobante en imagen"` y soporte parcial en `accountsForCompletingBank`.
  - `src/app/features/transactions/transactions.page.ts`: preservación de hora original en `America/Bogota` al editar movimientos (resuelve el bug residual `U06` de reemplazo a `17:00Z`).
  - `README.md`: actualizado a `v1.1.0`.

---

## 2. Resumen ejecutivo y Matriz de Trazabilidad Consolidada

La aplicación ya superó gran parte de los bloqueos iniciales de arquitectura, UI y seguridad offline (`c917887`..`814f862` + WIP `v1.1.0`), pero mantiene **brechas críticas de validación bancaria real** (`N02` y pruebas E2E en dispositivo físico), **pendientes funcionales P1/P2**, **deuda técnica de escalabilidad y seguridad** detectada en la revisión del código, y las nuevas iniciativas **R2** (rediseño de card y creación), **R3** (estudio de viabilidad API Key IA sin implementar) y **R4** (barra de ingresos para Declaración de Renta 2027 en Colombia).

### Matriz de Trazabilidad Consolidada

| Origen / ID | Ítem o hallazgo | Estado real (2026-12-26) | Evidencia / Ubicación en repo | Acción en este plan |
|---|---|---|---|---|
| `PLAN_DESARROLLO` Fase 1.3–1.5, 2, 3.1–3.5 | Arquitectura base Room/SQLCipher, `FinanceBridge`, motor financiero, deduplicación, clasificación, transferencias y módulos Angular | **Resuelto** | `FinanceDatabase.kt`, `FinancialCalculator.kt`, `FinanceBridgePlugin.kt`, `src/app/features/**` | Mantener invariantes y extender con R1/R2/R4 |
| `PLAN_DESARROLLO` Fase 1.2 / `AUDITORIA` `N02` / `docs/bank-integrations.md` | Formatos y reglas reales de `NequiParser`, `NuParser`, `CajaSocialParser` | **Pendiente** | `NequiParser.kt`, `NuParser.kt`, `CajaSocialParser.kt` (`validatedRules = emptyList()`, `PENDING_SAMPLES`) | **P0** (Hito 1) |
| `docs/caja-social-sms.md` | Paquetes SMS + flujo asistido SMS Banco Caja Social; falta lista blanca de remitentes reales y prueba E2E | **Parcial / Pendiente** | `CajaSocialSmsParser.kt` (`validatedSenders` vacío), WIP `CajaSocialSmsParserTest.kt` | **P0** (Hito 1) |
| `PLAN_DESARROLLO` Fase 3.6 / `docs/test-plan.md` | Importadores PDF (`NequiPdfImporter`, `NuPdfImporter`, `CajaSocialPdfImporter`) y `XlsxStatementImporter` | **Pendiente** | `BankStatementStubImporters.kt` (`supported = false`) | **P1** (Hito 3) |
| `AUDITORIA` `N01` | Paquetes oficiales verificados (`com.nequi.MobileApp`, `com.nu.production`, `com.bcs.retail`) | **Resuelto** | `AuthorizedBankRegistry.kt` (`DEFAULT_OFFICIAL_PACKAGES`) | Cerrado (trazabilidad) |
| `AUDITORIA` `N03` | Persistencia y bandeja de candidatos pendientes (`/pending`) | **Resuelto** | `PendingNotificationEventEntity.kt`, `MIGRATION_1_2`, `pending.page.ts` | Cerrado; completar ajustes WIP OCR (R1) |
| `AUDITORIA` `N04` | Resolución segura de cuenta sin asignar primera cuenta arbitrariamente | **Resuelto** | `AutomationRepository.kt` | Cerrado (trazabilidad) |
| `AUDITORIA` `N05` | Emisión de `transactionsChanged` en pendientes y reconexión controlada | **Resuelto** | `BankNotificationListenerService.kt`, `FinanceBridgePlugin.kt` | Cerrado; extender a reglas y bancos (R1) |
| `AUDITORIA` `U01`, `U02`, `U03`, `U04`, `U08` | Toggle único onboarding, retorno contextual/`BackNavigationService`, banner crear cuenta, confirmar anulación, badge/acceso `/pending` | **Resuelto** | `onboarding.page.ts`, `BackNavigationService.ts`, `transactions.page.ts`, `dashboard.page.ts` | Cerrado; añadir badge opcional en `TabsPage` |
| `AUDITORIA` `U05` | Feedback de carga/progreso y prevención de doble envío en `ImportsPage` / `ReconciliationPage` | **Pendiente** | `imports.page.ts`, `reconciliation.page.ts` | **P1** (Hito 3) |
| `AUDITORIA` `U06` | Categorías filtradas por tipo + preservación de hora `America/Bogota` al editar | **Resuelto (en WIP)** | `transactions.page.ts` (filtrado + fix hora Bogotá en WIP sin commit) | Cerrar commit WIP y centralizar helpers (Hito 1) |
| `AUDITORIA` `U07` / `docs/analisis-y-mejoras.md` | Gestión/edición/activación/eliminación de reglas de clasificación en `SettingsPage` + reactividad al crear desde movimientos | **Pendiente** | `settings.page.ts` (solo lectura), `FinanceBridgePlugin.kt:createClassificationRule` | **P1** (Hito 2) |
| `AUDITORIA` `U09` | Dashboard vacío con tarjetas en `$0` cuando `s.accounts.length === 0` sin CTA superior destacado | **Pendiente** | `dashboard.page.ts` (líneas 286–294) | **P1** (Hito 2) |
| `AUDITORIA` `D01`, `D03`, `D04`, `D06` | Grid KPI 2x2, teclado numérico + máscara COP, dropzone custom en importaciones, `SheetPickerModalComponent` | **Resuelto** | `dashboard.page.ts`, `imports.page.ts`, `sheet-picker-modal.component.ts` | Cerrado (trazabilidad) |
| `AUDITORIA` `D02`, `D05`, `D07` | Modo oscuro implementado (`D07` parcial); pendiente pulido de densidad en `AccountsPage` (360px), espaciados y capitalización `periodLabel()` | **Parcial / Pendiente** | `ThemeService`, `accounts.page.ts`, `format.utils.ts` | **P2** (Hito 3) |
| `docs/analisis-y-mejoras.md` + `continuar-en-otro-pc.md` | Respaldo cifrado `PFBK01`, salud de captura y guía de batería, captura de muestras ofuscadas, fechas `America/Bogota`, deduplicación indexada | **Resuelto (`7c67510`)** | `EncryptedBackupCrypto.kt`, `BackupDatabaseCodec.kt`, `CaptureHealthEvaluator.kt`, `SampleCaptureSession.kt`, `format.utils.ts`, `TransactionDao.kt` | Cerrado; mejorar manejo de passphrase SAF (R1) |
| `docs/analisis-y-mejoras.md` + `continuar-en-otro-pc.md` | Ejecución de `Migration1To2InstrumentedTest` (`MigrationTestHelper` 1→2) en emulador/dispositivo | **Pendiente** | `Migration1To2InstrumentedTest.kt` (compilada, pendiente de ejecución) | **P1** (Hito 1/4) |
| `docs/analisis-y-mejoras.md` | Conciliación guiada (sugerencia de faltantes/posibles duplicados para explicar `differenceMinor`) | **Pendiente** | `reconciliation.page.ts`, `AutomationRepository.kt` | **P1** (Hito 3) |
| `docs/test-plan.md` | Validación E2E en dispositivo físico (`RemoteInput`, `.db` sin clave, revocación, reinicio) y suite Playwright | **Pendiente** | Manual físico + Playwright sin configurar | **P0** (físico) / **P1** (Playwright) |
| `docs/analisis-y-mejoras.md` / `README.md` | Bloqueo biométrico/PIN, ciclo de tarjeta de crédito, presupuestos, metas y suscripciones | **Backlog futuro** | Fuera de alcance v1.0/v1.1 (requiere aprobación) | **Backlog Futuro** |
| **WIP `v1.1.0` (sin commit)** | OCR offline de comprobantes compartidos (`ACTION_SEND` `image/*` → ML Kit → `/pending`), ajuste `versionCode 2` / `1.1.0` | **En progreso sin commit** | `ReceiptOcrProcessor.kt`, `ReceiptTextParser.kt`, `MainActivity.kt`, `pending.page.ts`, `build.gradle` | **P0** (corregir huecos OCR y cerrar v1.1.0 en Hito 1) |
| **Nuevos hallazgos técnicos (R1)** | Reactividad bridge reglas/bancos, queries SQL + índice `MIGRATION_2_3`, passphrase SAF fuera de `call.data`, búsqueda con `reference`, huecos OCR (`MISSING_AMOUNT`, `RECEIPT_IMAGE`), helpers fecha Bogotá, `settings.page.spec.ts`, CRUD categorías custom, versión `package.json` | **Pendiente (nuevo)** | Ver §3.2 | **P0/P1/P2** (Hitos 1–3) |
| **R2 (UI/UX)** | Eliminación de `.networth-card` en `DashboardPage` + mejora ergonómica y accesible de creación (Cuenta, Movimiento, Categoría) | **Pendiente (planificado)** | `dashboard.page.ts`, `accounts.page.ts`, `transactions.page.ts`, `categories.page.ts` | **P1** (Hito 2) |
| **R3 (Viabilidad IA)** | Estudio de viabilidad API Key para agentes de IA (solo consultas sobre la app y cómo hacer movimientos) | **Solo propuesta (sin implementar)** | Ver §5 | Sin código en el repo |
| **R4 (Renta 2027 Colombia)** | Barra consolidada de ingresos anuales (todas las cuentas, transacciones confirmadas `INCOME` + `CREDIT`) con soporte legal | **Pendiente (planificado)** | `FinancialCalculator.kt`, `RoomFinanceRepository.kt`, `FinanceBridgePlugin.kt`, `finance-bridge.plugin.ts`, `dashboard.page.ts` | **P1** (Hito 2) |

---

## 3. R1 — Backlog Técnico y Funcional Priorizado

### 3.1. Pendientes heredados abiertos (`P0`, `P1`, `P2` y `Backlog Futuro`)

#### Prioridad P0 — Bloqueantes de captura real, cierre WIP `v1.1.0` y verificación en dispositivo
1. **Validación de formatos bancarios reales (`N02`, `docs/bank-integrations.md`, `docs/caja-social-sms.md`):**
   - Activar en el dispositivo real el **Modo captura de muestras (local)** (`SampleCaptureSession.kt`), capturar plantillas ofuscadas de **Nequi**, **Nu** y **Banco Caja Social** (ingresos/abonos, envíos/compras, retiros, pagos de servicios/tarjeta, rendimientos, comisiones, devoluciones y rechazos), y registrar los remitentes SMS reales de Banco Caja Social (`EXTRA_TITLE`).
   - Poblar `tests/fixtures/notifications/` con fixtures anonimizadas, implementar reglas deterministas en `NequiParser.kt`, `NuParser.kt`, `CajaSocialParser.kt` y `validatedSenders` en `CajaSocialSmsParser.kt` con pruebas JUnit dedicadas antes de habilitar `validationStatus = "VERIFIED"`.
2. **Validación E2E en dispositivo físico (`docs/test-plan.md`, `docs/caja-social-sms.md`):**
   - Probar en vivo `RemoteInput` y acciones **Aceptar y registrar / Editar / Descartar** desde pantalla bloqueada.
   - Comprobar apertura del archivo `.db` sin clave SQLCipher (debe fallar/permanecer cifrado), revocación de permisos de notificación, exclusión de batería y reconexión del `NotificationListenerService` tras reinicio/desbloqueo.
3. **Cierre y consolidación del WIP `v1.1.0` (OCR ML Kit + fix hora Bogotá):**
   - Resolver los dos huecos detectados en el WIP (ver §3.2 ítems 5 y 6), completar pruebas unitarias/integración de `ReceiptOcrProcessor`, alinear `package.json` (`1.1.0`) y actualizar `docs/architecture.md` / `docs/security.md` con la política de OCR offline y `bankCode` externos (`BANCOLOMBIA`, `DAVIPLATA`, `OTHER`, etc.) en `/pending`.

#### Prioridad P1 — Funcionalidad central, usabilidad y calidad automatizada
4. **Edición y gestión de reglas de clasificación (`AUDITORIA` U07, `docs/analisis-y-mejoras.md`):**
   - Permitir en `SettingsPage` editar patrón, tipo de coincidencia (`EXACT`/`CONTAINS`/`REGEX`), categoría y prioridad; activar/desactivar (`enabled`) y eliminar reglas (hoy solo se listan en modo lectura y sin nombres reactivos completos al crearlas desde `TransactionsPage`).
5. **Estado inicial guiado en Dashboard vacío (`AUDITORIA` U09):**
   - En `src/app/features/dashboard/dashboard.page.ts` (líneas **286–294**), actualmente cuando `s.accounts.length === 0` se siguen renderizando el hero, los 4 KPIs, `.networth-card` y los gráficos en `$0` antes del estado vacío final `"Sin cuentas creadas"`. Reemplazar o anteponer una tarjeta de bienvenida con CTA directo a **Crear primera cuenta** (`/tabs/accounts`) y **Configurar captura automática** (`/onboarding`).
6. **Importadores de extractos PDF y XLSX (`PLAN_DESARROLLO` Fase 3.6, `BankStatementStubImporters.kt`):**
   - Implementar `NequiPdfImporter`, `NuPdfImporter`, `CajaSocialPdfImporter` y `XlsxStatementImporter` (actualmente stubs con `supported = false`) una vez el usuario aporte extractos reales anonimizados de cada entidad.
7. **Conciliación bancaria guiada (`docs/analisis-y-mejoras.md`):**
   - Ampliar `previewReconciliation` en `AutomationRepository.kt` y `ReconciliationPage` para listar transacciones `PENDING` de la cuenta, posibles duplicados recientes o movimientos sin conciliar que expliquen `differenceMinor` antes de ofrecer un `ADJUSTMENT`.
8. **Feedback de carga, validación de tamaño y prevención de doble envío (`AUDITORIA` U05):**
   - Incorporar indicadores de progreso visibles (`ion-spinner` / `ion-progress-bar`) y deshabilitación consistente de botones durante análisis/confirmación de archivos en `ImportsPage` y cálculo/confirmación en `ReconciliationPage`, con mensajes claros cuando el archivo supere el límite o el formato no sea compatible.
9. **Ejecución de `Migration1To2InstrumentedTest` y pruebas E2E Playwright (`docs/continuar-en-otro-pc.md`, `docs/test-plan.md`):**
   - Ejecutar `Migration1To2InstrumentedTest` en un emulador Android / dispositivo de pruebas (sin la APK `release` instalada) y extenderla a `Migration2To3InstrumentedTest` cuando se agregue el índice de R1/R4.
   - Configurar Playwright en el entorno web para cubrir los flujos críticos end-to-end contra `FinanceBridgeWeb`.

#### Prioridad P2 — Pulido visual y consistencia menor
10. **Pulido visual residual (`AUDITORIA` D02, D05, D07):**
    - Mejorar la densidad de filas en `AccountsPage` (saldo + botón de menú en viewports `360px`), unificar espaciados/radios entre tarjetas agrupadas y revisar la capitalización uniforme de meses en `periodLabel()` (`format.utils.ts`).

#### Backlog Futuro (fuera de alcance v1.2 — sujeto a aprobación explícita)
11. **Evoluciones mayores (`README.md`, `docs/analisis-y-mejoras.md`):**
    - Bloqueo biométrico o PIN de acceso a la app (sin interferir con la captura en segundo plano).
    - Ciclo completo de tarjeta de crédito (fecha de corte, fecha límite de pago, compras a cuotas e intereses).
    - Presupuestos por categoría, metas de ahorro y detección automática de suscripciones recurrentes.

---

### 3.2. Nuevos hallazgos técnicos detectados en la revisión del código

| ID | Área | Archivo(s) y símbolo(s) exactos | Hallazgo técnico concreto | Mejora planificada | Prioridad |
|---|---|---|---|---|---|
| **T01** | Reactividad Bridge | `FinanceBridgePlugin.kt`: `createClassificationRule` (línea **704**), `setEnabledBanks` (línea **482**), `setCajaSocialSmsConfig` | `createClassificationRule` invoca `runDb(call)` **sin** `notifyChanged = true`, por lo que `SettingsPage` no refresca la lista cuando `TransactionsPage` crea una regla. Tampoco se emite evento de estado al modificar bancos/SMS habilitados. | Activar `notifyChanged = true` en `createClassificationRule` (y en futuras mutaciones CRUD de reglas), además de notificar cambios en configuración de bancos/SMS. | **P1** |
| **T02** | Escalabilidad SQL e índices | `RoomFinanceRepository.kt` (`getAccounts`, `getTransactions`, `getDashboard`), `TransactionDao.kt`, `TransactionEntity.kt` (líneas **22–26**) | `getAccounts()`, `getTransactions()` y `getDashboard()` cargan `transactionDao().getAll()` completo y filtran en memoria. `TransactionEntity` solo indexa `(account_id, transaction_at)`, `type` y `category_id`; no tiene índice sobre `status` ni `(status, transaction_at)`. | En `MIGRATION_2_3`, añadir índice `idx_transactions_status_date` sobre `(status, transaction_at)` (y/o `(status, type, direction, transaction_at)` para R4); migrar filtros, agregados y paginación a `@Query` SQL. | **P1** |
| **T03** | Seguridad en respaldo SAF | `FinanceBridgePlugin.kt`: `exportEncryptedBackup` (línea **362**), `onExportBackupFilePicked` (línea **377**), `importEncryptedBackup` (línea **412**), `onImportBackupFilePicked` (línea **424**) | La passphrase se conserva temporalmente dentro de `call.data` (`JSObject`) mientras se abre el selector SAF del sistema. | Guardar temporalmente la passphrase en un `CharArray` en memoria indexado por token de solicitud (fuera de `PluginCall.data`) y limpiarla con `\u0000` en `finally` y en `handleOnDestroy()`. | **P1** |
| **T04** | Paridad de búsqueda | `RoomFinanceRepository.kt` (`getTransactions`, líneas **156–159**), `finance-bridge.plugin.ts` (`FinanceBridgeWeb.getTransactions`, línea **496**) | El filtro `search` solo compara contra `description` e ignora el campo `reference`. | Incluir coincidencia case-insensitive sobre `reference` además de `description` en Kotlin y en `FinanceBridgeWeb`. | **P2** |
| **T05** | WIP OCR: filtro de cuentas con `MISSING_AMOUNT` | `src/app/features/pending/pending.page.ts` (`accountsForCompletingBank`, línea **580**), `ReceiptTextParser.kt` (línea **58**), `AutomationRepository.kt` (líneas **514–515**) | `ReceiptTextParser.parse()` asigna `reason = "MISSING_AMOUNT"` cuando el OCR no detecta monto. `AutomationRepository` ya reconoce `sourceIdentifier.startsWith("receipt:")`, pero `PendingPage.accountsForCompletingBank()` solo verifica `ev.reason === 'RECEIPT_IMAGE_REVIEW' \|\| ev.bankCode === 'OTHER'`, restringiendo erróneamente el selector de cuentas si el OCR identificó un banco externo (ej. `BANCOLOMBIA`) y faltó el monto. | Actualizar `accountsForCompletingBank()` para incluir `ev.sourceIdentifier.startsWith('receipt:')` (además de `RECEIPT_IMAGE_REVIEW` y `bankCode === 'OTHER'`). | **P0** |
| **T06** | WIP OCR: etiqueta de origen `RECEIPT_IMAGE` | `src/app/shared/utils/format.utils.ts` (`sourceTypeLabel`, líneas **139–165**), `AutomationRepository.kt` (líneas **618–619**) | `AutomationRepository` persiste `sourceType = "RECEIPT_IMAGE"`, pero `sourceTypeLabel()` no contempla `'RECEIPT_IMAGE'` y muestra el texto técnico crudo en la UI de detalle. | Añadir `case 'RECEIPT_IMAGE': return 'Comprobante en imagen';` en `sourceTypeLabel()` y cubrirlo en `format.utils.spec.ts`. | **P0** |
| **T07** | WIP OCR: política de `bankCode` externo y alineación de versión | `ReceiptOcrProcessor.kt`, `ReceiptTextParser.kt`, `package.json` (`1.0.0`), `android/app/build.gradle` (`1.1.0`), `docs/architecture.md` | `ReceiptTextParser` puede emitir códigos como `BANCOLOMBIA`, `DAVIPLATA` o `OTHER` que no existen en la tabla `banks`. Además, `package.json` sigue en `"version": "1.0.0"` mientras `build.gradle` y `README.md` están en `1.1.0`. | Documentar formalmente en `docs/` la política de bancos emisores externos en `/pending`, añadir pruebas de integración para `ReceiptOcrProcessor` y sincronizar la versión del proyecto (`1.1.0` / `1.2.0`) en `package.json`. | **P1** |
| **T08** | Centralización de fechas Bogotá | `format.utils.ts`, `accounts.page.ts` (`saveAccount`), `transactions.page.ts` (`filterFromDate`, `saveTransaction`) | Se construyen manualmente sufijos `T05:00:00.000Z` / `-05:00` en distintos componentes. | Centralizar `bogotaStartOfDayUtc(dateStr)`, `bogotaEndOfDayUtc(dateStr)` y `taxYearBoundsUtc(year)` en `src/app/shared/utils/format.utils.ts` con pruebas unitarias en bordes `23:59 -05:00`. | **P2** |
| **T09** | Cobertura de pruebas y CRUD | `src/app/features/settings/` (sin `settings.page.spec.ts`), `categories.page.ts`, `tabs.page.ts` | `SettingsPage` carece de pruebas unitarias Vitest; `CategoriesPage` no permite eliminar/archivar categorías personalizadas sin movimientos; `TabsPage` no muestra badge con el conteo abierto de `/pending` en la pestaña `Más`. | Crear `settings.page.spec.ts`, habilitar eliminación segura de categorías personalizadas sin transacciones asociadas y evaluar badge discreto en la pestaña `Más`. | **P2** |

---

## 4. R2 — Planificación de Cambios de Interfaz (Card y Botones de Creación)

### 4.1. Eliminación de la tarjeta (card) de Activos, Pasivos y Patrimonio

- **Ubicación exacta a remover en la UI:**
  - **Template HTML:** `src/app/features/dashboard/dashboard.page.ts`, líneas **219–235** (`<!-- Block 2: Consolidated 3-column summary card -->`, contenedor `<div class="networth-card">` en línea **220** con columnas *Activos*, *Pasivos* y *Patrimonio*).
  - **Estilos CSS:** `src/app/features/dashboard/dashboard.page.ts`, líneas **477–505** (`.networth-card`, `.nw-col`, `.nw-divider`, `.nw-value`).
- **Dependencias de datos y pruebas actuales:**
  - La tarjeta consume `DashboardSummary.assetsMinor`, `liabilitiesMinor` y `netWorthMinor` (`src/app/core/models/finance.models.ts`, líneas **294–296**), calculados en `FinancialCalculator.computeDashboard` (`FinancialCalculator.kt`, líneas **121–123**), expuestos por `FinanceBridgePlugin.getDashboard` (`FinanceBridgePlugin.kt`, líneas **953–955**) y replicados en `FinanceBridgeWeb.getDashboard` (`finance-bridge.plugin.ts`, líneas **651–653**).
  - Pruebas existentes que validan estos campos: `src/app/features/dashboard/dashboard.page.spec.ts` (línea **67**: `expect(s.netWorthMinor).toBe(115_000_000)`) y `FinancialCalculatorTest.kt` (línea **99**: `assertEquals(50_000_000L, dash.netWorthMinor)`).
- **Estrategia de implementación sin ruptura:**
  1. Eliminar **únicamente de la capa visual** de `DashboardPage` el bloque `.networth-card` y sus reglas CSS asociadas. Esto suprime la redundancia frente al hero `Dinero disponible registrado` y el KPI `Deuda de tarjetas`, liberando espacio vertical en el dashboard (crítico además para alojar la barra R4) y evitando saturación de tres columnas en `360px`.
  2. **Conservar intactos** los campos `assetsMinor`, `liabilitiesMinor` y `netWorthMinor` en el modelo (`DashboardData` / `DashboardSummary`), en `FinancialCalculator.kt`, en `FinanceBridgePlugin.kt` y en `FinanceBridgeWeb` para mantener 100 % de compatibilidad hacia atrás con el contrato nativo y las pruebas unitarias existentes.
  3. Añadir en `dashboard.page.spec.ts` una prueba DOM explícita (`fixture.detectChanges()`) que verifique `expect(fixture.nativeElement.querySelector('.networth-card')).toBeNull()`.

### 4.2. Mejora de botones y flujos de creación (Cuenta, Movimiento y Categoría)

| Flujo | Ubicación actual exacta | Fricciones detectadas | Rediseño y mejoras planificadas |
|---|---|---|---|
| **Crear nueva cuenta** | `src/app/features/accounts/accounts.page.ts`: líneas **85–96** (`ion-button.new-pill-btn`, texto `"Nueva"`, `data-testid="add-account-btn"` en línea **92**); línea **127** (`app-empty-state` `"Crear primera cuenta"`). Enlaces desde `TransactionsPage` (líneas **387–393**) y `OnboardingPage` (línea **218**). | Botón compacto en cabecera derecha (`min-height: 34px`), incómodo para uso a una mano; texto genérico `"Nueva"` sin `aria-label` descriptivo; el saldo inicial arranca con `'0'` obligando a borrar antes de escribir; falta ayuda breve sobre *Fecha de corte*. | 1) Añadir **FAB inferior derecho** (`ion-fab` + `ion-fab-button` >= `56x56px`, `aria-label="Crear nueva cuenta"`) o botón primario persistente >= `44px`, agregando `padding-bottom: 88px` a `.page-wrap` para no tapar la última cuenta; conservar `data-testid="add-account-btn"` (sin duplicar `data-testid` en el DOM).<br>2) En el modal: añadir texto de ayuda en *Fecha de corte* (ej. *"Solo los movimientos desde esta fecha ajustan tu saldo"*), limpiar `'0'` inicial al enfocar o usar placeholder `'0'`, y mejorar la selección visual de banco y tipo de producto. |
| **Crear movimiento** | `src/app/features/transactions/transactions.page.ts`: líneas **139–149** (`ion-button.new-pill-btn`, texto `"Nuevo"`, `data-testid="add-tx-btn"` en línea **145**, contiguo al botón de filtros); línea **233** (`app-empty-state` `"Registrar movimiento"`). | Es la acción más frecuente de la app pero está junto al botón de filtros en la esquina superior derecha (riesgo de toque accidental y mal alcance con pulgar); sin `aria-label`; no hay acceso directo desde `Resumen` (`DashboardPage`); en el modal (líneas **402–414**) *Tipo* y *Dirección* requieren dos `ion-select` separados. | 1) Incorporar **FAB principal** (`ion-fab-button`, >= `56x56px`, `aria-label="Crear nuevo movimiento"`, manteniendo `data-testid="add-tx-btn"`) en `TransactionsPage` para separarlo del botón de filtros y facilitar registro con una mano; añadir acceso rápido contextual desde `DashboardPage` cuando exista al menos 1 cuenta activa.<br>2) En el modal: reemplazar/complementar el `ion-select` de *Tipo* por **chips/segmento rápido** (`Gasto`, `Ingreso`, `Transferencia`, `Devolución`, `Ajuste`) que sincronicen automáticamente la dirección por defecto y reduzcan toques; permitir crear una categoría rápida sin abandonar el movimiento en curso. |
| **Crear categoría** | `src/app/features/categories/categories.page.ts`: líneas **117–128** (`ion-button.new-pill-btn`, texto `"Nueva"`, `data-testid="add-category-btn"` en línea **124**); línea **151** (`app-empty-state` `"Nueva categoría"`). | Botón superior pequeño sin `aria-label` (`"Crear nueva categoría"`); el texto `"Nueva"` no aclara si creará categoría de *Gasto* o *Ingreso* según la pestaña activa; no existe creación rápida desde los pickers de `TransactionsPage` o `PendingPage`. | 1) Incorporar **FAB accesible** (`ion-fab-button`, >= `56x56px`) o botón primario >= `44px` con `aria-label="Crear nueva categoría"` y etiqueta contextual explícita (*"Nueva categoría de gasto"* / *"Nueva categoría de ingreso"* en cabecera o badge de tipo dentro del modal), conservando `data-testid="add-category-btn"`.<br>2) Añadir acción rápida `"Crear categoría"` al final de `SheetPickerModal` al seleccionar categoría en `TransactionsPage` y `PendingPage`. |

**Criterios transversales de diseño e interfaz para R2:**
- Respetar los tokens de `src/theme/variables.scss` en modo claro y modo oscuro (`.ion-palette-dark`).
- Garantizar áreas táctiles mínimas de `44x44px` (botones) y `56x56px` (FABs), contraste AA, `aria-label` completos para TalkBack y conservación estricta de `data-testid` para pruebas automatizadas.
- Validar layout sin solapamiento del FAB sobre listas ni desbordes horizontales en viewports `360px` y `412px`.

---

## 5. R3 — Propuesta de Viabilidad: API Key para Agentes de IA (SOLO Propuesta — Sin Implementar)

> **Nota de alcance explícita:** Esta sección constituye **únicamente un estudio de viabilidad técnica, de seguridad, privacidad y costos**. **NO se implementa ni modifica código fuente alguno** en el repositorio ni altera el funcionamiento 100 % local-first/offline de la aplicación Android.

### 5.1. Premisa arquitectónica y objetivo
Hoy `Personal Finance` opera completamente offline en el dispositivo (`SQLCipher` + `Android Keystore`) sin servidor remoto. El objetivo evaluado es permitir que un agente de IA externo autorizado mediante **API Key** pueda responder consultas **exclusivamente** sobre el funcionamiento de la aplicación y cómo operar sus flujos (por ejemplo, cómo registrar un movimiento o conciliar una cuenta), sin acceso a datos personales ni capacidad de salirse de ese dominio.

### 5.2. Parámetros estrictos de alcance (Allowlist vs. Denylist)

- **Permitido (`Allowlist` estricta):**
  1. **Consultar sobre la aplicación:** arquitectura offline, bancos compatibles (`Nequi`, `Nu`, `Banco Caja Social`), permisos de Android (`NotificationListenerService`, `POST_NOTIFICATIONS`, exclusión de batería), significado de indicadores (`Saldo registrado`, `Flujo neto`, `Deuda de tarjetas`, barra Renta 2027), estados de movimientos (`PENDING`, `CONFIRMED`, `REVERSED`, `REJECTED`), origen de eventos (`SMS_ASSISTED`, `RECEIPT_IMAGE`, `NOTIFICATION_ASSISTED`, `IMPORT_CSV`), y formato de respaldo cifrado (`PFBK01`).
  2. **Explicar cómo hacer movimientos y usar flujos:** pasos exactos para crear cuentas, registrar/editar/anular movimientos manuales, usar categorías y reglas de clasificación, revisar `/pending`, compartir comprobantes por OCR, vincular transferencias propias sin doble conteo, importar extractos y realizar conciliaciones.
  3. **Diagnóstico funcional documentado:** explicar por qué un evento cae en `/pending` (`UNVALIDATED_FORMAT`, `MISSING_AMOUNT`, `SMS_CONFIRMATION_REQUIRED`, `RECEIPT_IMAGE_REVIEW`, cuenta ambigua) sin inspeccionar registros reales del usuario.
- **Prohibido (`Denylist` / Frontera infranqueable):**
  1. **Cero acceso a datos financieros del usuario:** prohibido leer o escribir cuentas, saldos, transacciones, descripciones bancarias, reglas privadas, backups `.pfbackup` o claves de Android Keystore.
  2. **Cero temas fuera de la app:** prohibido responder conversación general, programación ajena al producto, noticias, asesoría tributaria o financiera personalizada sobre casos reales del usuario.
  3. **Cero ejecución automática:** un agente externo nunca puede crear, editar ni confirmar movimientos en el teléfono del usuario.

### 5.3. Comparativa de opciones arquitectónicas

| Opción | Descripción | Seguridad y Privacidad | Impacto en APK offline | Veredicto |
|---|---|---|---|---|
| **Opción A (Recomendada): Gateway / API Stateless Documental Desacoplado** | Microservicio externo independiente (REST OpenAPI / MCP Read-Only) alimentado **solo** por documentación curada y esquemas públicos del producto (`docs/*.md`, catálogo de flujos, FAQ y reglas documentadas). Totalmente desconectado del dispositivo Android. | **Máxima:** imposibilidad física de exfiltrar SQLCipher, `.pfbackup` o movimientos reales porque el servidor no tiene acceso al teléfono. | **Cero:** el APK sigue 100 % offline, sin permisos de `INTERNET` adicionales ni superficie de ataque en Android. | **Viable (Recomendada si se aprueba en fase futura)** |
| **Opción B: Bridge Localhost / MCP en el teléfono (`127.0.0.1`)** | Servicio local dentro de la app Android exponiendo endpoints HTTP/MCP con token efímero en loopback. | **Riesgo alto:** riesgo de abuso por otras apps instaladas, complejidad de ciclo de vida Android/batería y riesgo de que un agente local reenvíe datos financieros privados a un LLM en la nube. | Alto: rompe aislamiento, complica seguridad del APK y aumenta consumo en segundo plano. | **No recomendada** |
| **Opción C: Nube sincronizada con acceso de agentes a movimientos** | Subir historial financiero del usuario a un backend para que agentes consulten saldos/movimientos por API key. | **Crítico:** rompe el principio local-first offline, multiplica superficie regulatoria (Ley 1581/2012 habeas data) y riesgo de brecha financiera. | Total: reestructura por completo el producto. | **Descartada** |

### 5.4. Controles técnicos y de seguridad requeridos (si se aprobara la Opción A)
1. **Esquema de API Key y autenticación:**
   - Emisión de claves con prefijo identificable (`pf_doc_live_...`), almacenadas en servidor únicamente como hash criptográfico (`SHA-256` con salt o `Argon2id`), nunca en texto plano ni en repositorios Git.
   - **Scopes mínimos:** exclusivamente `app:docs:read` y `app:workflows:explain`. Sin scopes de lectura/escritura de usuario. Soporte de expiración, rotación y revocación inmediata.
2. **Guardrails de dominio (`Topic Gate`) y contrato determinista:**
   - Clasificador de intención previo (`Topic Gate`) que valide si la consulta pertenece a los flujos/reglas de `Personal Finance`. Ante cualquier solicitud ajena, intento de *prompt injection* o petición de datos privados, retornar rechazo determinista `403 / OUT_OF_SCOPE`.
   - Endpoints estructurados priorizados sobre texto libre: `GET /v1/app/capabilities`, `GET /v1/app/workflows/{flowId}`, `POST /v1/app/ask` (RAG acotado únicamente al corpus versionado del repositorio y citas a guías oficiales de la app).
3. **Rate limiting, auditoría y privacidad:**
   - Cuotas estrictas por API key (ej. `30 req/min`, `1.000 req/día`, límite de tokens por respuesta) y trazas de auditoría sin PII ni fragmentos financieros.

### 5.5. Estimación de costos y veredicto Go/No-Go
- **Costo actual del proyecto:** `$0 USD/mes`.
- **Costo estimado Opción A:**
  - *Desarrollo inicial:* ~20–35 horas (ingesta documental curada, endpoints OpenAPI/MCP, emisión/hash de API keys, topic gate, pruebas de rechazo `OUT_OF_SCOPE`).
  - *Operación mensual:* `~$0–$20 USD/mes` en infraestructura serverless + consumo acotado de embeddings/LLM (o `$0` si el catálogo de endpoints es 100 % determinista para consumo por el propio LLM del agente cliente vía MCP/OpenAPI).
- **Veredicto Go / No-Go:**
  - **Viable (Go condicional)** únicamente bajo la **Opción A** (servicio documental externo desacoplado) en una fase posterior si existe necesidad real de conectar asistentes externos/documentación interactiva.
  - **No-Go definitivo** para cualquier integración que toque la base SQLCipher local o exija conexión de red desde el dispositivo para operar la contabilidad personal.

---

## 6. R4 — Especificación Funcional, Contable y Legal: Barra de Ingresos para Declaración de Renta 2027 (Colombia)

### 6.1. Precisión jurídica y calendario tributario en Colombia

En Colombia, la declaración del impuesto sobre la renta de personas naturales se presenta por **año gravable vencido**:
- La **Declaración de Renta que se presenta en el año calendario 2027** evalúa los ingresos y hechos económicos ocurridos durante el **Año Gravable 2026** (del `1 de enero de 2026` al `31 de diciembre de 2026`, hora `America/Bogota`).
- La Unidad de Valor Tributario (**UVT**) aplicable al Año Gravable 2026 (Declaración 2027) es la **UVT 2026 oficial = `$52.374 COP`**, fijada por la **DIAN** mediante la **Resolución 000238 del 15 de diciembre de 2025** (reajuste del `5,17 %` conforme a la variación del IPC para ingresos medios oct 2024 – oct 2025, Art. 868 E.T.).
- El tope legal de **1.400 UVT de ingresos brutos** (Arts. 592 y 593 del Estatuto Tributario) para el **Año Gravable 2026 (Declaración 2027)** es exactamente:
  - `1.400 × $52.374 COP = $73.323.600 COP` (`7_332_360_000L` centavos en la representación `Long` de la app; nota: algunas publicaciones divulgativas redondean visualmente a `$73.324.000`, pero la app debe utilizar el valor legal exacto `$73.323.600 COP` e informar la fórmula `1.400 UVT × $52.374`).
- **Proyección oficial para Año Gravable 2027 (Declaración a presentar en 2028):**
  - El **25 de noviembre de 2026**, la DIAN publicó el **Proyecto de Resolución** que propone la **UVT 2027 = `$55.673 COP`** (incremento proyectado de `6,30 %` según IPC clase media oct 2025 – oct 2026), lo cual arroja un tope proyectado de `1.400 × $55.673 = $77.942.200 COP` (`7_794_220_000L` centavos), pendiente de resolución definitiva en diciembre de 2026.
  - Por claridad contable, la barra R4 debe mostrar explícitamente el **año gravable medido**: por defecto **Renta 2027 (Año gravable 2026 — tope oficial $73.323.600)**, y permitir opcionalmente en el futuro un selector de año gravable (`2026` oficial / `2027` proyectado hasta que se publique la resolución definitiva DIAN).

### 6.2. Fuentes legales verificadas (Colombia)

1. **Estatuto Tributario Nacional — Artículos 592, 593, 594-3 y 868** (topes de no obligados a declarar renta: ingresos brutos `< 1.400 UVT`, patrimonio bruto `<= 4.500 UVT`, consumos con tarjeta de crédito `<= 1.400 UVT`, compras y consumos `<= 1.400 UVT`, consignaciones bancarias/depósitos/inversiones `<= 1.400 UVT`, no responsable de IVA):
   - Secretaría del Senado de Colombia (Parte PR024, Arts. 574–600 incluyendo Arts. 592, 593 y 594-3): `http://www.secretariasenado.gov.co/senado/basedoc/estatuto_tributario_pr024.html`
   - DIAN — Compilación oficial del Estatuto Tributario: `https://www.dian.gov.co/impuestos/factura-electronica/documentacion/Paginas/estatuto-tributario.aspx`
2. **Ley 2277 de 2022** (Reforma Tributaria — mantiene los umbrales de obligación formal de 1.400 UVT / 4.500 UVT de los Arts. 592, 593 y 594-3 E.T., exige declarar a responsables de IVA y ajusta depuración de renta de personas naturales):
   - Función Pública — Gestor Normativo: `https://www.funcionpublica.gov.co/eva/gestornormativo/norma.php?i=199883`
3. **DIAN — Resolución 000238 del 15 de diciembre de 2025 (UVT 2026 oficial = `$52.374 COP`)**:
   - Documento oficial PDF DIAN: `https://www.dian.gov.co/normatividad/Normatividad/Resoluci%C3%B3n%20000238%20de%2015-12-2025.pdf`
   - Comunicado oficial DIAN No. 128 de 2025: `https://www.dian.gov.co/Prensa/Paginas/NG-Comunicado-de-Prensa-128-2025.aspx`
   - Referencia técnica de UVT 2026 y cálculo de topes: `https://blog.alegra.com/colombia/valor-de-la-uvt-2026/`
4. **DIAN — Proyecto de Resolución del 25 de noviembre de 2026 (UVT 2027 proyectada = `$55.673 COP`, IPC `6,30 %`)**:
   - Comunicado oficial DIAN (25-11-2026): `https://www.dian.gov.co/Prensa/Paginas/NN-Proyecto-de-Resolucion-25-11-2026.aspx`
   - PDF Proyecto de Resolución DIAN: `https://www.dian.gov.co/normatividad/Proyectosnormas/Proyecto-Resolucion-000000-de-25-11-2026.pdf`

### 6.3. Reglas contables exactas sobre el modelo de datos de la app

Tomando como base `AccountEntity.kt`, `TransactionEntity.kt`, `FinancialCalculator.kt` y `RoomFinanceRepository.kt`:

1. **Universo de cuentas:** Se reúnen los ingresos de **todas las cuentas** registradas en la base (`NEQUI`, `NU`, `CAJA_SOCIAL`, tipos `SAVINGS`, `DEPOSIT`, `CREDIT_CARD`), **incluyendo cuentas archivadas (`status = 'ARCHIVED'`)** que hayan recibido ingresos en el año gravable evaluado (archivar o cerrar una cuenta durante el año no elimina los ingresos percibidos para efectos tributarios).
2. **Rango temporal exacto (`America/Bogota`, `UTC-5`):**
   - Inicio del año gravable `Y`: `Date.UTC(Y, 0, 1, 5, 0, 0, 0)` → `Y-01-01 00:00:00.000 -05:00`.
   - Fin del año gravable `Y`: `Date.UTC(Y + 1, 0, 1, 4, 59, 59, 999)` → `Y-12-31 23:59:59.999 -05:00`.
   - **No filtrar por `account.cutoff_date`**: la fecha de corte controla únicamente el cálculo de saldo acumulado (`FinancialCalculator.computeAccountBalanceMinor`), no el consolidado anual de ingresos cuando existan extractos importados previos al corte de saldo.
3. **Criterio estricto de inclusión (aritmética entera en centavos `Long`):**
   - `transactions.status = 'CONFIRMED'`
   - `transactions.type = 'INCOME'`
   - `transactions.direction = 'CREDIT'`
   - `transactions.currency = 'COP'`
   - **Diferencia crítica respecto a `computeDashboard`:** Actualmente `FinancialCalculator.computeDashboard` (`FinancialCalculator.kt`, líneas **86–88**) filtra `it.type == TransactionType.INCOME` sin validar `it.direction == TransactionDirection.CREDIT`. Para evitar que un registro manual inconsistente (`INCOME` con `DEBIT`) altere el cálculo tributario, la función fiscal R4 debe exigir explícitamente ambos (`INCOME` **y** `CREDIT`).
4. **Exclusiones obligatorias (prevención de doble conteo e inflación artificial):**
   - `TRANSFER` (traslados entre cuentas propias y pagos de tarjeta desde cuentas propias).
   - `ADJUSTMENT` (ajustes de conciliación).
   - `REFUND` (devoluciones/reembolsos de compras, que reducen gasto neto pero no constituyen ingreso bruto).
   - Movimientos en estado `PENDING`, `REVERSED` (anulados) o `REJECTED`.
   - Candidatos en `pending_notification_events` sin confirmar.
5. **Distinción entre ingresos brutos y consignaciones (Art. 594-3 lit. c E.T.):**
   - En Colombia, superar **1.400 UVT** en **consignaciones bancarias, depósitos o inversiones financieras** también obliga a declarar renta aunque no todo depósito sea ingreso gravable (por ejemplo, préstamos recibidos o traslados de terceros). La barra planificada mide **Ingresos confirmados (`INCOME` + `CREDIT`)**, y debe acompañarse de un **disclaimer legal claro** que advierta sobre los demás topes independientes del Estatuto Tributario.

### 6.4. Contrato técnico completo (Kotlin → Bridge → FinanceBridgeWeb → Angular)

#### Capa Kotlin (`domain`, `database`, `repositories`, `bridge`)
1. **Índice SQL (`MIGRATION_2_3`):** agregar índice compuesto en `transactions` sobre `(status, transaction_at)` (o `(status, type, direction, transaction_at)`) para calcular el acumulado anual sin leer toda la tabla en memoria.
2. **`FinancialCalculator.kt` / `FinanceRepository.kt`:**
   - Añadir modelos de dominio `AnnualIncomeTaxProgress` y `BankIncomeBreakdown`:
     - `taxYear: Int` (ej. `2026`)
     - `declarationYear: Int` (ej. `2027`)
     - `uvtYear: Int` (`2026`)
     - `uvtValueMinor: Long` (`5_237_400L`)
     - `thresholdUvt: Int` (`1400`)
     - `thresholdMinor: Long` (`7_332_360_000L`)
     - `totalIncomeMinor: Long`
     - `remainingMinor: Long` (`max(0L, thresholdMinor - totalIncomeMinor)`)
     - `progressPercent: Double` (ej. `(totalIncomeMinor * 100.0) / thresholdMinor`)
     - `exceeded: Boolean`
     - `isProjectedUvt: Boolean` (`false` para 2026 oficial, `true` si se habilita proyección 2027 sin resolución final)
     - `confirmedIncomeCount: Int`
     - `byBankBreakdown: List<BankIncomeBreakdown>` (`bankCode`, `bankName`, `amountMinor`, `transactionCount`)
   - Añadir `computeAnnualIncomeTaxProgress(accounts, transactions, taxYear)` como función pura testeable en `FinancialCalculator.kt` y consulta optimizada en `RoomFinanceRepository.kt`.
3. **`FinanceBridgePlugin.kt`:**
   - Exponer `@PluginMethod fun getAnnualIncomeTaxProgress(call: PluginCall)` (aceptando `taxYear` opcional con default `2026`, validado y ejecutado vía `runDb(call)`).

#### Capa Web/TypeScript (`finance.models.ts`, `finance-bridge.plugin.ts`, `finance-bridge.service.ts`)
1. **`src/app/core/models/finance.models.ts`:** definir interfaces `BankIncomeBreakdown` y `AnnualIncomeTaxProgress` con los mismos campos en unidades enteras `Minor`.
2. **`src/app/core/plugins/finance-bridge.plugin.ts`:** declarar `getAnnualIncomeTaxProgress(options?: { taxYear?: number }): Promise<AnnualIncomeTaxProgress>` en `FinanceBridgePlugin` e implementar la paridad exacta en **`FinanceBridgeWeb`** (incluyendo cuentas archivadas, ignorando `cutoffDate`, rango exacto `America/Bogota` y filtro `status === 'CONFIRMED' && type === 'INCOME' && direction === 'CREDIT' && currency === 'COP'`).
3. **`src/app/core/services/finance-bridge.service.ts`:** exponer método tipado `getAnnualIncomeTaxProgress(taxYear = 2026)` y recargarlo automáticamente ante eventos `transactionsChanged`.

### 6.5. Diseño UX/UI de la barra en `DashboardPage` y disclaimer obligatorio

- **Ubicación e independencia del filtro mensual:** ubicarse en `DashboardPage` debajo del grid de KPIs mensuales (en el espacio liberado al retirar `.networth-card`), con señalización explícita de que es un **acumulado anual** (`Ene – Dic 2026`), independiente del mes seleccionado en el selector superior.
- **Elementos visuales y accesibilidad:**
  - Encabezado: `Ingresos Renta 2027 (Año gravable 2026)` + badge de porcentaje en `tabular-nums`.
  - Barra de progreso horizontal accesible (`role="progressbar"`, `aria-valuemin="0"`, `aria-valuemax="100"`, `aria-valuenow`, `aria-label` descriptivo):
    - `< 75 %`: color `--ion-color-primary`.
    - `75 % – 99,9 %`: color `--app-warning` (*"Cerca del tope de ingresos brutos"*).
    - `>= 100 %`: color `--app-expense` (*"Tope de ingresos brutos alcanzado: $73.323.600"*).
  - Línea de cifras: `$acumulado / $73.323.600 (1.400 UVT)` + *"Te faltan $X"* o *"Superado por $X"*.
  - Detalle expandible / modal informativo: desglose por entidad (`Nequi`, `Nu`, `Banco Caja Social`), enlace directo a `Movimientos` filtrado por `type = INCOME` y rango anual `2026-01-01` – `2026-12-31` (incluyendo archivadas), y cita normativa (`Arts. 592, 593 y 594-3 E.T. · Res. DIAN 000238/2025 · UVT 2026: $52.374`).
- **Disclaimer tributario obligatorio visible en el detalle:**
  - Aclarar que el indicador refleja **únicamente los ingresos confirmados registrados en la app** y que en Colombia la obligación de declarar renta en 2027 (año gravable 2026) también se activa de forma independiente si se supera cualquiera de los otros topes del **Art. 594-3 E.T.**: **consignaciones bancarias/depósitos/inversiones (`1.400 UVT` = `$73.323.600`)**, **compras y consumos (`1.400 UVT`)**, **consumos con tarjeta de crédito (`1.400 UVT`)**, **patrimonio bruto (`4.500 UVT` = `$235.683.000`)**, o por ser **responsable de IVA** (Art. 592 E.T.). Esta herramienta es informativa y no reemplaza certificados oficiales ni asesoría contable.

---

## 7. Plan de Ejecución por Hitos, Estrategia de Pruebas y Criterios de Aceptación

### 7.1. Secuencia recomendada por hitos

| Hito | Alcance | Entregables principales |
|---|---|---|
| **Hito 1 — Cierre WIP `v1.1.0` y Validación Bancaria Real (`P0`)** | Estabilización OCR offline, muestras reales anonimizadas y validación física | Fix `T05` (`accountsForCompletingBank` con `receipt:`), fix `T06` (`RECEIPT_IMAGE` en `sourceTypeLabel`), captura de muestras reales (`N02` Nequi/Nu/Caja Social + SMS), parsers validados con fixtures en `tests/fixtures/notifications/`, pruebas E2E físicas (`RemoteInput`, `.db` cifrada, permisos) y ejecución de `Migration1To2InstrumentedTest`. |
| **Hito 2 — Cambios UI R2, Barra Fiscal R4 y Core `P1`** | Experiencia de usuario, cálculo tributario y base SQL/Bridge | Eliminación visual de `.networth-card` (`R2`), FABs/modales accesibles de Cuenta/Movimiento/Categoría (`R2`), `MIGRATION_2_3` + índice `(status, transaction_at)` + queries SQL (`T02`), implementación Kotlin/Web/Angular de barra Renta 2027 (`R4`), dashboard vacío (`U09`), reactividad reglas (`T01`) y seguridad passphrase SAF (`T03`). |
| **Hito 3 — Productividad y Pulido (`P1` / `P2`)** | Reglas editables, conciliación guiada, extractos y calidad | CRUD de reglas en `SettingsPage` (`U07`), spinner/progreso en `ImportsPage`/`ReconciliationPage` (`U05`), conciliación guiada, importadores PDF/XLSX reales (si hay extractos anonimizados), búsqueda con `reference` (`T04`), centralización fechas Bogotá (`T08`), `settings.page.spec.ts` (`T09`), pulido `D02/D05/D07` y alineación versión `package.json` (`T07`). |
| **Hito 4 — Evaluación Futura (Sujeta a aprobación)** | Backlog mayor y estudio R3 | Decisión formal sobre bloqueo biométrico/PIN, ciclo de tarjeta de crédito, presupuestos/metas y eventual aprobación de **Opción A (R3)** como servicio documental externo desacoplado. |

### 7.2. Estrategia de pruebas y comandos de validación

1. **Pruebas unitarias Kotlin (JUnit):**
   - `FinancialCalculatorTest`: casos `computeAnnualIncomeTaxProgress` (inclusión de cuentas archivadas, exclusión de `cutoffDate`, filtro estricto `CONFIRMED + INCOME + CREDIT + COP`, exclusión de `TRANSFER`/`ADJUSTMENT`/`REFUND`/`PENDING`/`REVERSED`/`REJECTED`, límite horario `2026-12-31 23:59:59 -05:00` vs `2027-01-01 00:00:00 -05:00`, cálculo exacto `7_332_360_000L`).
   - `NequiParserTest`, `NuParserTest`, `CajaSocialParserTest`, `CajaSocialSmsParserTest`, `ReceiptTextParserTest`.
2. **Pruebas instrumentadas Android (Room):**
   - `Migration1To2InstrumentedTest` y nueva `Migration2To3InstrumentedTest` con `MigrationTestHelper` validando esquemas `1.json` → `2.json` → `3.json`.
3. **Pruebas unitarias Web/Angular (Vitest):**
   - `dashboard.page.spec.ts`: verificar ausencia de `.networth-card` en DOM, preservación de `netWorthMinor` en el summary y renderizado correcto de la barra Renta 2027 (`< 75 %`, `75–99 %`, `>= 100 %`).
   - `accounts.page.spec.ts`, `transactions.page.spec.ts`, `categories.page.spec.ts`, `pending.page.spec.ts`, `format.utils.spec.ts` (`RECEIPT_IMAGE` y helpers Bogotá) y nuevo `settings.page.spec.ts`.
4. **Comandos estándar de verificación (al implementar futuros hitos):**
   ```powershell
   npm test
   npm run build
   npx cap sync android
   cd android
   .\gradlew.bat testDebugUnitTest compileDebugAndroidTestKotlin assembleDebug
   ```
   *(Para verificación en dispositivo físico con versión `release`: `.\gradlew.bat assembleRelease` y `adb install -r` conservando el keystore local `android/keystore.properties`.)*

### 7.3. Criterios de aceptación de esta entrega documental y del futuro plan
- **De esta entrega (verificado ahora):**
  - El código fuente de la aplicación (`src/**`, `android/**`, `package.json`, `README.md`, `PLAN_DESARROLLO.md`, `docs/**`) permanece intacto; el único archivo nuevo creado es `PLAN_MEJORAS.md`.
  - Cobertura verificable de `R1` (pendientes heredados + nuevos hallazgos + WIP `v1.1.0`), `R2` (retiro `.networth-card` + creación Cuenta/Movimiento/Categoría), `R3` (estudio de viabilidad API Key IA estrictamente sin implementar) y `R4` (barra de ingresos Renta 2027 Colombia respaldada en fuentes legales verificadas).
- **De ejecución futura (Hitos 1–3):**
  - `npm test`, `npm run build` y `.\gradlew.bat testDebugUnitTest` pasan sin errores.
  - Ningún parser bancario se marca `VERIFIED` sin muestras reales anonimizadas y cobertura de pruebas.
  - Las validaciones en `360px`/`412px` y modo oscuro pasan sin truncamientos ni solapamientos de FABs.
