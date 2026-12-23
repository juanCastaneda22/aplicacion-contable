# Personal Finance — Auditoría UX/UI y corrección del registro automático

Fecha: 2026-12-23 | Alcance: plan de corrección, no ejecución.

## 1. Objetivo y límites

Resolver el bloqueo «Pendiente de validación de formato» para Nequi, Nu y Banco Caja Social. Registrar automáticamente las alertas financieras reconocidas, sin perder movimientos ambiguos ni alterar saldos incorrectamente. Documentar los demás hallazgos de UX/UI, sin ejecutarlos en esta intervención.

**Evidencia:** informe técnico adjunto del agente y antecedentes del proyecto. No se ha inspeccionado directamente el repositorio Windows, APK ni dispositivo en esta revisión; confirmar cada hallazgo en el código y reproducirlo antes de modificarlo. Los formatos reales de las notificaciones siguen pendientes de validación.

**Restricciones:** respetar PLAN_DESARROLLO.md, mantener versiones, arquitectura local-first, Kotlin/Room/SQLCipher/Keystore y Angular/Ionic. No agregar backend, APIs bancarias, Gmail, funciones ajenas, refactorizaciones globales, git push ni nuevas fases. No solicitar claves, OTP o credenciales. Si un cambio de esquema o dependencia no está previsto, justificarlo y consultar antes de implementarlo.

## 2. Hallazgos priorizados

| ID | Prioridad | Problema reportado | Corrección propuesta |
|---|---|---|---|
| N01 | P0 | AuthorizedBankRegistry vacío: todas las apps resultan no autorizadas. | Registrar paquetes oficiales comprobados; verificar los instalados y habilitación por banco. |
| N02 | P0 | NequiParser, NuParser y CajaSocialParser sin paquetes/reglas: UNVALIDATED_FORMAT. | Incorporar reglas por banco y tipo de alerta, respaldadas por muestras reales anonimizadas. |
| N03 | P0 | PendingReview se descarta sin persistir; notificaciones perdidas. | Persistir candidatos financieros seguros en una bandeja pendiente y permitir revisión/reprocesamiento. |
| N04 | P0 | AutomationRepository devuelve null ante múltiples cuentas; también puede faltar una cuenta. | Resolver por producto/referencia fiable; conservar eventos ambiguos o sin cuenta para asignación manual. |
| N05 | P0 | El evento transactionsChanged no se emite para pendientes guardados; servicio desconectado pese a permiso activo. | Actualizar UI tras commit; solicitar reconexión controlada y mostrar estado real. |
| U01 | P0 | Onboarding: doble toggle (ion-item click + ion-checkbox ionChange), mensajes estáticos y falta de aviso de cuentas. | Un único manejador por cambio; estados, navegación y acciones contextuales. |
| U02 | P1 | Onboarding omitido en primer uso y sin retorno claro desde ajustes/resumen. | Guiar primera configuración sin bloquear modo manual; añadir retorno contextual. |
| U03 | P1 | Crear movimiento sin cuenta no ofrece una solución clara. | Estado vacío con acceso a crear cuenta. |
| U04 | P1 | Anulación de movimientos con un toque, sin confirmación. | Confirmar antes de anular e indicar impacto sobre saldos. |
| U05 | P1 | ImportsPage/ReconciliationPage: feedback de carga, éxito y errores insuficiente. | Mostrar progreso, errores accionables y resultado; prevenir doble envío. |
| U06 | P1 | TransactionsPage: categorías sin filtrar por tipo; edición puede reemplazar hora original por 17:00Z. | Filtrar categorías compatibles; preservar hora y zona si no se editan. |
| U07 | P1 | SettingsPage: reglas muestran IDs internos y no reaccionan a cambios. | Mostrar nombres legibles, refrescar tras cambios; permitir gestión prevista en plan. |
| U08 | P1 | Pendientes y transferencias sugeridas poco visibles; falta actualización manual. | Contadores y acceso directo a revisión; refrescar consultas. |
| U09 | P1 | Dashboard vacío con siete tarjetas en cero y sin orientación. | Mostrar CTA inicial hacia cuentas y configuración automática. |
| D01 | P1 | Cifras COP desbordan KPIs de tres columnas en 360 px. | Reorganizar columnas y ajustar cifras sin truncar información relevante. |
| D02 | P1 | Filas de cuentas y movimientos congestionadas por acciones laterales. | Priorizar nombre/monto, usar acciones secundarias compactas y permitir salto de línea. |
| D03 | P1 | Montos en inputs de texto sin teclado numérico apropiado. | inputmode decimal y validación COP según reglas monetarias. |
| D04 | P2 | Inputs de archivos nativos sin integrar y términos técnicos visibles. | Selector accesible con estado de archivo; reemplazar jerga por lenguaje de usuario. |
| D05 | P2 | Márgenes, radios y contenedores inconsistentes. | Unificar estilos Ionic y espaciado; verificar tamaños móviles. |
| D06 | P2 | Selectores de iconos/colores sin previsualización. | Mostrar muestras visuales y nombres accesibles. |
| D07 | P2 | Modo oscuro sin soporte y meses en minúscula donde no corresponde al diseño. | Revisar tema, contraste y consistencia de etiquetas; no cambiar convenciones lingüísticas sin motivo. |

