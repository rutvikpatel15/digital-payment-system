import { z } from 'zod';

const amountSchema = z
  .string()
  .regex(/^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/)
  .refine((value) => Number(value) > 0, 'Enter a positive amount');
export function validateAmount(value: string): string {
  const result = amountSchema.safeParse(value);
  if (!result.success) throw new Error('Enter a positive amount with at most two decimal places');
  return result.data;
}

export function recipientError(raw: string, source: string): string {
  const id = raw.trim().toLowerCase();
  if (!/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/.test(id))
    return 'Please enter a valid recipient wallet ID.';
  return id === source.toLowerCase() ? 'You cannot transfer money to your own wallet.' : '';
}

export function amountError(raw: string, balance?: number | string): string {
  if (!amountSchema.safeParse(raw).success)
    return 'Enter a positive amount with at most two decimal places.';
  return balance !== undefined && paise(raw) > paise(String(balance))
    ? 'Insufficient wallet balance.'
    : '';
}

export function paise(raw: string) {
  const [whole, decimal = ''] = raw.split('.');
  return BigInt(whole) * 100n + BigInt(decimal.padEnd(2, '0').slice(0, 2));
}
