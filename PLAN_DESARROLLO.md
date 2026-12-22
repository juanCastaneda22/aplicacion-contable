# Personal Finance — Plan de desarrollo v1.0.0

## Instrucciones obligatorias para el agente
- Ejecutar únicamente las fases 1, 2 y 3 descritas aquí, en ese orden lógico.
- No agregar funcionalidades, dependencias, servicios, refactorizaciones ni cambios ajenos al alcance. No ampliar el proyecto por iniciativa propia.
- Si falta información, hay incompatibilidades o se requiere una decisión no prevista, consultar al usuario antes de continuar con la parte afectada. No inventar formatos bancarios, identificadores ni datos.
- Mantener el código modular, probar cada componente y documentar los resultados reales. No afirmar que una integración funciona sin validarla.

## Objetivo y alcance
Aplicación Android de uso personal para registrar y consultar ingresos, gastos y transferencias de Nequi, Nu y Banco Caja Social. Captura mediante notificaciones autorizadas; importación de extractos para completar el historial. Arquitectura local-first, offline, sin backend ni conexión directa a bancos.

**Stack:** Angular 20, Ionic 8, TypeScript, Capacitor, Kotlin, Room/SQLite, SQLCipher, Android Keystore, Signals/RxJS, Chart.js, Android Studio y Git. Fijar versiones compatibles.

**Arquitectura:** notificaciones/extractos → filtros y parsers Kotlin → motor financiero → Room/SQLite cifrado → plugin Capacitor FinanceBridge → Angular/Ionic. Kotlin es propietario de la persistencia y la lógica financiera; Angular consume el plugin.

**Fuera de alcance:** Gmail, Open Banking, PHP/Slim/MySQL, hosting, nube, IA, presupuestos, metas de ahorro, suscripciones, exportación de reportes y bloqueo biométrico. No ejecutar fase 4 ni publicar en Google Play.

## Fase 1 — Integración bancaria
1. Crear repositorio, proyecto Angular/Ionic, integración Capacitor/Android, configuración Kotlin y pruebas. Compilar APK inicial.
2. Obtener muestras anonimizadas de notificaciones de Nequi, Nu y Caja Social. Validar identificador de paquete, título/texto, monto, fecha, descripción, producto, referencia y estado. Cubrir ingresos, envíos, compras, retiros, pagos, rendimientos, comisiones, devoluciones y rechazos cuando apliquen. No asumir compatibilidad ni cobertura.
3. Implementar `BankNotificationListenerService.kt` mediante `NotificationListenerService`:
   - Consultar permiso, conexión y estado; permitir revocación/desactivación.
   - Filtrar exclusivamente paquetes bancarios autorizados antes de persistir. Descartar OTP, alertas de seguridad, publicidad y mensajes ajenos.
   - Procesar en segundo plano con interfaz cerrada mientras Android mantenga activo el servicio.
   - No registrar información sensible en logs.
4. Crear plugin nativo `FinanceBridge`: estado y configuración de permisos, estado de integraciones, consultas de cuentas/movimientos/dashboard, creación/edición y evento `transactionsChanged`. Extender solo para funciones previstas en este plan.
5. Onboarding: seleccionar bancos y abrir ajustes nativos de acceso a notificaciones; informar que los datos son locales y no se piden credenciales.

**Aceptación:** APK instalable; captura de alertas verificadas; notificaciones ajenas y códigos descartados; funcionamiento manual sin permiso; recuperación de datos al reabrir; validar reconexión tras reinicio/desbloqueo y avisar si se revoca el permiso. Alertas desconocidas no alteran saldos.

## Fase 2 — Sistema principal
### Persistencia
Una sola BD Room/SQLite cifrada mediante SQLCipher; clave aleatoria protegida con Android Keystore. Datos privados, copias automáticas no controladas excluidas, migraciones versionadas y validación de entradas del plugin. El cifrado debe permitir captura en segundo plano sin solicitar biometría por evento.

Tablas:
- `banks`: entidades compatibles.
- `accounts`: banco, tipo de producto, saldo inicial, fecha de corte, estado.
- `transactions`: id UUID, account_id, category_id, direction CREDIT/DEBIT, type INCOME/EXPENSE/TRANSFER/REFUND/ADJUSTMENT, amount_minor INTEGER positivo, currency COP, description, reference opcional, transaction_at, status PENDING/CONFIRMED/REVERSED/REJECTED, created_at, updated_at.
- `transaction_sources`: movimiento, tipo e identificador de origen (único dentro de su contexto), trazabilidad.
- `categories`: nombre, tipo, icono y color.
- `classification_rules`: patrón, categoría y prioridad.
- `transfers`: vínculo entre débito/crédito de cuentas propias y estado.
- `imports`: hash de archivo, estado y fecha.
- `reconciliations`: cuenta, fecha, saldo real, calculado y diferencia.
- `settings`: configuración.

Usar FK e índices de cuenta/fecha y tipo; UUID; fechas UTC con presentación America/Bogota; dinero en centavos enteros (85000 COP = 8500000). Nunca FLOAT/DOUBLE para dinero.

