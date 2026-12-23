# Registro Financiero Automático y Asistido — Resultados y Pendientes

Fecha: 2026-12-23  
Alcance: Migración Room `MIGRATION_1_2` (`pending_notification_events`), sistema de captura automática y asistida (`NotificationCompat` + `RemoteInput` + `BroadcastReceiver`), permiso `POST_NOTIFICATIONS` y bandeja de eventos pendientes.

---

## 1. Resumen de cambios implementados

### Base de datos cifrada (Room + SQLCipher, v1 → v2)
- [`PendingNotificationEventEntity.kt`](../android/app/src/main/java/com/personalfinance/database/entities/PendingNotificationEventEntity.kt): Nueva tabla cifrada `pending_notification_events` con índice único `(source_identifier, content_hash)` para evitar duplicar notificaciones repetidas sin descartar dos operaciones legítimas con texto igual en instantes distintos (`posted_at_utc_millis` incluido en el hash).
- [`PendingNotificationEventDao.kt`](../android/app/src/main/java/com/personalfinance/database/dao/PendingNotificationEventDao.kt): Inserción idempotente (`OnConflictStrategy.IGNORE`), consulta de pendientes, conteo y actualización.
- [`DatabaseMigrations.kt`](../android/app/src/main/java/com/personalfinance/database/migrations/DatabaseMigrations.kt): Migración no destructiva `MIGRATION_1_2` que conserva intactos todos los datos existentes de la versión 1.
- [`FinanceDatabase.kt`](../android/app/src/main/java/com/personalfinance/database/FinanceDatabase.kt): Actualizado a `version = 2` con `PendingNotificationEventEntity` y `MIGRATION_1_2`.

### Detección segura, notificaciones asistidas y `BroadcastReceiver`
- [`BankNotificationParser.kt`](../android/app/src/main/java/com/personalfinance/integrations/BankNotificationParser.kt) y [`ParserResult.kt`](../android/app/src/main/java/com/personalfinance/integrations/ParserResult.kt):
  - Solo las reglas validadas (`ValidatedParserRule`) producen `ParserResult.Parsed` para registro automático confirmado.
  - Si una alerta detecta salida o entrada de dinero sin monto (`MISSING_AMOUNT`), o un formato aún no validado (`UNVALIDATED_FORMAT`), se construye un candidato `PendingReview` sin inventar montos ni forzar `DEBIT` por defecto y enmascarando secuencias numéricas largas (`****`).
- [`AutomationRepository.kt`](../android/app/src/main/java/com/personalfinance/repositories/AutomationRepository.kt):
  - `recordPendingNotificationEvent(...)`: Persiste candidatos incompletos en `pending_notification_events` sin alterar saldos ni asignar cuentas arbitrariamente.
  - `resolvePendingNotificationEvent(...)`: Valida los datos, y cuando están completos ejecuta una **transacción atómica Room** (`runInTransaction`) que inserta `TransactionEntity` (`CONFIRMED`), registra `TransactionSourceEntity` (`NOTIFICATION_ASSISTED`) y marca el evento como `RESOLVED`. Si aún faltan campos (ej. cuenta o dirección), guarda el avance parcial y solicita únicamente lo faltante.
  - `dismissPendingNotificationEvent(...)`: Descarta el evento pendiente sin afectar saldos.
- [`AssistedNotificationManager.kt`](../android/app/src/main/java/com/personalfinance/notifications/AssistedNotificationManager.kt):
  - Genera notificaciones propias con `NotificationCompat` y `RemoteInput` (`Valor enviado` / `Valor recibido`, acción `Registrar`) para ingresar el monto sin abrir la app.
  - Protege la información financiera en pantalla bloqueada con `VISIBILITY_PRIVATE` y `publicVersion` genérica (`"Personal Finance — Tienes un movimiento pendiente por completar."`).
  - Verifica permiso `POST_NOTIFICATIONS` en Android 13+.
- [`AssistedMovementReplyReceiver.kt`](../android/app/src/main/java/com/personalfinance/notifications/AssistedMovementReplyReceiver.kt):
  - `BroadcastReceiver` no exportado (`android:exported="false"`) que procesa la respuesta de `RemoteInput` fuera del hilo principal (`goAsync()`), valida el monto COP, resuelve el evento atómicamente, cancela o actualiza la notificación y emite `transactionsChanged`.
