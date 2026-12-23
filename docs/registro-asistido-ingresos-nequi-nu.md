# Registro Asistido de Ingresos — Nequi y Nu

Fecha: 2026-12-23  
Alcance: Extracción segura y autocompletado de ingresos para **Nequi** y **Nu**, notificación propia con acciones (**Aceptar y registrar**, **Editar**, **Descartar**), confirmación obligatoria antes de afectar saldos, detección de posibles transferencias propias, protección en pantalla bloqueada y prevención de duplicados/dobles confirmaciones.

---

## 1. Cambios realizados

### Extracción segura y autocompletado
- [`ParserResult.kt`](../android/app/src/main/java/com/personalfinance/integrations/ParserResult.kt): Se añadió `senderName: String? = null` opcional a `NormalizedMovement` y `ParserResult.PendingReview`.
- [`BankNotificationParser.kt`](../android/app/src/main/java/com/personalfinance/integrations/BankNotificationParser.kt):
  - `extractOperationAmountMinor`: Extrae únicamente valores monetarios con prefijo `$` o `COP`, excluye montos precedidos por contexto de saldo/disponible/cupo/deuda (`saldo disponible`, `nuevo saldo`, etc.) y **nunca** confunde números telefónicos, referencias ni identificaciones con dinero. Si hay más de un monto candidato, devuelve `null` (`MISSING_AMOUNT`) para evitar ambigüedad.
  - `extractReference`: Extrae referencias tras `ref`, `referencia`, `comprobante`, `aprobación`, `operación` o `transacción`.
  - `extractSenderName`: Extrae el remitente solo cuando aparece en frases explícitas (`remitente:`, `por parte de`, `recibiste de`, `te envió`, `te transfirió`, `transferencia de`, `abono de`), descartando palabras genéricas y ruido final (`COP`, `por`, `en`, `saldo`, etc.). Si falta el remitente, no lo inventa (`"Ingreso en Nequi"` / `"Ingreso en Nu"`).
  - Se añadieron `te transfirio`, `te consigno`, `te abono` y `dinero recibido` a `INFLOW_CUES`.

### Reglas de negocio y persistencia atómica
- [`AutomationRepository.kt`](../android/app/src/main/java/com/personalfinance/repositories/AutomationRepository.kt):
  - Se reutiliza `pending_notification_events` sin modificar el esquema de Room.
  - **Confirmación obligatoria para ingresos de Nequi y Nu**: En `ingestNotificationMovement`, todo ingreso (`CREDIT` + `INCOME`) de `NEQUI` o `NU` se almacena en `pending_notification_events` con motivo `CONFIRMATION_REQUIRED` (o `ACCOUNT_NOT_MAPPED` / `MULTIPLE_ACCOUNTS` si la cuenta es ambigua) antes de afectar saldos.
  - **Detección de posibles transferencias propias**: `isPossibleSelfTransfer` busca débitos vigentes en otras cuentas por el mismo monto dentro de una ventana de 48 horas (o igual referencia) y marca el evento con `POSSIBLE_TRANSFER`.
  - **Prevención de doble confirmación**: Dentro de `database.runInTransaction`, `resolvePendingNotificationEvent` revalida `status == "PENDING"` antes de insertar `TransactionEntity` + `TransactionSourceEntity` y actualizar el evento a `RESOLVED`.
  - `dismissPendingNotificationEvent` ignora llamadas repetidas sobre eventos ya cerrados.
  - `PendingNotificationEventView` expone `senderName` e `isPossibleSelfTransfer`.

### Notificación propia y `BroadcastReceiver`
- [`AssistedNotificationManager.kt`](../android/app/src/main/java/com/personalfinance/notifications/AssistedNotificationManager.kt):
  - Para ingresos listos para confirmar (`missingFields.isEmpty()`):
    - Título: `Dinero recibido en Nequi` / `Dinero recibido en Nu` (o `Posible transferencia recibida en ...`).
    - Cuerpo: `Monto`, `Remitente` (solo si se extrajo), `Tipo`, `Ref` (si existe) y aviso cuando es posible transferencia propia.
    - Acciones: **Aceptar y registrar** (`ACTION_ACCEPT_EVENT` por `PendingIntent.getBroadcast`), **Editar** (`PendingIntent.getActivity` al formulario prellenado) y **Descartar** (`ACTION_DISMISS_EVENT` por `PendingIntent.getBroadcast`).
  - Para eventos donde únicamente falta el monto: conserva el flujo existente de `RemoteInput` (**Registrar**).
  - Para eventos ambiguos (falta cuenta o dirección): muestra **Editar** y **Descartar** (sin permitir confirmación directa).
  - **Seguridad en pantalla bloqueada**: Mantiene `VISIBILITY_PRIVATE` con `publicVersion` genérica y exige desbloqueo del dispositivo con `.setAuthenticationRequired(true)` en todas las acciones.
