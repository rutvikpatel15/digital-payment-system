// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { LocalApp } from './main';
import { setAccessToken } from './authToken';

const api = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  put: vi.fn(),
  delete: vi.fn(),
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
  api.put.mockImplementation(async (_url, body, config) => ({
    data: { intent_id: config?.headers?.['Idempotency-Key'], ...body },
  }));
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
      data: url.includes('/refunds?')
        ? refundPage
        : url.startsWith('/payments?')
          ? [{ id: 'sale', amount: 10, status: 'COMPLETED', created_at: '2026-01-01' }]
          : [],
    }));
  click('Log in');
  await screen.findByText('Refund');
  click('Refund');
  await screen.findByText(/Remaining refundable/);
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
      : u.includes('/refunds?')
        ? refundPage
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
  await screen.findByText(/Remaining refundable/);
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
const refundPage = { totalRefunded: '2.50', remainingRefundable: '7.50', hasMore: false, refunds: [] };
const me = { id: 'owner', email, role: 'CUSTOMER' };
const prepared = {
  intent_id: 'prior',
  destination_wallet: target,
  amount: '12.50',
  status: 'PREPARED',
  payment_id: null,
};
it('requires confirmation to retire the exact prepared intent', async () => {
  api.get.mockImplementation(async url => ({
    data: url.endsWith('/me') ? me : url.endsWith('/checkout') ? [prepared] : [],
  }));
  api.delete.mockResolvedValueOnce({ data: null });
  await login();
  await screen.findByText('Retire checkout');
  click('Retire checkout');
  expect(api.delete).not.toHaveBeenCalled();
  click('Confirm retirement');
  await waitFor(() => expect(api.delete).toHaveBeenCalledWith('/wallets/' + source + '/checkout', {
    headers: { 'Idempotency-Key': prepared.intent_id },
  }));
});

