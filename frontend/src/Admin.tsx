import { useState } from 'react';
import { BarChart, Bar, ResponsiveContainer, XAxis, Tooltip } from 'recharts';
import { api, ErrorText, Modal, money, refresh, State, useTask, useData } from './ui';
function Management() {
  const refunds = useData<{ id: string; amount: number }[]>('/admin/refunds');
  const cases = useData<{ id: string; payment_id: string; reason: string }[]>('/admin/disputes');
  const review = useTask(),
    [choice, choose] = useState<{ id: string; approve: boolean }>();
  const resolve = (id: string, approve: boolean) => choose({ id, approve });
  return (
    <>
      <State query={refunds} />
      {choice && (
        <Modal
          title={choice.approve ? 'Refund remaining amount' : 'Reject dispute'}
          busy={review.busy}
          close={() => choose(undefined)}
        >
          <form
            onSubmit={(e) => {
              e.preventDefault();
              const decision = String(new FormData(e.currentTarget).get('decision')).trim();
              if (!decision) return review.fail('Enter a reason');
              void review.run(async () => {
                await api.post('/admin/disputes/' + choice.id + '/resolve', {
                  approve: choice.approve,
                  decision,
                });
                choose(undefined);
                await refresh();
              });
            }}
          >
            <label>
              Decision reason
              <input name="decision" required />
            </label>
            <ErrorText text={review.error} />
            <button disabled={review.busy}>Confirm decision</button>
          </form>
        </Modal>
      )}
      <h2>Open disputes</h2>
      {cases.isError && <p role="alert">Unable to load or resolve disputes. Refresh and try again.</p>}
      {cases.data?.length === 0 && <p>No open disputes.</p>}
      {cases.data?.map((c) => (
        <div className="row" key={c.id}>
          <small>{c.payment_id}</small>
          {c.reason}
          <button disabled={review.busy} onClick={() => resolve(c.id, true)}>
            Approve refund
          </button>
          <button disabled={review.busy} onClick={() => resolve(c.id, false)}>
            Reject
          </button>
        </div>
      ))}
      <h2>Refunds</h2>
      {refunds.data?.map((r) => (
        <div className="row" key={r.id}>
          <small>{r.id}</small>
          {money(r.amount)}
        </div>
      ))}
      <Reconciliation />
    </>
  );
}

function Reconciliation() {
  const snapshot = useData<{ wallets: number; mismatches: number }>('/admin/reconciliation');
  return (
    <article>
      <State query={snapshot} />
      <h2>Ledger checks</h2>
      {snapshot.data && (
        <p>
          {snapshot.data.mismatches} mismatches across {snapshot.data.wallets} wallets
        </p>
      )}
    </article>
  );
}
export default function Admin() {
  const analytics = useData<{ day: string; volume: number }[]>('/admin/analytics');
  const accounts = useData<{ id: string; email: string; role: string }[]>('/admin/accounts');
  const overview = useData<Record<string, number>>('/admin/overview', true, true);
  const queue = useData<{ status: string; jobs: number; retries: number }[]>('/admin/queue', true, true);
  return (
    <>
      <State query={overview} />
      <State query={analytics} />
      <State query={accounts} />
      <div className="tiles">
        {Object.entries(overview.data ?? {}).map(([k, v]) => (
          <article key={k}>
            {k}
            <h2>{k === 'volume' ? money(v) : v}</h2>
          </article>
        ))}
      </div>
      <article>
        <h2>Job delivery</h2>
        {queue.data?.map((q) => (
          <p key={q.status}>
            {q.status} / {q.jobs} jobs / {q.retries} retries
          </p>
        ))}
        <h2>Daily volume in INR</h2>
        <ResponsiveContainer width="100%" height={230}>
          <BarChart data={analytics.data?.slice().reverse()}>
            <XAxis dataKey="day" />
            <Tooltip />
            <Bar maxBarSize={72} dataKey="volume" fill="#00776e" />
          </BarChart>
        </ResponsiveContainer>
        <Management />
        <h2>Accounts</h2>
        {accounts.data?.map((a) => (
          <div className="row" key={a.id}>
            {a.email}
            <b>{a.role}</b>
          </div>
        ))}
        {queue.isError && <p role="alert">Could not load queue</p>}
      </article>
    </>
  );
}
