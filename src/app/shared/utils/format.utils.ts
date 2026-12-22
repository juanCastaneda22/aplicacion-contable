import { BankCode, AccountType, TransactionStatus, TransactionType } from '../../core/models/finance.models';

/**
 * Formats integer centavos (minor units) as Colombian Pesos (COP).
 * Example: 8500000 -> "$85.000", -500000 -> "-$5.000"
 */
export function formatCopMinor(amountMinor: number): string {
  const isNegative = amountMinor < 0;
  const absMajor = Math.abs(amountMinor) / 100;
  const hasCents = Math.abs(Math.trunc(amountMinor)) % 100 !== 0;
  const formatted = new Intl.NumberFormat('es-CO', {
    minimumFractionDigits: hasCents ? 2 : 0,
    maximumFractionDigits: hasCents ? 2 : 0,
  }).format(absMajor);
  return `${isNegative ? '−' : ''}$${formatted}`;
}

/**
 * Parses a COP major-unit user input into integer centavos (minor units).
 * Throws if invalid or negative when allowNegative is false.
 */
export function parseCopToMinor(input: string | number, allowNegative = false): number {
  const raw = typeof input === 'number' ? String(input) : input.replace(/[$\s]/g, '');
  if (!raw) throw new Error('Ingresa un monto válido');

  // Support Colombian thousands dot and decimal comma, or standard dot decimal.
  let normalized = raw;
  if (raw.includes(',') && raw.includes('.')) {
    normalized = raw.replace(/\./g, '').replace(',', '.');
  } else if (raw.includes(',')) {
    normalized = raw.replace(',', '.');
  } else if (/^-?\d{1,3}(\.\d{3})+$/.test(raw)) {
    normalized = raw.replace(/\./g, '');
  }

  const parsed = Number(normalized);
  if (!Number.isFinite(parsed)) {
    throw new Error('Monto inválido');
  }
  const minor = Math.round(parsed * 100);
  if (!allowNegative && minor < 0) {
    throw new Error('El monto no puede ser negativo');
  }
  return minor;
}

export function formatBogotaDate(utcMillis: number): string {
  return new Intl.DateTimeFormat('es-CO', {
    timeZone: 'America/Bogota',
    year: 'numeric',
    month: 'short',
    day: '2-digit',
  }).format(new Date(utcMillis));
}

export function formatBogotaDateTime(utcMillis: number): string {
  return new Intl.DateTimeFormat('es-CO', {
    timeZone: 'America/Bogota',
    year: 'numeric',
    month: 'short',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(utcMillis));
}

export function toDateInputValue(utcMillis: number): string {
  const d = new Date(utcMillis);
  return `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}-${String(d.getUTCDate()).padStart(2, '0')}`;
}

export function bankLabel(code?: BankCode | string | null): string {
  switch (code) {
    case 'NEQUI':
      return 'Nequi';
    case 'NU':
      return 'Nu';
    case 'CAJA_SOCIAL':
      return 'Banco Caja Social';
    default:
      return code ?? 'Banco';
  }
}

export function accountTypeLabel(type: AccountType): string {
  switch (type) {
    case 'SAVINGS':
      return 'Cuenta de ahorros';
    case 'DEPOSIT':
      return 'Depósito personal';
    case 'CREDIT_CARD':
      return 'Tarjeta de crédito';
  }
}

export function transactionTypeLabel(type: TransactionType): string {
  switch (type) {
    case 'INCOME':
      return 'Ingreso';
    case 'EXPENSE':
      return 'Gasto';
    case 'TRANSFER':
      return 'Transferencia';
    case 'REFUND':
      return 'Devolución';
    case 'ADJUSTMENT':
      return 'Ajuste';
  }
}

export function transactionStatusLabel(status: TransactionStatus): string {
  switch (status) {
    case 'CONFIRMED':
      return 'Confirmado';
    case 'PENDING':
      return 'Pendiente';
    case 'REVERSED':
      return 'Anulado / Reversado';
    case 'REJECTED':
      return 'Rechazado';
  }
}

export function sourceTypeLabel(sourceType: string): string {
  switch (sourceType.toUpperCase()) {
    case 'MANUAL':
      return 'Manual';
    case 'NOTIFICATION':
      return 'Notificación';
    case 'IMPORT_CSV':
      return 'Extracto CSV';
    case 'IMPORT_PDF':
      return 'Extracto PDF';
    case 'IMPORT_XLSX':
      return 'Extracto XLSX';
    case 'RECONCILIATION':
      return 'Conciliación';
    default:
      return sourceType;
  }
}

export function monthBoundsUtc(year: number, monthZeroIndexed: number): { fromUtcMillis: number; toUtcMillis: number } {
  // America/Bogota is UTC-5 year-round (no DST).
  const fromUtcMillis = Date.UTC(year, monthZeroIndexed, 1, 5, 0, 0, 0);
  const toUtcMillis = Date.UTC(year, monthZeroIndexed + 1, 1, 4, 59, 59, 999);
  return { fromUtcMillis, toUtcMillis };
}
