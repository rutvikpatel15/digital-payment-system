import { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  api,
  download,
  ErrorText,
  Icon,
  key,
  Modal,
  money,
  refresh,
  Status,
  useTask,
  Copy,
  type Contact,
  type Payment,
  type Wallet,
} from './ui';
import { amountError, recipientError } from './validation';

export function Deposit({ wallet, close }: { wallet: Wallet; close: () => void }) {
  const [amount, set] = useState(''),
    [id, renew] = useState(key),
    [done, finish] = useState(false);
  const t = useTask();
  return (
    <Modal title="Deposit money" close={close} busy={t.busy}>
      {done ? (
        <>
          <p role="status">Demo deposit completed. {money(amount)} added.</p>
          <button onClick={close}>Done</button>
        </>
      ) : (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const err = amountError(amount);
            if (err) return t.fail(err);
            void t.run(async () => {
              await api.post('/wallets/' + wallet.id + '/deposits', null, {
                params: { amount },
                headers: { 'Idempotency-Key': id },
              });
              finish(true);
              await refresh();
            });
          }}
        >
          <p>Simulated funds only. Available {money(wallet.balance)}</p>
          <label>
            Deposit in INR
            <input
              inputMode="decimal"
              disabled={t.busy}
              value={amount}
              onChange={(e) => {
                set(e.target.value);
                renew(key());
                t.fail('');
              }}
              placeholder="0.00"
            />
          </label>
          <ErrorText text={t.error} />
          <button className="primary" disabled={t.busy}>
            {t.busy ? 'Depositing…' : 'Deposit demo money'}
          </button>
        </form>
      )}
    </Modal>
  );
}

export function Beneficiary({
  wallet,
  edit,
  close,
}: {
  wallet: Wallet;
  edit?: Contact;
  close: () => void;
}) {
  const [id, set] = useState(edit?.wallet_id ?? ''),
    [name, rename] = useState(edit?.nickname ?? '');
  const t = useTask();
  return (
    <Modal title={edit ? 'Rename beneficiary' : 'Add beneficiary'} close={close} busy={t.busy}>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const err = recipientError(id, wallet.id);
          if (err || !name.trim()) return t.fail(err || 'Enter a name.');
          void t.run(async () => {
            await api.post('/beneficiaries', null, {
              params: { nickname: name.trim(), walletId: id.trim() },
            });
            await refresh();
            close();
          });
        }}
      >
        <label>
          Nickname
          <input required maxLength={80} value={name} onChange={(e) => rename(e.target.value)} />
        </label>
        <label>
          Wallet ID
          <input readOnly={!!edit} value={id} onChange={(e) => set(e.target.value)} />
        </label>
        <ErrorText text={t.error} />
        <button className="primary" disabled={t.busy}>
          Save recipient
        </button>
      </form>
    </Modal>
  );
}