- [`AssistedMovementReplyReceiver.kt`](../android/app/src/main/java/com/personalfinance/notifications/AssistedMovementReplyReceiver.kt):
  - Procesa `ACTION_ACCEPT_EVENT`, `ACTION_DISMISS_EVENT` y `ACTION_REGISTER_AMOUNT` fuera del hilo principal (`goAsync()`).
  - Cancela la notificación correspondiente, emite `transactionsChanged` para actualizar movimientos/saldos/dashboard y maneja de forma segura dobles pulsaciones (`NotFoundOrClosed`).

### Bridge y formulario **Editar**
- [`FinanceBridgePlugin.kt`](../android/app/src/main/java/com/personalfinance/bridge/FinanceBridgePlugin.kt) y [`finance.models.ts`](../src/app/core/models/finance.models.ts): Exponen `senderName` e `isPossibleSelfTransfer`.
- [`onboarding.page.ts`](../src/app/features/onboarding/onboarding.page.ts):
  - El modal **Completar movimiento** abre con **Monto**, **Descripción**, **Tipo de movimiento** (`INCOME`, `EXPENSE`, `TRANSFER`, `REFUND`), **Cuenta** y **Categoría** ya prellenados y editables.
  - Muestra alerta si `isPossibleSelfTransfer` es verdadero.
  - Añade botón **Aceptar** en la bandeja pendiente cuando no faltan campos obligatorios.
  - Añade etiquetas legibles para `CONFIRMATION_REQUIRED` y `POSSIBLE_TRANSFER`.

---

## 2. Pruebas ejecutadas y resultados

| Prueba / Comando | Resultado |
| --- | --- |
| `npm test` (Angular + Vitest, 10 archivos / 21 pruebas, incluyendo nueva prueba de edición prellenada) | Aprobado (0 fallos) |
| `npm run build` | Compilación exitosa |
| `npx cap sync android` | Sincronización exitosa |
| `.\gradlew.bat testDebugUnitTest` (55 pruebas Kotlin, incluyendo las 7 de `AssistedInflowExtractionTest`, `DatabaseMigration1To2Test`, `BankParsersTest` y regresión) | `BUILD SUCCESSFUL` (55/55 aprobadas) |
| `.\gradlew.bat assembleDebug` | APK generado: `android/app/build/outputs/apk/debug/app-debug.apk` |
| `.\gradlew.bat assembleRelease` | APK firmado generado: `android/app/build/outputs/apk/release/app-release.apk` |

---

## 3. Pendientes reales (verificación en dispositivo y muestras reales)

1. **Validación con muestras reales anonimizadas de Nequi y Nu**:
   - No se inventaron expresiones regulares específicas marcadas como `VERIFIED`; `NequiParser` y `NuParser` mantienen `validationStatus = PENDING_SAMPLES` hasta probar con notificaciones reales anonimizadas del dispositivo.
   - La extracción general de seguridad (`buildPendingCandidate`) cubre frases comunes de ingresos en español, pero debe contrastarse con los textos reales exactos que emiten Nequi y Nu en tu Android 17.
2. **Instalación y prueba manual en dispositivo**:
   - No se ejecutó `git push` (según restricción).
   - Instala `android/app/build/outputs/apk/release/app-release.apk` (o `app-debug.apk` si no hay firma previa distinta) y verifica en vivo:
     1. Al recibir un ingreso en Nequi o Nu, aparece la notificación con datos autocompletados y botones **Aceptar y registrar**, **Editar** y **Descartar**.
     2. En pantalla bloqueada, los datos financieros permanecen ocultos y las acciones exigen desbloqueo.
     3. Al pulsar **Aceptar y registrar**, el movimiento se guarda, la notificación se cierra y se actualizan movimientos/saldos/dashboard sin abrir la app.
     4. Al pulsar **Editar**, se abre el formulario prellenado permitiendo cambiar monto, descripción, categoría, cuenta y tipo.
     5. Al pulsar **Descartar**, el evento se cierra sin alterar saldos.
