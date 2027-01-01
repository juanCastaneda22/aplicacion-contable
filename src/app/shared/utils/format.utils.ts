import { BankCode, AccountType, TransactionStatus, TransactionType } from '../../core/models/finance.models';

/**
 * Exact integer half-up calculation for Colombia's 4x1000 (GMF, 0.4%) tax in minor units (centavos COP).
 */
export function computeGmfMinor(amountMinor: number): number {
  const safe = Math.trunc(amountMinor);
  if (safe <= 0) return 0;
  return Math.floor((safe * 4 + 500) / 1000);
}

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

export function bogotaDateParts(utcMillis: number): { year: number; month: number; day: number } {
  // America/Bogota is UTC-5 year-round (no DST).
  const bogota = new Date(utcMillis - 5 * 60 * 60 * 1000);
  return {
    year: bogota.getUTCFullYear(),
    month: bogota.getUTCMonth(), // 0-indexed
    day: bogota.getUTCDate(),
  };
}

export function bogotaCurrentYearMonth(nowMillis: number = Date.now()): { year: number; month: number } {
  const { year, month } = bogotaDateParts(nowMillis);
  return { year, month };
}

export function toDateInputValue(utcMillis: number): string {
  const { year, month, day } = bogotaDateParts(utcMillis);
  return `${year}-${String(month + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

export function bankLabel(code?: BankCode | string | null): string {
  switch ((code ?? '').toUpperCase()) {
    case 'NEQUI':
      return 'Nequi';
    case 'NU':
      return 'Nu';
    case 'CAJA_SOCIAL':
      return 'Banco Caja Social';
    case 'CASH':
      return 'Efectivo';
    case 'GOOGLE_WALLET':
      return 'Google Wallet';
    case 'OTHER':
      return 'Banco no identificado';
    case 'BANCOLOMBIA':
      return 'Bancolombia';
    case 'DAVIPLATA':
      return 'Daviplata';
    case 'DAVIVIENDA':
      return 'Davivienda';
    case 'BBVA':
      return 'BBVA';
    case 'BANCO_DE_BOGOTA':
      return 'Banco de Bogotá';
    case 'BANCO_OCCIDENTE':
      return 'Banco de Occidente';
    case 'BANCO_POPULAR':
      return 'Banco Popular';
    case 'AV_VILLAS':
      return 'Banco AV Villas';
    case 'SCOTIABANK':
      return 'Scotiabank Colpatria';
    case 'LULO':
      return 'Lulo Bank';
    case 'FALABELLA':
      return 'Banco Falabella';
    case 'ITAU':
      return 'Itaú';
    case 'BANCO_AGRARIO':
      return 'Banco Agrario';
    case 'RAPPIPAY':
      return 'RappiPay';
    case 'MOVII':
      return 'Movii';
    case 'DALE':
      return 'dale!';
    case 'UALA':
      return 'Ualá';
    case 'BRE_B':
      return 'Bre-B';
    default:
      return code || 'Banco';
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
    case 'CASH':
      return 'Efectivo';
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
    case 'NOTIFICATION_ASSISTED':
      return 'Notificación asistida';
    case 'SMS':
      return 'SMS';
    case 'SMS_ASSISTED':
      return 'SMS asistido';
    case 'RECEIPT_IMAGE':
      return 'Comprobante en imagen';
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

/**
 * Formats account + bank name without repeating identical labels like "Nequi (Nequi)".
 */
export function accountDisplayLabel(accountName?: string | null, bankCode?: BankCode | string | null): string {
  return formatAccountLabel(accountName, bankCode);
}

/**
 * Formats account + bank name without repeating identical labels.
 * - ("Nequi", "NEQUI") -> "Nequi"
 * - ("Cuenta Nómina", "CAJA_SOCIAL") -> "Cuenta Nómina · Banco Caja Social"
 */
export function formatAccountLabel(accountName?: string | null, bankCode?: BankCode | string | null): string {
  const name = accountName?.trim() || 'Cuenta';
  const bank = bankCode ? bankLabel(bankCode) : '';
  if (!bank) return name;
  if (name.toLowerCase().includes(bank.toLowerCase())) return name;
  return `${name} · ${bank}`;
}

export function bankShortCode(code?: BankCode | string | null): string {
  switch ((code ?? '').toUpperCase()) {
    case 'NEQUI':
      return 'N';
    case 'NU':
      return 'nu';
    case 'CAJA_SOCIAL':
      return 'BCS';
    case 'CASH':
      return '$';
    case 'GOOGLE_WALLET':
      return 'GW';
    case 'OTHER':
      return '?';
    default:
      return (code ?? 'B').slice(0, 2).toUpperCase();
  }
}

export function priorityLabel(priority: number): string {
  if (priority >= 95) return 'Alta';
  if (priority >= 80) return 'Media';
  return 'Baja';
}

/**
 * Cleans verbose bank notification titles/bodies into concise human titles.
 * Keeps the raw text untouched for the detail sheet modal.
 */
export function cleanTransactionTitle(raw: string, bankCode?: BankCode | string | null): string {
  const trimmed = (raw ?? '').trim();
  if (!trimmed) {
    return bankCode ? `Movimiento ${bankLabel(bankCode)}` : 'Movimiento';
  }

  // Remove emojis and decorative pictographs.
  const withoutEmojis = trimmed
    .replace(/[\u{1F300}-\u{1FAFF}\u{2600}-\u{27BF}\u{FE0F}]/gu, '')
    .replace(/\s+/g, ' ')
    .trim();

  const lower = withoutEmojis.toLowerCase();

  // Handle common verbose Nequi/Nu notification patterns.
  if (lower.includes('tu plata llegó con éxito') || lower.includes('envío exitoso, la plata ya está en el nequi destino')) {
    return 'Envío por Nequi';
  }
  const sentToMatch = withoutEmojis.match(/([A-Za-zÁÉÍÓÚáéíóúÑñÜü]{2,}(?:\s+[A-Za-zÁÉÍÓÚáéíóúÑñÜü]{2,}){0,2})\s+te\s+envi[oó]/i);
  if (sentToMatch) {
    return `Ingreso de ${sentToMatch[1].trim()}`;
  }

  // If composed with " | ", keep the more descriptive segment.
  const parts = withoutEmojis.split('|').map((p) => p.trim()).filter((p) => p.length > 0);
  const candidate = parts.length > 1 ? parts[parts.length - 1] : withoutEmojis;
  return candidate.replace(/[¡!]+/g, '').trim() || trimmed;
}

/**
 * Formats a user-typed COP input with live thousands separators (e.g. "50000" -> "50.000").
 */
export function formatCopInputMask(raw: string): string {
  if (!raw) return '';
  const cleaned = raw.replace(/[^0-9,]/g, '');
  if (!cleaned) return '';
  const commaIdx = cleaned.indexOf(',');
  const intPartRaw = commaIdx >= 0 ? cleaned.slice(0, commaIdx) : cleaned;
  const fracPart = commaIdx >= 0 ? cleaned.slice(commaIdx + 1).replace(/,/g, '').slice(0, 2) : null;
  const intDigits = intPartRaw.replace(/^0+(?=\d)/, '');
  const formattedInt = intDigits.replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return fracPart !== null ? `${formattedInt || '0'},${fracPart}` : formattedInt;
}

/**
 * Formats COP minor units into compact axis labels (e.g. $0, $500k, $1,5M).
 */
export function formatCompactCop(majorValue: number): string {
  const abs = Math.abs(majorValue);
  const sign = majorValue < 0 ? '-' : '';
  if (abs === 0) return '$0';
  if (abs >= 1_000_000) {
    const m = abs / 1_000_000;
    const text = Number.isInteger(m) ? String(m) : m.toFixed(1).replace('.', ',');
    return `${sign}$${text}M`;
  }
  if (abs >= 1_000) {
    const k = Math.round(abs / 1_000);
    return `${sign}$${k}k`;
  }
  return `${sign}$${Math.round(abs)}`;
}

export function formatBogotaTime(utcMillis: number): string {
  return new Intl.DateTimeFormat('es-CO', {
    timeZone: 'America/Bogota',
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(utcMillis));
}

export function formatRelativeDayHeader(utcMillis: number, nowMillis: number = Date.now()): string {
  const dayKey = (ms: number) =>
    new Intl.DateTimeFormat('en-CA', {
      timeZone: 'America/Bogota',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
    }).format(new Date(ms));

  const targetKey = dayKey(utcMillis);
  const todayKey = dayKey(nowMillis);
  const yesterdayKey = dayKey(nowMillis - 86_400_000);

  const shortDate = new Intl.DateTimeFormat('es-CO', {
    timeZone: 'America/Bogota',
    day: 'numeric',
    month: 'short',
  }).format(new Date(utcMillis));

  if (targetKey === todayKey) return `Hoy · ${shortDate}`;
  if (targetKey === yesterdayKey) return `Ayer · ${shortDate}`;

  return new Intl.DateTimeFormat('es-CO', {
    timeZone: 'America/Bogota',
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  }).format(new Date(utcMillis));
}

export function monthBoundsUtc(year: number, monthZeroIndexed: number): { fromUtcMillis: number; toUtcMillis: number } {
  // America/Bogota is UTC-5 year-round (no DST).
  const fromUtcMillis = Date.UTC(year, monthZeroIndexed, 1, 5, 0, 0, 0);
  const toUtcMillis = Date.UTC(year, monthZeroIndexed + 1, 1, 4, 59, 59, 999);
  return { fromUtcMillis, toUtcMillis };
}

export function bogotaStartOfDayUtc(dateStr: string): number {
  return Date.parse(`${dateStr}T00:00:00.000-05:00`);
}

export function bogotaEndOfDayUtc(dateStr: string): number {
  return Date.parse(`${dateStr}T23:59:59.999-05:00`);
}

export function taxYearBoundsUtc(taxYear: number): { fromUtcMillis: number; toUtcMillis: number } {
  const fromUtcMillis = Date.UTC(taxYear, 0, 1, 5, 0, 0, 0);
  const toUtcMillis = Date.UTC(taxYear + 1, 0, 1, 4, 59, 59, 999);
  return { fromUtcMillis, toUtcMillis };
}
