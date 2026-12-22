# Seguridad y privacidad

## Cifrado en reposo
- Base de datos SQLite cifrada con **SQLCipher `4.6.1`** mediante `SupportOpenHelperFactory`.
- Clave aleatoria de 32 bytes generada con `SecureRandom` en la primera ejecución.
- La clave de cifrado está protegida mediante una clave maestra **AES-256-GCM** dentro de **Android Keystore** (`alias = personal_finance_db_key`).
- `setUserAuthenticationRequired(false)` permite que `BankNotificationListenerService` procese eventos en segundo plano sin exigir biometría por transacción.

## Aislamiento y respaldos
- Archivos de base de datos y preferencias almacenados exclusivamente en el espacio privado de la aplicación (`Context.MODE_PRIVATE`).
- `android:allowBackup="false"`, `android:fullBackupContent="false"` y `res/xml/data_extraction_rules.xml` excluyen bases de datos, archivos y preferencias de copias automáticas en la nube y transferencias de dispositivo.

## Filtrado y registros (logs)
- `NotificationFilter` descarta aplicaciones no verificadas, bancos desactivados, códigos OTP/claves dinámicas, alertas de seguridad y publicidad antes de cualquier persistencia.
- Está prohibido escribir títulos, textos de notificaciones, montos, descripciones, referencias o claves criptográficas en los logs.

## Validación en el puente nativo
- `FinanceBridgePlugin` valida todos los parámetros de entrada (`bankCode`, `amountMinor > 0`, `currency = COP`, campos obligatorios) y ejecuta todas las operaciones de base de datos en un hilo dedicado fuera del hilo principal.
