import { useState } from 'react';
import { Link } from 'react-router-dom';
import {
  api,
  Copy,
  date,
  download,
  ErrorText,
  Icon,
  key,
  Modal,
  money,
  Pages,
  refresh,
  short,
  State,
  Status,
  useData,
  useTask,
  type Entry,
  type Payment,
} from './ui';
import { amountError } from './validation';

export function Statement({ id, compact = false }: { id: string; compact?: boolean }) {
  const [page, go] = useState(0),
    [query, search] = useState(''),
    [from, start] = useState(''),
    [to, end] = useState('');
  const [direction, filter] = useState(''),
    [sort, order] = useState('Newest'),
    [selected, open] = useState<Entry>();
  const rows = useData<Entry[]>(
    '/transactions?' +
      new URLSearchParams({
        walletId: id,
        query,
        page: String(page),
        ...(from ? { from } : {}),
        ...(to ? { to } : {}),
      }),
  );
  const t = useTask();
  const visible = (rows.data ?? []).filter(
    (x) => !direction || (direction === 'Credit' ? Number(x.amount) > 0 : Number(x.amount) < 0),
  );
  if (sort === 'Oldest') visible.reverse();
  if (sort === 'Amount') visible.sort((a, b) => Math.abs(Number(b.amount)) - Math.abs(Number(a.amount)));
  return (
    <article>
      <div className="between">
        <h2>{compact ? 'Recent transactions' : 'Account statement'}</h2>
        {compact ? (
          <Link to="/history">View all →</Link>
        ) : (
          <button onClick={() => t.run(() => download('/wallets/' + id, true))}>
            <Icon name="export" />
            Export ledger CSV
          </button>
        )}
      </div>
      {!compact && (
        <>
          <form
            className="filters"
            onSubmit={(e) => {
              e.preventDefault();
              const data = new FormData(e.currentTarget);
              search(String(data.get('q')).trim());
              start(String(data.get('from')));
              end(String(data.get('to')));
              go(0);
            }}
            onReset={() => {
              search('');
              start('');
              end('');
              filter('');
              order('Newest');
              go(0);
            }}
          >
            <label>
              Transaction reference
              <input name="q" placeholder="Search reference" />
            </label>
            <label>
              From
              <input type="date" name="from" />
            </label>
            <label>
              Through
              <input type="date" name="to" />
            </label>
            <button className="primary">Apply filters</button>
            <button type="reset">Clear</button>
          </form>
          <div className="actions">
            <small>On this page</small>
            <select aria-label="Entry type" value={direction} onChange={(e) => filter(e.target.value)}>
              <option value="">All types</option>
              <option>Credit</option>
              <option>Debit</option>
            </select>
            <select aria-label="Sort entries" value={sort} onChange={(e) => order(e.target.value)}>
              <option>Newest</option>
              <option>Oldest</option>
              <option>Amount</option>
            </select>
          </div>
        </>
      )}
      <ErrorText text={t.error} />
      <State query={rows} empty="No matching entries" />
      {!!rows.data?.length && !visible.length && <p>No matching entries on this page.</p>}
      {visible.slice(0, compact ? 5 : 25).map((x) => {
        const credit = Number(x.amount) > 0;
        return (
          <button className="line" key={x.operation_id} onClick={() => open(x)}>
            <span className={'symbol ' + (credit ? 'credit' : '')}>
              <Icon name={credit ? 'down' : 'up'} />
            </span>
            <span className="grow">
              <b>{credit ? 'Wallet credit' : 'Wallet debit'}</b>
              <small>{date(x.created_at)}</small>
            </span>
            <span className="reference">{short(x.operation_id)}</span>
            <b className={credit ? 'positive' : ''}>
              {credit ? '+' : ''}
              {money(x.amount)}
            </b>
          </button>
        );
      })}
      {!compact && <Pages page={page} set={go} more={rows.data?.length === 25} />}
      {selected && (
        <Modal title="Transaction details" close={() => open(undefined)}>
          <h1>{money(selected.amount)}</h1>
          <p>{date(selected.created_at)}</p>
          <div className="inset">
            Operation reference
            <br />
            {selected.operation_id}
            <Copy value={selected.operation_id} />
          </div>
        </Modal>
      )}
    </article>
  );
}

type RefundReceipt = { id: string; payment_id: string; amount: string; status: string };