P0 bloquea el registro correcto; P1 afecta uso y exactitud; P2 es pulido visual. Ejecutar ahora N01–N05 y U01, más el retorno/CTA de onboarding estrictamente necesarios para activar la captura. Documentar los demás, no implementarlos en esta intervención.

## 3. Diagnóstico y corrección indispensable

El permiso de Android solo permite recibir notificaciones. No indica que la app bancaria esté autorizada, que exista un parser funcional ni que el movimiento pueda asignarse a una cuenta. No eliminar el mensaje pendiente cambiando únicamente una etiqueta o devolviendo VERIFIED artificialmente.

### 3.1. Validar paquetes en Android

| Banco | ID de Google Play comprobado (23/12/2026) |
|---|---|
| Nequi | com.nequi.MobileApp |
| Nu Colombia | com.nu.production |
| Banco Caja Social | com.bcs.retail |

**Corrección del informe original:** este proponía co.com.bancocajasocial para Caja Social. La ficha pública consultada utiliza com.bcs.retail; no habilitar el ID anterior sin evidencia independiente. Los otros dos coinciden con las fichas consultadas.

Con el celular conectado por USB y depuración autorizada, comprobar desde PowerShell:

```powershell
adb devices
adb shell getprop ro.build.version.release
adb shell pm list packages | findstr /I "nequi com.nu.production com.bcs.retail cajasocial"
```

Contrastar los IDs con las apps instaladas desde su fuente oficial. Esta comprobación no valida el formato de las alertas. Usar un único registro de paquetes compartido por filtro y parsers; no permitir coincidencias por nombre visible ni paquetes ajenos.

### 3.2. Captura y reconexión

Archivos: AuthorizedBankRegistry.kt, NotificationFilter.kt, BankNotificationListenerService.kt, NotificationProcessor.kt y FinanceBridgePlugin.kt.

- Verificar permiso y estado connected por separado. Consultar y actualizar al regresar a la app; usar requestRebind(ComponentName) de forma controlada cuando proceda, sin bucles. Esperar onListenerConnected antes de operar con eventos.
- Validar paquete y banco habilitado antes de leer/persistir contenido. Descartar OTP, claves, mensajes de autenticación, publicidad y apps no autorizadas; jamás registrar su contenido en logs.
- Extraer título, texto expandido, texto normal y líneas (EXTRA_TEXT_LINES); evitar concatenar resúmenes agrupados como si fueran una sola transacción. No contar actualizaciones repetidas de una notificación como compras nuevas.
- Usar procesamiento serializado/fuera del hilo de UI, persistencia cifrada e idempotencia. Tras reconexión se pueden evaluar notificaciones aún activas, no recuperar arbitrariamente historial eliminado. Evitar duplicarlas.
- Emitir actualización tras una escritura exitosa, también en pendientes; refrescar al reanudar interfaz. Añadir diagnóstico local sin texto financiero sensible: estado, última recepción, último resultado y conteos/motivos de descarte y pendientes por banco.

### 3.3. Parsers reales, no reglas inventadas

