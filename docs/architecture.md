# Arquitectura — Personal Finance v1.1.0

Arquitectura **local-first**, **100 % offline** y sin backend externo.

## Flujo de datos

```text
Notificaciones Android / SMS (BCS)   Comprobantes imagen (ACTION_SEND)   Extractos (CSV / PDF* / XLSX*)
               │                                     │                                 │
               ▼                                     ▼                                 ▼
 NotificationFilter + Parsers          ReceiptOcrProcessor (ML Kit offline)   StatementImportService
               │                                     │                                 │
               └──────────────────┬──────────────────┴─────────────────────────────────┘
                                  ▼
               MovementPipeline / Bandeja cifrada /pending
        (normalizar · validar · deduplicar SHA-256 · clasificar · transferir)
                                  │
                                  ▼
              Room / SQLite v3 cifrado con SQLCipher 4.6.1
                (clave AES-256-GCM en Android Keystore)
                                  │
                                  ▼
                Plugin Capacitor FinanceBridgePlugin
                                  │
                                  ▼
                 Angular 20 + Ionic 8 + Signals/RxJS
      (Onboarding · Pendientes · Resumen · Cuentas · Movimientos ·
       Categorías · Transferencias · Importaciones · Conciliación · Más)
```
*(\*PDF y XLSX permanecen deshabilitados de forma segura hasta validar extractos reales anonimizados).*

## Principio de propiedad
- **Kotlin** es propietario único de la captura nativa, el OCR local de comprobantes, la persistencia cifrada, las agregaciones SQL, la deduplicación, la clasificación por reglas, la detección de transferencias, la importación de extractos, la conciliación guiada y todos los cálculos monetarios y de resumen anual de ingresos (enteros `Long` en centavos).
- **Angular/Ionic** no accede directamente a SQLite ni ejecuta lógica financiera paralela en producción: consume exclusivamente `FinanceBridge` (y utiliza `FinanceBridgeWeb` con paridad funcional solo para desarrollo en navegador y pruebas unitarias Vitest).

## Política de códigos de banco en comprobantes OCR
- Las cuentas del usuario pertenecen a los bancos soportados (`NEQUI`, `NU`, `CAJA_SOCIAL`).
- Al compartir una imagen de comprobante (`ACTION_SEND` `image/*`), `ReceiptTextParser` puede identificar un banco emisor externo (`BANCOLOMBIA`, `DAVIPLATA`, `DAVIVIENDA`, `OTHER`, etc.) en `pending_notification_events.bank_code` solo como metadato informativo para revisión manual en `/pending`, donde el usuario asigna explícitamente la cuenta propia activa afectada antes de confirmar el movimiento.
