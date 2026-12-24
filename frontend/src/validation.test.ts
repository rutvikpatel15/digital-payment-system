import { describe, expect, it } from 'vitest';
import { amountError, recipientError, validateAmount } from './validation';

describe('payment amount', () => {
  it('accepts decimal money', () => expect(validateAmount('10.25')).toBe('10.25'));
  it.each(['0', '-1', '1.001', 'abc', ''])('rejects %s', value => {
    expect(() => validateAmount(value)).toThrow();
  });
});

describe('wallet transfers', () => {
  const wallet = 'abcdef00-1234-4567-abcd-123456789012';
  it('rejects malformed recipients', () => {
    expect(recipientError('123', wallet)).toBe('Please enter a valid recipient wallet ID.');
  });
  it('rejects self transfers despite whitespace and case changes', () => {
    expect(recipientError(' ' + wallet.toUpperCase(), wallet)).toContain('own wallet');
  });
  it('accepts a different wallet', () => {
    expect(recipientError(wallet.replace('00-', '01-'), wallet)).toBe('');
  });
  it('permits spending the last paisa', () => expect(amountError('10.01',10.01)).toBe(''));
  it('rejects overdrafts', () => expect(amountError('10.02',10.01)).toBe('Insufficient wallet balance.'));
});
