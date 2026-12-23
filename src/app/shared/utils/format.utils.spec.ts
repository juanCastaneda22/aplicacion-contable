import { formatCopMinor, monthBoundsUtc, parseCopToMinor } from './format.utils';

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
});
