// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { LocalApp } from './main';
import { setAccessToken } from './authToken';

const api = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  put: vi.fn(),
  interceptors: { request: { use: vi.fn() } },
}));
vi.mock('axios', () => ({ default: { create: () => api, isAxiosError: () => false } }));
vi.mock('recharts', () => ({
  ResponsiveContainer: () => null,
  BarChart: () => null,
  XAxis: () => null,
  Bar: () => null,
  Tooltip: () => null,
}));
const email = 'customer@example.test';
const source = '11111111-1111-4111-8111-111111111111';
const target = '22222222-2222-4222-8222-222222222222';
const change = (label: string, value: string) =>
  fireEvent.change(screen.getByLabelText(label), { target: { value } });
const click = (name: string) => fireEvent.click(screen.getByRole('button', { name }));

beforeEach(() => {
  window.history.replaceState({}, '', '/');
  localStorage.clear();
  api.post.mockImplementation(async (url: string) => ({
    data: url.startsWith('/api/v1/auth/')
      ? { accessToken: 'fixture', refreshToken: 'session' }
      : url === '/wallets'
        ? { id: source, balance: 125 }
        : { id: 'transfer1' },
  }));
  api.get.mockImplementation(async (url: string) => ({
    data: url.endsWith('/me')
      ? { id: 'owner', email, role: 'CUSTOMER' }
      : url === '/payments/transfer1'
        ? { status: 'COMPLETED' }
        : [],
  }));
  render(<LocalApp />);
  change('Email', email);
  change('Password', 'fixture-only-123');
});
afterEach(() => {
  cleanup();
  setAccessToken(null);
  vi.restoreAllMocks();
  vi.resetAllMocks();
});

it('registers, shows available funds and empty history', async () => {
  click('Register');
  click('Register');
  expect(await screen.findByText(/125\.00/)).toBeTruthy();
  expect(await screen.findByText('No matching entries')).toBeTruthy();
  expect(await screen.findByText('No payments on this page.')).toBeTruthy();
  expect(api.post).toHaveBeenCalledWith('/api/v1/auth/register', expect.objectContaining({ email }));
});

it('shows loading and wallet failure after login', async () => {
  let reject!: (reason: Error) => void;
  api.post.mockResolvedValueOnce({ data: { accessToken: 'fixture' } }).mockImplementationOnce(
    () =>
      new Promise((_, fail) => {
        reject = fail;
      }),
  );
  click('Log in');
  expect(await screen.findByText('Opening wallet...')).toBeTruthy();
  await waitFor(() => expect(reject).toBeDefined());
  reject(new Error('offline'));
  expect((await screen.findByRole('alert')).textContent).toContain('Could not open');
});

it('blocks overspending then sends a keyed decimal payment', async () => {
  click('Log in');
  await screen.findByText('Send payment');
  click('Send payment');
  change('Recipient wallet', target);
  click('Continue');
  change('Amount in INR', '126');
  click('Review payment');
  expect((await screen.findByRole('alert')).textContent).toContain('Insufficient');
  expect(api.post.mock.calls.some(([p]) => p === '/payments')).toBe(false);
  change('Amount in INR', '12.50');
  click('Review payment');
  click('Continue to confirm');
  click('Confirm payment');
  expect(await screen.findByText(/Payment completed successfully/)).toBeTruthy();
  expect(api.post).toHaveBeenCalledWith(
    '/payments',
    { sourceWallet: source, destinationWallet: target, amount: '12.50' },
    { headers: { 'Idempotency-Key': expect.any(String) } },
  );
});

it('submits a partial refund from payment history', async () => {
  api.get
    .mockResolvedValueOnce({ data: { id: 'owner', email, role: 'CUSTOMER' } })
    .mockImplementation(async (url: string) => ({
      data: url.startsWith('/payments?')
        ? [{ id: 'sale', amount: 10, status: 'COMPLETED', created_at: '2026-01-01' }]
        : [],
    }));
  click('Log in');
  await screen.findByText('Refund');
  click('Refund');
  change('Refund amount in INR', '2.30');
  click('Confirm refund');
  await waitFor(() =>
    expect(api.post).toHaveBeenCalledWith('/payments/sale/refund', null, {
      params: { amount: '2.30' },
      headers: { 'Idempotency-Key': expect.any(String) },
    }),
  );
  expect(await screen.findByText(/Request received/)).toBeTruthy();
});

it('reports failed login without opening a wallet', async () => {
  api.post.mockRejectedValueOnce(new Error('offline'));
  click('Log in');
  expect((await screen.findByRole('alert')).textContent).toContain('Sign-in failed');
  expect(api.get).not.toHaveBeenCalled();
});

