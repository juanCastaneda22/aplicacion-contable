# Plan de pruebas — Personal Finance v1.0.0

| Componente | Herramienta | Estado |
| --- | --- | --- |
| Filtro de notificaciones y servicio | JUnit (`NotificationFilterTest`, `NotificationProcessorTest`) | Ejecutado y aprobado |
| Parsers bancarios y `CopAmountParser` | JUnit (`BankParsersTest`) | Ejecutado (fixtures sintéticas; muestras reales pendientes) |
| Motor financiero (`FinancialCalculator`) | JUnit (`FinancialCalculatorTest`) | Ejecutado y aprobado |
| Repositorio y CRUD base | JUnit (`FinanceRepositoryTest`) | Ejecutado y aprobado |
| Deduplicación 3 niveles / SHA-256 | JUnit (`DeduplicationEngineTest`) | Ejecutado |
| Clasificación automática por reglas | JUnit (`ClassificationEngineTest`) | Ejecutado |
| Transferencias propias y pagos de tarjeta | JUnit (`TransferDetectorTest`) | Ejecutado |
| Pipeline idempotente | JUnit (`MovementPipelineTest`) | Ejecutado |
| Importación CSV / PDF / XLSX (vista previa y hash) | JUnit (`StatementImportTest`) | Ejecutado (PDF/XLSX pendientes de muestras reales) |
| Conciliación bancaria | JUnit (`ReconciliationServiceTest`) | Ejecutado |
| Servicio Angular y puente nativo | Vitest (`finance-bridge.service.spec.ts`) | Ejecutado |
| Utilidades COP y `America/Bogota` | Vitest (`format.utils.spec.ts`) | Ejecutado |
| Pantallas Ionic (Onboarding, Cuentas, Movimientos, Categorías, Dashboard, Transferencias, Importaciones, Conciliación) | Vitest + Angular TestBed | Ejecutado |
| Base de datos cifrada sin clave / reconexión tras reinicio / permisos | Dispositivo físico Android | Pendiente de validación en celular real |
| E2E web Playwright | Playwright | Pendiente (no instalado en entorno local) |

## Pendientes de validación real
1. Versión exacta de Android del dispositivo físico.
2. `packageName` oficiales y muestras anonimizadas de notificaciones de Nequi, Nu y Banco Caja Social.
3. Extractos PDF/XLSX reales anonimizados de los tres bancos.
4. Verificación en dispositivo físico de apertura de `.db` sin clave, revocación de permisos y reconexión tras reinicio/desbloqueo.
