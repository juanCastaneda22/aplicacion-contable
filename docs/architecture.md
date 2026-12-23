# Arquitectura — Personal Finance v1.0.0

Arquitectura **local-first**, **offline** y sin backend externo.

## Flujo de datos

```text
Notificaciones Android (Nequi / Nu / BCS)   Extractos (CSV / PDF / XLSX)
                 │                                       │
                 ▼                                       ▼
   NotificationFilter + BankParserRegistry      StatementImportService
                 │                                       │
                 └──────────────────┬────────────────────┘
                                    ▼
                 MovementPipeline (normalizar · validar ·
                  deduplicar SHA-256 · clasificar · transferir)
                                    │
                                    ▼
                Room / SQLite cifrado con SQLCipher 4.6.1
                  (clave AES-256-GCM en Android Keystore)
                                    │
                                    ▼
                  Plugin Capacitor FinanceBridgePlugin
                                    │
                                    ▼
                   Angular 20 + Ionic 8 + Signals/RxJS
        (Onboarding · Dashboard · Cuentas · Movimientos · Categorías ·
             Transferencias · Importaciones · Conciliación · Ajustes)
```

## Principio de propiedad
- **Kotlin** es propietario único de la captura nativa, la persistencia cifrada, la deduplicación, la clasificación por reglas, la detección de transferencias, la importación de extractos, la conciliación y todos los cálculos monetarios (enteros `Long` en centavos).
- **Angular/Ionic** no accede directamente a SQLite ni ejecuta lógica financiera paralela: consume exclusivamente `FinanceBridge`.