export type Checkout = {
  intent_id: string;
  destination_wallet: string;
  amount: string;
  payment_id: string | null;
  status: string;
};
export function Send({
  recovery,
  previous,
  checked,
  wallet,
  saved,
  initial,
  close,
}: {
  wallet: Wallet;
  saved: Contact[];
  initial?: string;
  previous?: string;
  checked: boolean;
  recovery?: Checkout;
  close: () => void;
}) {
  const [target, set] = useState(recovery?.destination_wallet ?? initial ?? ''),
    [amount, change] = useState(recovery ? String(recovery.amount) : ''),
    [step, go] = useState(recovery ? (recovery.payment_id ? 4 : 3) : initial ? 1 : 0);
  const [id, posted] = useState(recovery?.payment_id ?? ''),
    [direct, instant] = useState(false),
    [uncertain, unknown] = useState(!!recovery);
  const intent = useRef(recovery?.intent_id ?? key()),
    t = useTask();
  const dest = target.trim().toLowerCase(),
    nickname = saved.find((b) => b.wallet_id === dest)?.nickname;
  const status = useQuery({
    queryKey: ['payment', id],
    enabled: !!id && !direct,
    queryFn: async ({ signal }) => (await api.get<Payment>('/payments/' + id, { signal })).data,
    refetchInterval: (q) => (q.state.data?.status === 'PENDING' ? 1500 : false),
  });
  const state = direct ? 'COMPLETED' : status.data?.status;
  useEffect(() => {
    if (id && state && state !== 'PENDING') void refresh();
  }, [id, state]);
  const title = [
    'Select recipient',
    'Enter amount',
    'Review transaction',
    'Confirm payment',
    'Payment status',
  ][step];
  function advance() {
    const err =
      recipientError(dest, wallet.id) ||
      (step > 0 && !uncertain ? amountError(amount, wallet.balance) : '');
    if (err) return t.fail(err);
    t.fail('');
    if (step < 3) {
      go(step + 1);
      return;
    }
    void t.run(async () => {
      try {
        if (!direct) {
          if (!checked) return t.fail('Check the last payment before confirming.');
          const prepared = await api.put<Checkout>(
            '/payments/checkout',
            { sourceWallet: wallet.id, destinationWallet: dest, amount },
            { params: { previous }, headers: { 'Idempotency-Key': intent.current } },
          );
          if (prepared.data.intent_id !== intent.current) throw Error('Unexpected checkout identity');
          if (prepared.data.payment_id) {
            posted(prepared.data.payment_id);
            go(4);
            void refresh();
            return;
          }
        }
        const result = await api.post(
          direct ? '/wallets/transfers' : '/payments',
          { sourceWallet: wallet.id, destinationWallet: dest, amount },
          { headers: { 'Idempotency-Key': intent.current } },
        );
        if (!result.data.id) throw Error();
        posted(result.data.id);
        unknown(false);
        go(4);
        void refresh();
      } catch (error) {
        const code = (error as { response?: { status: number } }).response?.status;
        if (!code || code >= 500 || code === 408) unknown(true);
        if (!direct) {
          void refresh();
          if (code === 409)
            return t.fail('Another checkout exists. Close and review the latest tracked payment.');
        }
        throw error;
      }
    });
  }
  return (
    <Modal title={title} close={close} busy={t.busy}>
      <div className="steps" aria-label={'Step ' + (step + 1) + ' of 5'}>
        {Array.from({ length: 5 }, (_, i) => (
          <i key={i} className={i <= step ? 'filled' : ''} />
        ))}
      </div>
      {step < 4 ? (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            advance();
          }}
        >
          {step === 0 ? (
            <>
              <label>
                Recipient wallet
                <input
                  autoComplete="off"
                  placeholder="Paste wallet ID"
                  value={target}
                  onChange={(e) => {
                    set(e.target.value);
                    t.fail('');
                  }}
                />
              </label>
              {saved.length > 0 && (
                <label>
                  Saved beneficiaries
                  <select
                    value={saved.some((x) => x.wallet_id === dest) ? dest : ''}
                    onChange={(e) => set(e.target.value)}
                  >
                    <option value="">Choose a recipient</option>
                    {saved.map((x) => (
                      <option key={x.wallet_id} value={x.wallet_id}>
                        {x.nickname}
                      </option>
                    ))}
                  </select>
                </label>
              )}
            </>
          ) : (
            <>
              <div className="inset">
                <small>To {nickname}</small>
                <div>{dest}</div>
              </div>
              {step === 1 ? (
                <>
                  <label>
                    Amount in INR
                    <input
                      inputMode="decimal"
                      placeholder="0.00"
                      value={amount}
                      onChange={(e) => {
                        change(e.target.value);
                        t.fail('');
                      }}
                    />
                  </label>
                  <small>Available {money(wallet.balance)}</small>
                  <label>
                    Method
                    <select
                      value={direct ? 'direct' : 'payment'}
                      onChange={(e) => instant(e.target.value === 'direct')}
                    >
                      <option value="payment">Payment · tracked with receipt</option>
                      <option value="direct">Direct transfer · immediate</option>
                    </select>
                  </label>
                </>
              ) : (
                <>
                  <h1>{money(amount)}</h1>
                  <p>
                    {direct
                      ? 'Direct transfer · No payment receipt or refund'
                      : 'Asynchronous payment · Track status after submitting'}
                  </p>
                  {step === 3 && (
                    <p>
                      {uncertain
                        ? 'Check the recipient and retry this exact request. A recorded payment will be looked up first.'
                        : 'Check the recipient and amount. Confirm to submit once.'}
                    </p>
                  )}
                </>
              )}
            </>
          )}
          <ErrorText text={t.error} />
          <div className="actions">
            {step > 0 && !uncertain && (
              <button
                type="button"
                disabled={t.busy}
                onClick={() => {
                  go(step - 1);
                  t.fail('');
                }}
              >
                Back
              </button>
            )}
            <button className="primary" disabled={t.busy}>
              {t.busy
                ? 'Submitting…'
                : uncertain
                  ? 'Retry same request'
                  : [
                      'Continue',
                      'Review payment',
                      'Continue to confirm',
                      direct ? 'Confirm transfer' : 'Confirm payment',
                    ][step]}
            </button>
          </div>
        </form>
      ) : (
        <div className="stack">
          <div role="status">
            <Status value={state ?? 'PENDING'} />
            <h2>
              {status.isError
                ? 'Status unavailable. Check payment history.'
                : state === 'COMPLETED'
                  ? direct
                    ? 'Transfer completed.'
                    : 'Payment completed successfully.'
                  : state === 'FAILED'
                    ? 'Payment failed. Check balance and daily limits.'
                    : !state || state === 'PENDING'
                      ? 'Payment is being processed.'
                      : state}
            </h2>
          </div>
          <h1>{money(amount)}</h1>
          <div className="inset">
            Reference
            <br />
            {id} <Copy value={id} />
          </div>
          {status.isError && <button onClick={() => status.refetch()}>Retry status</button>}
          {!direct && state === 'COMPLETED' && (
            <button onClick={() => t.run(() => download('/payments/' + id))}>Receipt PDF</button>
          )}
          <ErrorText text={t.error} />
          <button className="primary" onClick={close}>
            Done
          </button>
        </div>
      )}
    </Modal>
  );
}