it('recovers an interrupted checkout after login without creating a new intent', async () => {
  api.get.mockImplementation(async (url) => ({
    data: url.endsWith('/me')
      ? me
      : url.endsWith('/checkout')
        ? [prepared]
        : url === '/payments/transfer1'
          ? { status: 'COMPLETED' }
          : [],
  }));
  await login();
  await screen.findByText('Recover payment');
  expect(api.post.mock.calls.filter(([u]) => u === '/payments')).toHaveLength(0);
  click('Recover payment');
  click('Retry same request');
  await screen.findByText(/Payment completed successfully/);
  expect(api.post).toHaveBeenCalledWith(
    '/payments',
    { sourceWallet: source, destinationWallet: target, amount: '12.50' },
    { headers: { 'Idempotency-Key': 'prior' } },
  );
  expect(JSON.stringify(localStorage)).not.toContain(target);
  click('Done');
});
it('looks up the payment accepted by another tab without posting again', async () => {
  await review();
  api.put.mockImplementationOnce(async (_url, _data, c) => ({
    data: { intent_id: c.headers['Idempotency-Key'], payment_id: 'transfer1' },
  }));
  click('Confirm payment');
  await screen.findByText(/Payment completed successfully/);
  expect(api.post.mock.calls.some(([url]) => url === '/payments')).toBe(false);
});
it('blocks a stale checkout after a tab conflict', async () => {
  await review();
  api.put.mockRejectedValueOnce({ response: { status: 409 } });
  click('Confirm payment');
  await screen.findByText(/Another checkout exists/);
  expect(api.post.mock.calls.some(([url]) => url === '/payments')).toBe(false);
  click('Close');
});
it('checks an accepted pending payment again after response loss', async () => {
  api.get.mockImplementation(async (url) => ({
    data: url.endsWith('/me')
      ? me
      : url.endsWith('/checkout')
        ? [{ ...prepared, status: 'PENDING', payment_id: 'known' }]
        : url === '/payments/known'
          ? { status: 'FAILED' }
          : [],
  }));
  await login();
  await screen.findByText('Check payment status');
  click('Check payment status');
  await screen.findByText(/Payment failed/);
  expect(api.post.mock.calls.some(([url]) => url === '/payments')).toBe(false);
});
it('requires explicit confirmation and refreshes saved recipients after deletion', async () => {
  let saved = [{ wallet_id: target, nickname: 'Sky' }];
  api.get.mockImplementation(async (url) => ({
    data: url.endsWith('/me') ? me : url === '/beneficiaries' ? saved : [],
  }));
  api.delete.mockImplementation(async () => {
    saved = [];
  });
  await login();
  fireEvent.click(screen.getByText('Beneficiaries'));
  await screen.findByText('Delete');
  click('Delete');
  click('Keep beneficiary');
  expect(api.delete).not.toHaveBeenCalled();
  click('Delete');
  click('Confirm deletion');
  await waitFor(() => expect(screen.queryByText('Sky')).toBeNull());
  expect(api.delete).toHaveBeenCalledWith('/beneficiaries/' + target);
});
it('uses cumulative refundable balance and pages through server receipts', async () => {
  api.get.mockImplementation(async (url) => ({
    data: url.endsWith('/me')
      ? me
      : url.startsWith('/payments?')
        ? [{ id: 'purchase', amount: '10.00', status: 'PARTIALLY_REFUNDED', created_at: '2026-01-01' }]
        : url.includes('/refunds?')
          ? {
              ...refundPage,
              hasMore: url.includes('page=0'),
              refunds: [
                {
                  id: url.includes('page=0') ? 'recent' : 'older',
                  amount: '1.25',
                  status: 'COMPLETED',
                  created_at: '2026-01-02',
                },
              ],
            }
          : [],
  }));
  await login();
  await screen.findByText('Refund');
  click('Refund');
  await screen.findByText(/recent$/);
  change('Refund amount in INR', '7.51');
  click('Confirm refund');
  await screen.findByText(/exceeds the refundable/);
  expect(api.post.mock.calls.some(([url]) => url.endsWith('/refund'))).toBe(false);
  fireEvent.click(screen.getByRole('dialog').querySelector('.pages button:last-child')!);
  await screen.findByText(/older$/);
});
it('clears the workspace on session expiry', async () => {
  await login();
  fireEvent(window, new Event('session-expired'));
  await screen.findByText(/Session expired/);
  expect(screen.queryByText('Send payment')).toBeNull();
});
it('posts an exact decimal deposit and displays its confirmation', async () => {
  await login();
  click('Deposit');
  change('Deposit in INR', '0');
  click('Deposit demo money');
  await screen.findByRole('alert');
  change('Deposit in INR', '17.25');
  click('Deposit demo money');
  await screen.findByText(/Demo deposit completed/);
  expect(api.post).toHaveBeenCalledWith('/wallets/' + source + '/deposits', null, {
    params: { amount: '17.25' },
    headers: { 'Idempotency-Key': expect.any(String) },
  });
  click('Done');
});
it('loads wallet reconciliation and shows a ledger mismatch', async () => {
  await login();
  api.get.mockImplementation(async (u) => ({
    data: u.endsWith('/reconciliation') ? { reconciled: false, ledgerBalance: 100 } : [],
  }));
  fireEvent.click(screen.getByRole('link', { name: 'Wallet' }));
  await screen.findByText(/Balance mismatch/);
});

