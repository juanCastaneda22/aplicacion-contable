# Seguridad y privacidad

## Cifrado en reposo
- Base de datos SQLite cifrada con **SQLCipher `4.6.1`** mediante `SupportOpenHelperFactory`.
- Clave aleatoria de 32 bytes generada con `SecureRandom` en la primera ejecución y protegida mediante una clave maestra **AES-256-GCM** dentro de **Android Keystore** (`alias = personal_finance_db_key`).
- `DatabaseKeyManager` limpia con ceros (`fill(0)`) los arreglos temporales de texto cifrado e IV tras cada operación.
- `setUserAuthenticationRequired(false)` permite que `BankNotificationListenerService` procese eventos en segundo plano sin exigir biometría por transacción.

## Respaldos cifrados offline (`PFBK01`)
- Exportación y restauración local mediante **Storage Access Framework (SAF)** sin conexión a Internet.
- Sobre autenticado `PFBK01`: `PBKDF2WithHmacSHA256` (`120.000` iteraciones, salt aleatorio de 16 bytes) + `AES-256-GCM` (IV aleatorio de 12 bytes, tag de 128 bits y cabecera completa vinculada como AAD).
- La contraseña del respaldo se extrae inmediatamente de `PluginCall.data` hacia un `CharArray` efímero fuera del objeto JSON del bridge y se sobrescribe con `'\u0000'` al finalizar la operación o destruir el plugin (`handleOnDestroy()`).
- La restauración valida todo el contenido antes de ejecutar el reemplazo atómico dentro de `FinanceDatabase.runInTransaction`.

## OCR local de comprobantes
- `ReceiptOcrProcessor` utiliza el modelo latino empaquetado de Google ML Kit (`com.google.mlkit:text-recognition:16.0.1`) **100 % en el dispositivo**.
- Las imágenes recibidas por `Intent.ACTION_SEND` nunca se copian a almacenamiento permanente ni se transmiten por red, y los números largos/teléfonos se enmascaran (`****`) antes de guardar el candidato en `pending_notification_events`.
- Todo comprobante OCR requiere revisión y confirmación explícita del usuario en `/pending` antes de afectar saldos.

## Aislamiento, permisos y registros (logs)
- Archivos de base de datos y preferencias almacenados exclusivamente en `Context.MODE_PRIVATE`, con `android:allowBackup="false"`, `android:fullBackupContent="false"` y `data_extraction_rules.xml` excluyendo copias automáticas externas.
- Las notificaciones asistidas usan `VISIBILITY_PRIVATE`, versión pública genérica en pantalla bloqueada y `setAuthenticationRequired(true)` en todas sus acciones.
- `NotificationFilter` y `CajaSocialSmsParser` descartan paquetes no autorizados, códigos OTP/claves dinámicas, vistas previas ocultas y publicidad antes de cualquier persistencia.
- Está prohibido escribir títulos, textos de notificaciones, montos, descripciones, referencias o claves criptográficas en los logs.
