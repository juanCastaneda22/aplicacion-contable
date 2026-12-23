# Análisis de la aplicación y mejoras recomendadas

Fecha: 2026-12-23

## Contexto

Personal Finance es una app Android **local-first y offline** que registra los movimientos de **Nequi**, **Nu** y **Banco Caja Social** a partir de notificaciones. Su arquitectura es: notificaciones/extractos → filtros y parsers Kotlin → motor financiero → Room/SQLite cifrado (SQLCipher + Keystore) → plugin Capacitor `FinanceBridge` → Angular/Ionic.

La estructura está bien armada, pero el objetivo principal (registro automático) todavía no se cumple.

## Brecha principal: el registro automático aún no es automático

`NequiParser`, `NuParser` y `CajaSocialParser` siguen con **cero reglas validadas**. Hoy todo pasa por sugerencias y confirmación manual. Los ejemplos de Nequi y Nu usados hasta ahora son heurísticas, no formatos verificados con muestras reales.

Acciones que más acercan la app a su idea:

1. **Reunir muestras reales anonimizadas** por banco: una entrada, una salida, una compra y un rechazo. Con ellas se escriben reglas validadas con pruebas.
2. **Modo local de captura de muestras** que muestre la estructura de la notificación con datos ofuscados, sin guardar ni enviar nada. Requiere aprobación porque es una adición.
3. **Modo de confianza alta:** registrar sin intervención solo cuando el formato esté validado y no haya ambigüedad de cuenta.

## Riesgos

| Prioridad | Tema | Por qué importa |
| --- | --- | --- |
| Alta | Sin respaldo ni exportación | La clave de la base de datos está en Android Keystore y `allowBackup=false`. Cambiar de celular, resetearlo o desinstalar implica perder todo el historial. El plan dejó "exportación" fuera de alcance, pero un respaldo cifrado es distinto de un reporte. Requiere decisión. |
| Alta | Fiabilidad del servicio de notificaciones | Samsung y Xiaomi suelen detener servicios en segundo plano. Falta una guía para excluir la app del ahorro de batería y un indicador de "última notificación recibida". |
| Media | Prueba de migración débil | `DatabaseMigration1To2Test` valida el SQL con una base simulada, no con `MigrationTestHelper` sobre Room real. La conservación de datos se comprobó instalando sobre el dispositivo, pero falta la prueba automática. |
| Media | Fechas en UTC | `Resumen` y las fechas por defecto de formularios usan UTC. Después de las 7 p. m. (Bogotá) del último día del mes, el Resumen puede mostrar el mes siguiente. |
| Media | Rendimiento al crecer | Al llegar cada notificación se cargan todas las transacciones (`getAll()`) para deduplicar. Con años de historial será lento. Conviene consultas indexadas por cuenta, monto y rango de fechas. |
| Baja | Versión y documentación | `versionCode` sigue en 1 y el `README` está desactualizado. |

## Mejoras dentro del alcance original

- **Bandeja de pendientes propia** en una ruta `/pending`, separada de "Bancos y notificaciones".
- **Indicador de salud de captura:** última notificación recibida, estado del servicio y aviso si lleva días sin capturar.
- **Conciliación guiada:** al detectar una diferencia, sugerir los movimientos probables que faltan o están duplicados.
- **Importación PDF/XLSX** cuando se aporten extractos anonimizados.
- **Reglas de clasificación editables** (hoy son solo lectura).
- **Pruebas de extremo a extremo en dispositivo** del flujo notificación → revisar → registrar.

## Mejoras fuera del alcance original (requieren aprobación)

El plan las excluyó; se listan como posible siguiente fase.

- Respaldo y exportación cifrada.
- Bloqueo biométrico o PIN de la app.
- Ciclo de la tarjeta de crédito: fecha de corte y de pago, cuotas e intereses. Hoy solo se modela la deuda.
- Presupuestos por categoría, metas de ahorro y detección de suscripciones recurrentes.

## Orden sugerido

1. Conseguir las muestras reales.
2. Decidir sobre el respaldo cifrado.
3. Añadir el indicador de salud de captura y la guía de batería.
4. Corregir las fechas UTC y optimizar las consultas de deduplicación.
5. Crear la bandeja de pendientes y la prueba de migración real.