### Módulos
- **Cuentas:** crear, editar, archivar; múltiples productos por banco (ahorro, depósito, tarjeta de crédito); saldo inicial con fecha de corte, movimientos y saldo registrado; conservar historial de archivadas.
- **Movimientos:** historial, búsqueda y filtros por banco/cuenta/fecha/categoría/tipo; registro y corrección manual; revisión de pendientes, devoluciones, reversos y origen; anulación lógica.
- **Categorías:** crear y editar categorías. Ingresos: salario, adicionales, rendimientos, ventas, regalos, otros. Gastos: alimentación, transporte, vivienda, servicios, salud, educación, entretenimiento, suscripciones, compras, otros.
- **Dashboard:** saldo por cuenta, dinero disponible registrado, deuda, ingresos/gastos por periodo, flujo neto, tasa de ahorro estimada, activos, pasivos, patrimonio neto, gráficas comparativas y gastos por categoría. Actualizar al cambiar movimientos o conciliaciones.

### Reglas financieras
- Solo movimientos confirmados afectan indicadores; pendientes, rechazados y reversados no cuentan.
- Saldo según producto y saldo inicial: cuentas de dinero, créditos menos débitos; tarjetas, compras aumentan deuda y pagos la disminuyen.
- Ingresos = ingresos reales; gastos = gastos reales netos de devoluciones asociadas. Flujo neto = ingresos − gastos. Tasa de ahorro = flujo neto/ingresos × 100 cuando ingresos > 0.
- Patrimonio neto = activos − pasivos. No confundir deuda con dinero disponible.
- Transferencias propias y pagos de tarjeta desde cuentas propias no duplican ingresos/gastos. Ajustes de conciliación no son ingresos/gastos reales.
- Identificar el saldo como registrado/estimado, no saldo bancario en tiempo real.

**Aceptación:** CRUD de cuentas y movimientos, cálculos correctos (incluidas tarjetas), filtros, categorías, dashboard reactivo, persistencia al reiniciar, operación offline, anulación y cifrado verificables.

## Fase 3 — Automatización financiera
1. Implementar `BankNotificationParser` (supports/parse), `BankParserRegistry`, `NequiParser`, `NuParser`, `CajaSocialParser` y `ParserResult`. Usar formatos reales validados y pruebas sintéticas/anonimizadas.
2. Flujo: identificar banco → parsear → normalizar → validar → deduplicar → identificar transferencias → clasificar → guardar atómicamente → emitir actualización. Información insuficiente: revisión pendiente sin afectar saldos. Procesamiento idempotente.
3. Deduplicación:
   - Identidad fiable del evento: ignorar repetición.
   - Referencia bancaria fiable + cuenta: vincular fuentes al mismo movimiento.
   - Coincidencia de monto, fecha, cuenta y descripción: sugerir duplicado si hay ambigüedad.
   - SHA-256 para eventos/archivos; nunca eliminar dos compras legítimas solo por monto/fecha.
4. Clasificación por reglas priorizadas, coincidencias exactas/parciales controladas y regex. Ejemplos: D1/Ara → alimentación; Uber/gasolina → transporte; Netflix/Spotify → suscripciones; nómina → salario; rendimientos → rendimientos; farmacia → salud. Al corregir una categoría, ofrecer guardar una regla futura.
5. Transferencias propias: relacionar cuentas distintas, direcciones opuestas, monto y moneda iguales, fechas próximas y referencias/descripciones compatibles. Confirmar manualmente casos ambiguos. Incluir compras y pagos de tarjetas sin doble contabilización.
6. Extractos: importar CSV (plantilla común), PDF de Nequi/Nu/Caja Social y XLSX con prioridad media. Validar formatos con archivos reales anonimizados. Seleccionar cuenta y archivo → extraer/normalizar → detectar duplicados → previsualizar nuevos, duplicados, pendientes y totales → confirmar → guardar atómicamente. Archivo repetido no duplica movimientos; formato no reconocido o fallo no modifica saldos parcialmente.
7. Conciliación: comparar saldo registrado y real, mostrar diferencia y fecha, revisar faltantes/duplicados, permitir ajustes justificados sin clasificarlos como ingresos/gastos.

**Aceptación:** captura automática para alertas compatibles; repetición idempotente; compras iguales legítimas conservadas; reglas aprendidas; transferencias/pagos sin doble conteo; importación histórica con vista previa y rollback; conciliación y revisión de pendientes.

## Organización y entrega
- Android/Kotlin: `bridge/`, `notifications/`, `integrations/`, `domain/`, `database/`, `repositories/`, `importers/`, `security/`.
- Angular: `core/` (models, services, repositories, plugins, stores), `features/` (onboarding, dashboard, accounts, transactions, categories, transfers, imports, reconciliation, settings), `shared/`.
- Git: main, develop y ramas feat por módulo; release/1.0.0.
- Pruebas: JUnit, Room Testing, AndroidX Test, Vitest/Angular TestBed, Playwright y dispositivo físico. Cubrir parsers, cálculos, clasificación, deduplicación, transferencias, importaciones, persistencia, permisos y puente nativo.
- Documentación: README, arquitectura, BD, integraciones bancarias, reglas financieras, seguridad y plan de pruebas.
- Finalizar con APK v1.0.0 firmado e instalable cuando las pruebas críticas se hayan superado. No certificar compatibilidad no comprobada.

## Validaciones pendientes
Versión de Android, paquetes y formatos reales de notificaciones, cobertura por banco/producto y estructura de extractos. Solicitar muestras anonimizadas al usuario cuando sean necesarias. La captura por notificaciones no garantiza el 100 % de los movimientos.