Archivos: BankNotificationParser.kt, BankParserRegistry.kt, NequiParser.kt, NuParser.kt, CajaSocialParser.kt, CopAmountParser y docs/bank-integrations.md.

1. Recopilar ejemplos reales anonimizados por banco/producto: paquete, versión Android/app, título, texto y tipo de movimiento esperado. Ocultar nombres, identificadores, cuentas completas y referencias privadas; conservar estructura del texto, puntuación y montos ficticios equivalentes. No recolectar OTP.
2. Usar los ejemplos como fixtures; implementar reglas específicas para ingresos/abonos, compras/envíos/retiros, rendimientos, comisiones, devoluciones/reversos, rechazos y pagos de tarjetas según evidencia real. No afirmar que estas categorías se notifican en todos los bancos.
3. Normalizar Unicode, espacios, tildes y separadores COP. Diferenciar monto de la operación frente a saldo disponible, deuda, cuota u otros números. Ejemplo sintético: $85.000 = 8500000 centavos. Usar Long, no float; respetar moneda y fecha, representar origen de fecha estimada si solo existe hora de publicación.
4. Reconocer primero rechazos, cancelaciones y mensajes no financieros. No interpretar una solicitud de pago como operación realizada.
5. Solo confirmar cuando una regla validada extraiga de manera inequívoca monto, dirección, cuenta y estado de éxito (y moneda). Si clasifica con certeza el movimiento pero no su categoría, usar categoría no asignada, sin inventar datos.
6. **Prohibido usar DEBIT por defecto** para toda alerta con monto. El fallback debe crear un candidato para revisión cuando haya evidencia de evento financiero; conservar dirección desconocida si no puede inferirse. No confirmar por coincidencia de una palabra o monto.
7. Identificar devoluciones y pagos de tarjeta según producto y contexto; transferencias propias solo con evidencia de ambas cuentas o confirmación. No duplicar gastos/ingresos ni revertir movimientos incorrectos.

### 3.4. Persistir sin inventar cuentas ni movimientos

Archivos: AutomationRepository.kt, RoomFinanceRepository.kt, entidades/DAO/migraciones y FinanceBridge.

- Resolver cuenta por banco habilitado y producto compatible; si hay varias, utilizar últimos dígitos/referencia enmascarada o asociación fiable configurada. Si existe una sola cuenta, asignarla solo si no hay evidencia de que corresponde a otro producto.
- Si no hay cuenta, hay varias coincidencias o faltan monto/dirección/estado, guardar un candidato pendiente sin afectar saldos. **No asignar la primera cuenta activa arbitrariamente.**
- Reutilizar la estructura segura existente para pendientes si admite datos incompletos. Si transactions exige account_id, direction y amount no nulos y no existe almacenamiento apto, proponer al usuario una bandeja separada de eventos pendientes con migración Room versionada; no forzar registros ficticios ni ampliar esquema sin aprobación.
- Guardar metadatos y contenido financiero mínimo redactado en BD cifrada; no almacenar notificaciones sensibles completas. Permitir revisar, asignar, corregir, confirmar, descartar o reprocesar con reglas nuevas. Confirmación debe crear/vincular el movimiento y marcar el candidato resuelto en una transacción atómica.
- Deduplicar por identidad fiable de evento/origen y referencia bancaria+cuenta, y sugerir revisión si solo coinciden monto/fecha/descripción. No deduplicar exclusivamente por texto/monto; preservar dos operaciones reales iguales. Evitar dobles ingresos/gastos al reimportar extractos o reintentar.
- Alertas rechazadas/reversadas/pendientes y candidatos sin confirmar no cambian saldos. Los movimientos anteriores descartados no pueden recuperarse si la notificación ya desapareció; usar extractos existentes para conciliación.

## 4. UX del registro automático

Archivos: onboarding.page.ts, finance-bridge.plugin.ts, finance-bridge.service.ts y componentes afectados por la revisión.