- [`BankNotificationListenerService.kt`](../android/app/src/main/java/com/personalfinance/notifications/BankNotificationListenerService.kt) y [`AndroidManifest.xml`](../android/app/src/main/AndroidManifest.xml):
  - Ignora notificaciones propias (`pkg == packageName`) para evitar ciclos.
  - Dispara `AssistedNotificationManager` únicamente cuando el evento pendiente es nuevo (`Inserted`) para no duplicar notificaciones.
  - Declara `POST_NOTIFICATIONS`, `<queries>` para los 3 bancos oficiales y registra `AssistedMovementReplyReceiver`.

### Bridge Capacitor y Onboarding
- [`FinanceBridgePlugin.kt`](../android/app/src/main/java/com/personalfinance/bridge/FinanceBridgePlugin.kt), [`finance.models.ts`](../src/app/core/models/finance.models.ts), [`finance-bridge.plugin.ts`](../src/app/core/plugins/finance-bridge.plugin.ts), [`finance-bridge.service.ts`](../src/app/core/services/finance-bridge.service.ts):
  - Métodos nativos y web para solicitar `POST_NOTIFICATIONS` (`requestPostNotificationsPermission`) y gestionar la bandeja pendiente (`getPendingNotificationEvents`, `resolvePendingNotificationEvent`, `dismissPendingNotificationEvent`).
- [`onboarding.page.ts`](../src/app/features/onboarding/onboarding.page.ts):
  - Botón para otorgar `POST_NOTIFICATIONS` en Android 13+ cuando falta.
  - Bandeja de eventos pendientes por completar, con modal que pide únicamente los campos faltantes (`AMOUNT`, `DIRECTION`, `ACCOUNT`).

---

## 2. Pruebas ejecutadas y resultados

| Verificación | Resultado |
| --- | --- |
| `npm test` (Angular + Vitest, incluyendo `onboarding.page.spec.ts` y regresión) | 10/10 archivos, 19/19 pruebas aprobadas |
| `npm run build` | Compilación exitosa |
| `npx cap sync android` | Sincronización exitosa |
| `.\gradlew.bat testDebugUnitTest` (incluye `DatabaseMigration1To2Test`, `BankParsersTest`, `NotificationFilterTest` y regresión) | `BUILD SUCCESSFUL` |
| `.\gradlew.bat assembleDebug` | APK generado en `android/app/build/outputs/apk/debug/app-debug.apk` |
| `.\gradlew.bat assembleRelease` | APK firmado generado en `android/app/build/outputs/apk/release/app-release.apk` |
| Instalación en dispositivo real Android 17 (`RF8X10FWKNB`) con `adb install -r` | `Success` (instalación en sitio conservando datos previos, app corriendo en `PID 2551` sin errores en `AndroidRuntime`, `BankNotificationListenerService` habilitado y paquetes `com.nequi.MobileApp`, `com.nu.production`, `com.bcs.retail` verificados) |

---

## 3. Pendientes honestos (antes de declarar funcional cada banco)

1. **Validación de formatos reales por banco (`Nequi`, `Nu`, `Banco Caja Social`)**:
   - **No se declara funcional el registro automático confirmado de ninguno de los 3 bancos todavía**, porque aún no se han incorporado muestras reales anonimizadas en `tests/fixtures/notifications/`.
   - Mientras no existan muestras reales validadas, las alertas de los 3 bancos se capturan de forma segura como eventos pendientes (`pending_notification_events`) y activan el flujo asistido (notificación con `RemoteInput` si falta monto, o bandeja en la app), sin inventar formatos ni alterar saldos hasta confirmación del usuario.
2. **Prueba manual en vivo de notificación asistida + `RemoteInput`**:
   - En tu dispositivo Android 17, abre **Configuración inicial** (campana) y pulsa **Permitir** en *Notificaciones rápidas* (`POST_NOTIFICATIONS`) si aún no está concedido.
   - Al recibir una notificación real de Nequi, Nu o Banco Caja Social, comprueba que aparece la notificación asistida (con texto genérico en pantalla bloqueada), prueba responder con un monto desde `RemoteInput` y comparte el texto anonimizado de las alertas reales para añadir las reglas validadas de auto-confirmación.
3. **Backlog P1/P2 intacto**:
   - Todos los hallazgos de diseño y navegación P1/P2 siguen documentados en [`AUDITORIA_FLUJO_DISENO_Y_NOTIFICACIONES.md`](../AUDITORIA_FLUJO_DISENO_Y_NOTIFICACIONES.md) sin haber sido modificados en esta intervención.
