import { PluralEsPipe } from '../pipes/plural-es.pipe';
import {
  accountDisplayLabel,
  bankLabel,
  bogotaCurrentYearMonth,
  bogotaDateParts,
  bogotaEndOfDayUtc,
  bogotaStartOfDayUtc,
  cleanTransactionTitle,
  computeGmfMinor,
  formatAccountLabel,
  formatCompactCop,
  formatCopInputMask,
  formatCopMinor,
  monthBoundsUtc,
  parseCopToMinor,
  priorityLabel,
  sourceTypeLabel,
  taxYearBoundsUtc,
  toDateInputValue,
} from './format.utils';

describe('format.utils', () => {
  it('formats COP minor integer units accurately', () => {
    expect(formatCopMinor(8_500_000)).toContain('85.000');
    expect(formatCopMinor(8_500_000).startsWith('$')).toBe(true);
    expect(formatCopMinor(-500_000)).toContain('−$5.000');
    expect(formatCopMinor(123_45)).toContain('123,45');
  });

  it('parses COP major inputs to integer centavos', () => {
    expect(parseCopToMinor('85.000')).toBe(8_500_000);
    expect(parseCopToMinor('85000')).toBe(8_500_000);
    expect(parseCopToMinor('$ 12.500,50')).toBe(1_250_050);
    expect(parseCopToMinor(2500000)).toBe(250_000_000);
    expect(() => parseCopToMinor('-100')).toThrow();
    expect(parseCopToMinor('-100', true)).toBe(-10_000);
  });

  it('computes month bounds aligned to America/Bogota (UTC-5)', () => {
    const bounds = monthBoundsUtc(2026, 11); // December 2026
    expect(new Date(bounds.fromUtcMillis).toISOString()).toBe('2026-12-01T05:00:00.000Z');
    expect(new Date(bounds.toUtcMillis).toISOString()).toBe('2027-01-01T04:59:59.999Z');
  });

  it('keeps late-evening Bogota timestamps in the current Bogota date and month', () => {
    // 2026-12-31 20:00 America/Bogota === 2027-01-01 01:00 UTC
    const dec31EveningBogota = Date.parse('2027-01-01T01:00:00.000Z');
    expect(toDateInputValue(dec31EveningBogota)).toBe('2026-12-31');
    expect(bogotaDateParts(dec31EveningBogota)).toEqual({ year: 2026, month: 11, day: 31 });
    expect(bogotaCurrentYearMonth(dec31EveningBogota)).toEqual({ year: 2026, month: 11 });
  });

  it('translates NOTIFICATION_ASSISTED, RECEIPT_IMAGE and external OCR bank names', () => {
    expect(sourceTypeLabel('NOTIFICATION_ASSISTED')).toBe('Notificación asistida');
    expect(sourceTypeLabel('SMS_ASSISTED')).toBe('SMS asistido');
    expect(sourceTypeLabel('RECEIPT_IMAGE')).toBe('Comprobante en imagen');
    expect(bankLabel('BANCOLOMBIA')).toBe('Bancolombia');
    expect(bankLabel('OTHER')).toBe('Banco no identificado');
    expect(accountDisplayLabel('Nequi', 'NEQUI')).toBe('Nequi');
    expect(formatAccountLabel('Cuenta Nómina', 'CAJA_SOCIAL')).toBe('Cuenta Nómina · Banco Caja Social');
  });

  it('computes Bogota day and tax year UTC boundaries accurately', () => {
    expect(new Date(bogotaStartOfDayUtc('2026-01-01')).toISOString()).toBe('2026-01-01T05:00:00.000Z');
    expect(new Date(bogotaEndOfDayUtc('2026-12-31')).toISOString()).toBe('2027-01-01T04:59:59.999Z');
    const y2026 = taxYearBoundsUtc(2026);
    expect(new Date(y2026.fromUtcMillis).toISOString()).toBe('2026-01-01T05:00:00.000Z');
    expect(new Date(y2026.toUtcMillis).toISOString()).toBe('2027-01-01T04:59:59.999Z');
  });

  it('cleans verbose bank notification titles', () => {
    expect(cleanTransactionTitle('Tu plata llegó con éxito 💜 | Envío exitoso, la plata ya está en el Nequi destino', 'NEQUI'))
      .toBe('Envío por Nequi');
    expect(cleanTransactionTitle('Envío | Juan Pérez te envió 150000, ¡lo mejor!', 'NEQUI'))
      .toBe('Ingreso de Juan Pérez');
    expect(cleanTransactionTitle('', 'NU')).toBe('Movimiento Nu');
  });

  it('formats live COP input mask, compact axis ticks, and priority labels', () => {
    expect(formatCopInputMask('50000')).toBe('50.000');
    expect(formatCopInputMask('12500,5')).toBe('12.500,5');
    expect(formatCompactCop(0)).toBe('$0');
    expect(formatCompactCop(500_000)).toBe('$500k');
    expect(formatCompactCop(1_500_000)).toBe('$1,5M');
    expect(priorityLabel(100)).toBe('Alta');
    expect(priorityLabel(85)).toBe('Media');
    expect(priorityLabel(50)).toBe('Baja');
  });

  it('pluralizes Spanish labels correctly via PluralEsPipe', () => {
    const pipe = new PluralEsPipe();
    expect(pipe.transform(0, 'movimiento', 'movimientos')).toBe('Sin movimientos');
    expect(pipe.transform(1, 'movimiento', 'movimientos')).toBe('1 movimiento');
    expect(pipe.transform(6, 'movimiento', 'movimientos')).toBe('6 movimientos');
  });

  it('computes 4x1000 (GMF) tax in integer centavos with half-up rounding', () => {
    expect(computeGmfMinor(0)).toBe(0);
    expect(computeGmfMinor(-100_000)).toBe(0);
    expect(computeGmfMinor(10_000_000)).toBe(40_000); // $100.000 -> $400
    expect(computeGmfMinor(25_000_000)).toBe(100_000); // $250.000 -> $1.000
    expect(computeGmfMinor(125)).toBe(1); // 1.25 -> 0.50 rounds up to 1
  });
});