it('inspects failed webhook attempts and retries the eligible delivery only after confirmation', async () => {
  await login();
  const hook = { id: 'subscription', enabled: true, destination: 'http://127.0.0.1:9000/events' };
  api.get.mockImplementation(async (url) => ({
    data: url.includes('/attempts')
      ? [{ attempt: 3, outcome: 'UNAVAILABLE', httpStatus: 503, startedAt: '2026-01-01' }]
      : url.includes('/deliveries')
        ? [
            {
              id: 'dead',
              type: 'payment.failed',
              status: 'DEAD_LETTER',
              attempts: 3,
              eventId: 'evt',
              createdAt: '2026-01-01',
            },
          ]
        : [hook],
  }));
  fireEvent.click(screen.getByText('Webhooks'));
  await screen.findByText('Delivery history');
  click('Delivery history');
  fireEvent.click(screen.getByLabelText('Failed deliveries only'));
  await screen.findByText('Attempts (3)');
  click('Attempts (3)');
  await screen.findByText(/UNAVAILABLE 503/);
  click('Retry delivery');
  click('Confirm');
  await waitFor(() =>
    expect(api.post).toHaveBeenCalledWith('/webhooks/subscription/deliveries/dead/retry'),
  );
  expect(api.get.mock.calls.some(([path]) => path.includes('failed=true'))).toBe(true);
});
it('discards the one-time webhook key on closing the result', async () => {
  await login();
  fireEvent.click(screen.getByText('Webhooks'));
  await screen.findByText('No subscriptions yet.');
  click('Register webhook');
  change('Destination URL', 'http://127.0.0.1:9000/events');
  const issued = crypto.randomUUID();
  api.post.mockResolvedValueOnce({ data: { secret: issued } });
  click('Confirm');
  await screen.findByText(issued);
  click('Done');
  expect(screen.queryByText(issued)).toBeNull();
  expect(JSON.stringify(localStorage)).not.toContain(issued);
  expect(JSON.stringify(sessionStorage)).not.toContain(issued);
});
it('requires a reason and posts a single authorized dispute decision', async () => {
  const reports: Record<string, unknown> = {
    '/admin/overview': { failed: 1, volume: 100 },
    '/admin/accounts': [me],
    '/admin/refunds': [{ id: 'reversal', amount: 10 }],
    '/admin/disputes': [{ id: 'case', payment_id: 'payment', reason: 'Wrong recipient' }],
  };
  api.get.mockImplementation(async (url) => ({
    data: url.endsWith('/me') ? { ...me, role: 'ADMIN' } : (reports[url] ?? []),
  }));
  await login();
  fireEvent.click(screen.getByText('Operations'));
  await screen.findByText('reversal');
  click('Approve refund');
  change('Decision reason', '   ');
  click('Confirm decision');
  await screen.findByText('Enter a reason');
  change('Decision reason', 'Verified');
  click('Confirm decision');
  await waitFor(() =>
    expect(api.post).toHaveBeenCalledWith('/admin/disputes/case/resolve', {
      approve: true,
      decision: 'Verified',
    }),
  );
});
it('updates profile details, checks notifications and closes the authenticated session', async () => {
  await login();
  api.get.mockImplementation(async (url) => ({
    data: url.endsWith('/notifications')
      ? [{ id: '1', topic: 'payment.created' }]
      : { display_name: 'Demo', phone: '' },
  }));
  fireEvent.click(document.querySelector('summary')!);
  click('My account');
  await screen.findByText('payment.created');
  change('Display name', 'Demo Two');
  click('Save profile');
  await screen.findByText('Saved');
  expect(api.put).toHaveBeenCalledWith('/users/owner', { displayName: 'Demo Two', phone: '' });
  fireEvent.click(document.querySelector('summary')!);
  click('Log out');
  await screen.findByText('Welcome back');
  expect(screen.queryByText('payment.created')).toBeNull();
});
it('recovers from a failed status read without posting another debit', async () => {
  await review();
  let offline = true;
  api.get.mockImplementation(async (u) => {
    if (u === '/payments/transfer1' && offline) throw Error('timeout');
    return { data: u === '/payments/transfer1' ? { status: 'COMPLETED' } : [] };
  });
  click('Confirm payment');
  await screen.findByText('Retry status');
  expect(screen.queryByText(/completed successfully/)).toBeNull();
  offline = false;
  click('Retry status');
  await screen.findByText(/completed successfully/);
  expect(api.post.mock.calls.filter(([u]) => u === '/payments')).toHaveLength(1);
});
it('prevents unconfirmed direct transfers and exposes a copy fallback', async () => {
  await login();
  click('Send payment');
  change('Recipient wallet', target);
  click('Continue');
  change('Amount in INR', '1.25');
  change('Method', 'direct');
  click('Review payment');
  click('Back');
  click('Review payment');
  click('Continue to confirm');
  expect(api.post.mock.calls.some(([u]) => u === '/wallets/transfers')).toBe(false);
  click('Confirm transfer');
  await screen.findByText('Transfer completed.');
  fireEvent.click(document.querySelector('dialog [aria-label="Copy reference"]')!);
  await screen.findByText('Select and copy manually');
  expect(api.post.mock.calls.filter(([u]) => u === '/wallets/transfers')).toHaveLength(1);
});
it('refreshes a live session and expires it on rejected refresh', async () => {
  await login();
  vi.useFakeTimers();
  try {
    const { act } = await import('@testing-library/react');
    fireEvent.click(document.querySelector('summary')!);
    click('Log out');
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });
    change('Email', email);
    change('Password', 'fixture-only-123');
    click('Log in');
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });
    api.post.mockResolvedValueOnce({ data: { accessToken: 'next', refreshToken: 'second' } });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(840000);
    });
    expect(api.post).toHaveBeenCalledWith('/api/v1/auth/refresh', { refreshToken: 'session' });
    api.post.mockRejectedValueOnce(Error('expired'));
    await act(async () => {
      await vi.advanceTimersByTimeAsync(840000);
    });
    expect(screen.getByText(/Session expired/)).toBeTruthy();
  } finally {
    vi.useRealTimers();
  }
});