- Distinguir estados: permiso no concedido; concedido pero desconectado; conectado; banco desactivado; paquete no comprobado/instalado; sin cuenta compatible; sin formatos validados; captura lista para formatos validados; último evento pendiente/error.
- Mostrar «Permiso concedido» al otorgarlo y «Captura automática activa» solo cuando el listener esté conectado y banco/formatos correspondientes estén configurados y validados. Indicar cobertura parcial y último resultado; no marcar toda la entidad verificada por un solo tipo de alerta.
- Quitar doble manejo del checkbox; una interacción cambia el estado una vez. Si hay permiso, botón principal «Ir al resumen» y secundario «Ajustes de notificaciones»; si no, «Habilitar acceso» y «Continuar en modo manual».
- Si faltan cuentas, ofrecer «Crear cuenta». Si hay pendientes, ofrecer «Revisar pendientes» con contador y motivos legibles (formato desconocido, cuenta por asignar, monto ambiguo).
- Añadir retorno desde configuración y feedback de reconexión/resultado; preservar registro manual.
- Fallback web: identificar explícitamente como simulación; no usar VERIFIED como si hubiera conexión real Android. Mantener estados de ensayo separados de estados operativos.
- No aplicar el rediseño general ni cambios de P1/P2 no necesarios para el flujo actual.

## 5. Pruebas y criterios de cierre

**Automatizadas (fixtures sintéticos identificados y muestras reales anonimizadas):**
- Paquetes oficiales y bancos desactivados; paquetes ajenos y OTP descartados antes de persistir.
- Texto extendido/líneas y agrupaciones; montos con separadores COP, múltiples montos, fecha y moneda; ingresos, gastos, rechazos, devoluciones y pagos según formatos realmente disponibles.
- Mensaje desconocido o sin monto/dirección → candidato pendiente sin saldo; cero cuentas/múltiples cuentas → revisar, sin pérdida ni cuenta inventada.
- Evento repetido, actualizado y reimportado → una transacción cuando identidad fiable; dos compras iguales legítimas → dos; fallo de escritura → rollback.
- Pago de tarjeta y transferencia propia no duplican gastos/ingresos; solo confirmados alteran indicadores.
- UI diferencia permiso/servicio/formatos; toggle único; actualización tras guardar pendientes; web no finge conexión.

```powershell
npm test
npm run build
npx cap sync android
cd android
.\gradlew.bat testDebugUnitTest assembleDebug
```

Ejecutar también pruebas Room/instrumentación en dispositivo para el flujo cifrado y persistencia; los tests JVM y el build no prueban por sí solos el funcionamiento real.

**Validación manual:**
1. Instalar APK de depuración en Android sin eliminar datos previos; verificar permiso y conexión. No cargar datos sensibles hasta validar protección y persistencia.
2. Comprobar una cuenta por banco y, si corresponde, varias de Nu (ahorro/tarjeta). Recibir alertas de operaciones habituales sin realizar transacciones innecesarias.
3. Verificar que una alerta reconocida se registra automáticamente y actualiza saldo/dashboard sin intervención. Una ambigua aparece en pendientes con motivo y no altera saldos.
4. Corregir/asignar un pendiente y confirmar; reintentar la misma alerta sin duplicar. Cerrar interfaz, reabrir, reiniciar/desbloquear y probar offline; revocar permiso y verificar aviso.
5. Comparar resultados con movimientos/ extractos reales y probar por separado Nequi, Nu y Caja Social. Registrar cobertura, fallos y tipo de alerta realmente probado. Si el banco no emite una notificación utilizable, documentar limitación y conservar importación de extractos como complemento.

**Cierre:** no declarar el registro automático resuelto para un banco sin al menos una validación real de extremo a extremo y pruebas de las reglas correspondientes. Entregar informe, APK de prueba, cambios por archivo, pruebas ejecutadas y pendientes honestos. No hacer git push ni publicar. Mantener hallazgos P1/P2 como backlog.

## 6. Fuentes públicas verificadas

- Nequi: https://play.google.com/store/apps/details?id=com.nequi.MobileApp
- Nu: https://play.google.com/store/apps/details?id=com.nu.production&gl=CO
- Banco Caja Social: https://play.google.com/store/apps/details?id=com.bcs.retail
- Android NotificationListenerService: https://developer.android.com/reference/android/service/notification/NotificationListenerService
- Android Notification (extras de texto): https://developer.android.com/reference/android/app/Notification

Los IDs publicados no sustituyen las muestras reales. La auditoría de código/UI procede del informe adjunto, no de una inspección directa.
