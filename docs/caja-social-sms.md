# Banco Caja Social — Registro asistido por SMS

Fecha: 2026-12-23  
Alcance: Detección de SMS bancarios de **Banco Caja Social** reutilizando `NotificationListenerService` y `pending_notification_events` (sin solicitar `READ_SMS` ni `RECEIVE_SMS`, y sin tocar Nequi ni Nu).

---

## 1. Paquete real de mensajería detectado en dispositivo

Comprobado vía `adb` en el dispositivo **`RF8X10FWKNB` (Android 17)**:
- **App predeterminada de SMS (`android.app.role.SMS`)**: `com.google.android.apps.messaging` (Google Messages)
- **App alternativa instalada**: `com.samsung.android.messaging` (Samsung Messages)

Ambos paquetes están registrados en `AuthorizedBankRegistry.DEFAULT_SMS_PACKAGES` y declarados en `<queries>` en [`AndroidManifest.xml`](../android/app/src/main/AndroidManifest.xml). No se tratan como apps bancarias directas; se enrutan exclusivamente a `CajaSocialSmsParser`.

---

## 2. Implementación realizada

- [`CajaSocialSmsParser.kt`](../android/app/src/main/java/com/personalfinance/integrations/cajasocial/CajaSocialSmsParser.kt):
  - Lista blanca estricta de remitentes (`validatedSenders`), **vacía por defecto** hasta validar códigos cortos/remitentes oficiales mediante muestras reales anonimizadas (no se inventan remitentes ni formatos).
  - Descarta antes de cualquier persistencia: paquetes no SMS, resúmenes agrupados (`isGroupSummary`), remitentes no autorizados (mensajes personales), OTP/claves dinámicas, publicidad y mensajes no financieros.
  - Extrae monto (solo con `$`/`COP`, excluyendo `saldo disponible`/`cupo` y sin confundir teléfonos ni referencias), dirección/tipo (nunca asume `DEBIT` si es ambiguo), fecha (`postedAtUtcMillis`), descripción redactada, producto (`CREDIT_CARD` / `SAVINGS`) y referencia.
  - Siempre exige confirmación (`reason = "SMS_CONFIRMATION_REQUIRED"`).
- [`NotificationFilter.kt`](../android/app/src/main/java/com/personalfinance/notifications/NotificationFilter.kt): Reutiliza las mismas reglas de normalización, detección de OTP y mensajes no financieros mediante helpers públicos.
- [`BankNotificationListenerService.kt`](../android/app/src/main/java/com/personalfinance/notifications/BankNotificationListenerService.kt): Enruta notificaciones de paquetes SMS solo cuando Banco Caja Social está habilitado, las procesa exclusivamente con `CajaSocialSmsParser` y almacena únicamente candidatos financieros válidos en `pending_notification_events` con `packageName = "SMS"`.
- [`AutomationRepository.kt`](../android/app/src/main/java/com/personalfinance/repositories/AutomationRepository.kt):
  - Todo movimiento con `sourceType == "SMS"` requiere confirmación antes de alterar saldos.
  - Deduplicación cruzada (`findCrossSourcePendingDuplicate`): evita duplicar movimientos entre SMS, notificaciones de la app e importaciones comparando banco, monto, dirección y ventana de 10 minutos o referencia bancaria.
  - Al confirmar un evento SMS, guarda el origen como `SMS_ASSISTED`.
- [`AssistedNotificationManager.kt`](../android/app/src/main/java/com/personalfinance/notifications/AssistedNotificationManager.kt): Muestra notificación propia autocompletada con acciones **Aceptar y registrar**, **Editar** y **Descartar** (con `VISIBILITY_PRIVATE`, `publicVersion` genérica y `setAuthenticationRequired(true)`).
- [`onboarding.page.ts`](../src/app/features/onboarding/onboarding.page.ts): Añade etiqueta legible para `SMS_CONFIRMATION_REQUIRED` (`SMS por confirmar`).

---

## 3. Limitaciones conocidas de SMS vía `NotificationListenerService`

Antes de evaluar permisos adicionales (como `READ_SMS`, que **no** se solicita en esta intervención):
1. **Truncamiento o vista previa oculta**: Si el usuario tiene desactivada la vista previa de notificaciones en Google Messages / Samsung Messages, `EXTRA_TEXT` puede llegar oculto (ej. `"1 mensaje nuevo"`) y no será posible extraer monto ni descripción.
2. **Remitentes cortos / alias**: En Android, `Notification.EXTRA_TITLE` suele mostrar el número corto o nombre guardado en contactos; hasta validar el texto exacto de `EXTRA_TITLE` con muestras reales, `validatedSenders` permanece vacío.
3. **Agrupación de varios SMS**: Si llegan múltiples SMS sin leer del mismo remitente, Android puede emitir `FLAG_GROUP_SUMMARY` (descartado para evitar mezclar operaciones).
4. **Sin acceso al historial previo**: Solo se procesan alertas nuevas mientras el servicio listener está conectado.

---

## 4. Pendientes reales

1. **Muestras reales anonimizadas de SMS de Banco Caja Social**: compartir `EXTRA_TITLE` (remitente/número corto exacto) y cuerpo del SMS anonimizado para poblar `validatedSenders` y reglas validadas de `CajaSocialSmsParser`.
2. **Prueba en dispositivo real**: validar en vivo la recepción de un SMS real de Banco Caja Social con Google Messages, comprobar la notificación asistida (**Aceptar y registrar**, **Editar**, **Descartar**) y confirmar ausencia de duplicados frente a la app oficial e importaciones.