async function login() {
  click('Log in');
  await screen.findByText('Send payment');
}
async function review() {
  await login();
  click('Send payment');
  change('Recipient wallet', target);
  click('Continue');
  change('Amount in INR', '12.50');
  click('Review payment');
  click('Continue to confirm');
  expect(api.post.mock.calls.filter(([u]) => u === '/payments')).toHaveLength(0);
}
it('hides funds, remembers theme and hides admin navigation', async () => {
  await login();
  click('Hide balance');
  expect(screen.queryByText(/125\.00/)).toBeNull();
  click('Show balance');
  expect(screen.getByText(/125\.00/)).toBeTruthy();
  click('Dark mode');
  expect(localStorage.getItem('flow-theme')).toBe('dark');
  expect(screen.queryByText('Operations')).toBeNull();
});
it.each(['FAILED', 'PENDING'])('does not treat %s as success', async (status) => {
  await review();
  api.get.mockImplementation(async (url: string) => ({
    data: url === '/payments/transfer1' ? { status } : [],
  }));
  click('Confirm payment');
  expect(await screen.findByText(status)).toBeTruthy();
  expect(screen.queryByText(/completed successfully/)).toBeNull();
});
it('retains the payment key after uncertain submission and blocks double submit', async () => {
  await review();
  api.post.mockRejectedValueOnce(new Error('offline'));
  const submit = screen.getByRole('button', { name: 'Confirm payment' });
  fireEvent.click(submit);
  fireEvent.click(submit);
  await screen.findByText('Retry same request');
  click('Retry same request');
  await screen.findByText(/completed successfully/);
  const calls = api.post.mock.calls.filter(([u]) => u === '/payments');
  expect(calls).toHaveLength(2);
  expect(calls[1]).toEqual(calls[0]);
});
it('saves a named beneficiary', async () => {
  await login();
  click('Add');
  change('Nickname', 'River');
  change('Wallet ID', target);
  click('Save recipient');
  await waitFor(() =>
    expect(api.post).toHaveBeenCalledWith('/beneficiaries', null, {
      params: { nickname: 'River', walletId: target },
    }),
  );
});
it('requires confirmation to disable a webhook', async () => {
  await login();
  api.get.mockImplementation(async (u: string) => ({
    data: u.startsWith('/webhooks')
      ? [{ id: 'one', enabled: true, destination: 'http://localhost' }]
      : [],
  }));
  fireEvent.click(screen.getByText('Webhooks'));
  await screen.findByText('Disable');
  click('Disable');
  expect(api.put).not.toHaveBeenCalled();
  click('Confirm');
  await waitFor(() => expect(api.put).toHaveBeenCalledWith('/webhooks/one/state', { enabled: false }));
});
it('filters the current ledger page and requests the next page', async () => {
  await login();
  api.get.mockImplementation(async (u: string) => ({
    data: u.startsWith('/transactions')
      ? Array.from({ length: 25 }, (_, i) => ({
          operation_id: String(i),
          amount: i ? -1 : 1,
          created_at: '2026-01-01',
        }))
      : [],
  }));
  fireEvent.click(screen.getByText('Transactions'));
  await screen.findByText('Apply filters');
  change('Transaction reference', 'op');
  click('Apply filters');
  await screen.findByText('Wallet credit');
  change('Entry type', 'Credit');
  expect(screen.queryByText('Wallet debit')).toBeNull();
  fireEvent.click(screen.getAllByText('Next')[0]);
  await waitFor(() =>
    expect(api.get.mock.calls.some(([u]) => u.includes('query=op&page=1'))).toBe(true),
  );
});
it('focuses refund input and leaves cancellation free of side effects', async () => {
  api.get.mockImplementation(async (u: string) => ({
    data: u.endsWith('/me')
      ? { id: 'owner', email, role: 'CUSTOMER' }
      : u.startsWith('/payments?')
        ? [{ id: 'sale', status: 'PARTIALLY_REFUNDED', amount: 10, created_at: '2026-01-01' }]
        : [],
  }));
  await login();
  const btn = await screen.findByRole('button', { name: 'Refund' }, { timeout: 6500 });
  btn.focus();
  click('Refund');
  expect(document.activeElement).toBe(screen.getByLabelText('Refund amount in INR'));
  click('Go back');
  expect(document.activeElement).toBe(btn);
  expect(api.post.mock.calls.some(([u]) => u.endsWith('/refund'))).toBe(false);
  expect(api.post.mock.calls.filter(([u]) => u.includes('/refund'))).toHaveLength(0);
  click('Refund');
  change('Refund amount in INR', '-1');
  click('Confirm refund');
  expect(await screen.findByRole('alert')).toBeTruthy();
  change('Refund amount in INR', '');
  const confirm = screen.getByRole('button', { name: 'Confirm refund' });
  fireEvent.click(confirm);
  fireEvent.click(confirm);
  await screen.findByText(/Request received/);
  const calls = api.post.mock.calls.filter(([u]) => u.includes('/refund'));
  expect(calls).toEqual([
    ['/payments/sale/refund', null, { params: {}, headers: { 'Idempotency-Key': expect.any(String) } }],
  ]);
});
it('lets administrators inspect queue retries and reconciliation', async () => {
  api.get.mockImplementation(async (u: string) => ({
    data: u.endsWith('/me')
      ? { id: 'owner', email, role: 'ADMIN' }
      : u.endsWith('/queue')
        ? [{ status: 'FAILED', jobs: 2, retries: 3 }]
        : u.endsWith('/reconciliation')
          ? { wallets: 5, mismatches: 1 }
          : [],
  }));
  await login();
  fireEvent.click(screen.getByText('Operations'));
  expect(await screen.findByText(/2 jobs .* 3 retries/)).toBeTruthy();
  expect(await screen.findByText(/1 mismatches across 5 wallets/)).toBeTruthy();
});