export function Payments({ id }: { id: string }) {
  const [page, go] = useState(0),
    [filter, choose] = useState(''),
    [action, set] = useState<{ kind: string; payment: Payment }>();
  const [refunds, record] = useState<RefundReceipt[]>([]);
  const [notice, note] = useState(''),
    t = useTask();
  const list = useData<Payment[]>('/payments?walletId=' + id + '&size=10&page=' + page, true, true);
  const visible = list.data?.filter((p) => !filter || p.status === filter);
  const counts = (list.data ?? []).filter((p) => p.status === 'PENDING').length;
  return (
    <article>
      <div className="between">
        <h2>Payments</h2>
        <select
          aria-label="Payment status on this page"
          value={filter}
          onChange={(e) => choose(e.target.value)}
        >
          <option value="">All statuses</option>
          {['COMPLETED', 'PENDING', 'PARTIALLY_REFUNDED', 'REFUNDED', 'FAILED', 'CANCELLED'].map((s) => (
            <option key={s}>{s}</option>
          ))}
        </select>
      </div>
      {list.data && (
        <small>
          On this page · {counts} pending · {list.data.filter((p) => p.status.includes('REFUND')).length}{' '}
          with refunds
        </small>
      )}
      <State query={list} empty="No payments on this page." />
      <ErrorText text={t.error} />
      {refunds.length > 0 && (
        <details>
          <summary>Refunds confirmed on this screen ({refunds.length})</summary>
          {refunds.map((r) => (
            <p key={r.id}>
              Payment {short(r.payment_id)} · {money(r.amount)} · {r.status} · Refund {r.id}
            </p>
          ))}
        </details>
      )}
      {notice && <p role="status">{notice}</p>}
      {!!list.data?.length && !visible?.length && <p>No matching payments on this page.</p>}
      {visible?.map((p) => (
        <div className="line wrap" key={p.id}>
          <button
            className="text grow"
            title={p.id}
            onClick={() => set({ kind: 'Payment details', payment: p })}
          >
            {short(p.id)}
          </button>
          <small>{date(p.created_at)}</small>
          <Status value={p.status} />
          <b>{money(p.amount)}</b>
          <div className="actions">
            <button disabled={t.busy} onClick={() => t.run(() => download('/payments/' + p.id))}>
              Receipt PDF
            </button>
            {(p.status === 'PENDING'
              ? ['Cancel']
              : ['COMPLETED', 'PARTIALLY_REFUNDED'].includes(p.status)
                ? ['Dispute', 'Refund']
                : []
            ).map((kind) => (
              <button
                key={kind}
                onClick={() => {
                  note('');
                  set({ kind, payment: p });
                }}
              >
                {kind}
              </button>
            ))}
          </div>
        </div>
      ))}
      <Pages page={page} set={go} more={list.data?.length === 10} />
      {action && (
        <PaymentAction
          {...action}
          close={() => set(undefined)}
          success={(receipt) => {
            if (receipt?.id) record((prev) => [receipt, ...prev.filter((r) => r.id !== receipt.id)]);
            set(undefined);
            note('Request received. Check the updated payment status.');
          }}
        />
      )}
    </article>
  );
}

function PaymentAction({
  kind,
  payment: p,
  close,
  success,
}: {
  kind: string;
  payment: Payment;
  close: () => void;
  success: (receipt?: RefundReceipt) => void;
}) {
  const [part, set] = useState(''),
    [intent, renew] = useState(key),
    t = useTask();
  const [page, go] = useState(0);
  const history = useData<{
    totalRefunded: string;
    remainingRefundable: string;
    hasMore: boolean;
    refunds: (RefundReceipt & { created_at: string })[];
  }>(
    '/payments/' + p.id + '/refunds?page=' + page + '&size=5',
    kind === 'Refund' || kind === 'Payment details',
  );
  const summary = history.data;
  const refund = kind === 'Refund',
    reason = kind === 'Dispute';
  return (
    <Modal title={refund ? 'Refund payment' : kind} close={close} busy={t.busy}>
      <div className="inset">
        <small>Original payment</small>
        <h2>{money(p.amount)}</h2>
        <Status value={p.status} />
        <p>
          {p.id}
          <Copy value={p.id} />
        </p>
        {p.destination_wallet && <p>Recipient · {p.destination_wallet}</p>}
        {p.transfer_id && <p>Transfer · {p.transfer_id}</p>}
      </div>
      {(refund || kind === 'Payment details') && (
        <>
          <State query={history} />
          {summary && (
            <section aria-label="Refund history">
              <p>
                Previously refunded {money(summary.totalRefunded)} · Remaining refundable{' '}
                {money(summary.remainingRefundable)}
              </p>
              {summary.refunds.map((r) => (
                <div className="line wrap" key={r.id}>
                  <b>{money(r.amount)}</b>
                  <Status value={r.status} />
                  <small>
                    {date(r.created_at)} · {r.id}
                  </small>
                </div>
              ))}
              {(page > 0 || summary.hasMore) && <Pages page={page} set={go} more={summary.hasMore} />}
            </section>
          )}
        </>
      )}
      {kind !== 'Payment details' && (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const amount = part.trim();
            if (refund && !summary) return t.fail('Wait for the refund balance.');
            if (refund && amount) {
              const error = amountError(amount, summary?.remainingRefundable ?? p.amount);
              if (error)
                return t.fail(
                  error.startsWith('Insufficient') ? 'Amount exceeds the refundable balance.' : error,
                );
            }
            if (reason && !amount) return t.fail('Describe the problem.');
            void t.run(async () => {
              const url = '/payments/' + p.id + '/';
              let receipt: RefundReceipt | undefined;
              if (refund) {
                const response = await api.post<RefundReceipt>(url + 'refund', null, {
                  params: amount ? { amount } : {},
                  headers: { 'Idempotency-Key': intent },
                });
                receipt = response.data;
              } else if (reason) await api.post(url + 'dispute', { reason: amount });
              else await api.post(url + 'cancel');
              await refresh();
              success(receipt);
            });
          }}
        >
          {refund ? (
            <>
              <label>
                Refund amount in INR
                <input
                  disabled={t.busy}
                  inputMode="decimal"
                  value={part}
                  onChange={(e) => {
                    set(e.target.value);
                    renew(key());
                    t.fail('');
                  }}
                  aria-describedby="refund-help"
                />
              </label>
              <small id="refund-help">Leave blank to refund the entire remaining balance.</small>
            </>
          ) : reason ? (
            <label>
              Reason
              <textarea required maxLength={500} value={part} onChange={(e) => set(e.target.value)} />
            </label>
          ) : (
            <p>Cancel this pending payment? Settlement may already have started.</p>
          )}
          <ErrorText text={t.error} />
          <div className="actions">
            <button disabled={t.busy} type="button" onClick={close}>
              Go back
            </button>
            <button className="primary" disabled={t.busy}>
              {refund ? 'Confirm refund' : reason ? 'Submit dispute' : 'Confirm cancellation'}
            </button>
          </div>
        </form>
      )}
    </Modal>
  );
}
