import { lazy, Suspense, useState } from 'react';
import { Routes, Route, Navigate, Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import type { User } from './AuthPanel';
import {
  api,
  Copy,
  Modal,
  Status,
  ErrorText,
  Icon,
  money,
  refresh,
  State,
  useData,
  useTask,
  Waves,
  type Entry,
  type Wallet,
  type Contact,
} from './ui';
import { Deposit, Beneficiary, Send, type Checkout } from './Journey';
import { Statement, Payments } from './History';
const Hooks = lazy(() => import('./Webhooks'));
const Operations = lazy(() => import('./Admin'));
const Chart = lazy(() => import('./Chart'));

function Account({ user }: { user: User }) {
  const profile = useData<{ display_name: string; phone: string }>('/users/' + user.id);
  const notes = useData<{ id: string; topic: string }[]>('/users/' + user.id + '/notifications');
  const t = useTask(),
    [done, set] = useState(false);
  return (
    <div className="grid">
      <article>
        <h2>Personal details</h2>
        <p>{user.email}</p>
        <State query={profile} />
        {profile.data && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              const values = Object.fromEntries(new FormData(e.currentTarget));
              set(false);
              void t.run(async () => {
                await api.put('/users/' + user.id, values);
                set(true);
                await refresh();
              });
            }}
          >
            <label>
              Display name
              <input name="displayName" defaultValue={profile.data.display_name} required />
            </label>
            <label>
              Phone
              <input name="phone" defaultValue={profile.data.phone ?? ''} />
            </label>
            <button disabled={t.busy} className="primary">
              Save profile
            </button>
            <ErrorText text={t.error} />
            {done && <p role="status">Saved</p>}
          </form>
        )}
      </article>
      <article>
        <h2>Notifications</h2>
        <State query={notes} />
        {notes.data?.map((n) => (
          <div className="line" key={n.id}>
            {n.topic}
          </div>
        ))}
      </article>
    </div>
  );
}
function Balance({ wallet, send, deposit }: { wallet: Wallet; send: () => void; deposit: () => void }) {
  const [hidden, toggle] = useState(false);
  return (
    <section className="balance">
      <Waves />
      <div className="between">
        <span>
          Available balance{' '}
          <button
            className="icon"
            aria-label={hidden ? 'Show balance' : 'Hide balance'}
            onClick={() => toggle(!hidden)}
          >
            <Icon name="eye" />
          </button>
        </span>
        <span className="currency">INR</span>
      </div>
      <h1>{hidden ? '••••••' : money(wallet.balance)}</h1>
      <div className="walletid">
        Wallet · {wallet.id} <Copy value={wallet.id} />
      </div>
      <div className="actions">
        <button className="send" onClick={send}>
          <Icon name="send" />
          Send payment
        </button>
        <button onClick={deposit}>
          <Icon name="plus" />
          Deposit
        </button>
      </div>
    </section>
  );
}
function Activity({ id }: { id: string }) {
  const ledger = useData<Entry[]>('/wallets/' + id + '/ledger');
  return (
    <article>
      <h2>Wallet activity</h2>
      <small>Latest 20 entries · INR</small>
      <State query={ledger} empty="Deposit demo money to see activity." />
      {!!ledger.data?.length && (
        <Suspense fallback={<p>Loading chart…</p>}>
          <Chart
            rows={ledger.data
              .slice(0, 20)
              .reverse()
              .map((x) => ({
                name: new Date(x.created_at).toLocaleDateString('en-IN'),
                amount: Number(x.amount),
              }))}
          />
        </Suspense>
      )}
    </article>
  );
}
function Check({ id }: { id: string }) {
  const balance = useData<{ reconciled: boolean; ledgerBalance: number }>(
    '/wallets/' + id + '/reconciliation',
  );
  return (
    <article>
      <h2>Reconciliation</h2>
      <State query={balance} />
      {balance.data && (
        <>
          <p>
            {balance.data.reconciled
              ? 'Ledger and balances match'
              : 'Balance mismatch · Request a review'}
          </p>
          <b>Journal total {money(balance.data.ledgerBalance)}</b>
        </>
      )}
    </article>
  );
}
function WalletArea({ user, view }: { user: User; view: string }) {
  const wallet = useQuery({
    queryKey: ['wallet', user.id],
    queryFn: async () =>
      (await api.post<Wallet>('/wallets', null, { params: { ownerId: user.id } })).data,
  });
  const checkout = useData<Checkout[]>('/wallets/' + wallet.data?.id + '/checkout', !!wallet.data, true);
  const latest = checkout.data?.[0];
  const [snapshot, remember] = useState<Checkout>();
  const removal = useTask();
  const saved = useData<Contact[]>('/beneficiaries');
  const [mode, set] = useState(''),
    [contact, select] = useState<Contact>(),
    [q, search] = useState('');
  if (wallet.isLoading)
    return (
      <p role="status" className="loading">
        Opening wallet...
      </p>
    );
  if (!wallet.data)
    return (
      <p role="alert">
        Could not open your wallet. <button onClick={() => wallet.refetch()}>Retry</button>
      </p>
    );
  const w = wallet.data,
    id = w.id,
    contacts = saved.data ?? [];
  const choose = (next: string, c?: Contact) => {
    remember(latest);
    removal.fail('');
    select(c);
    set(next);
  };
  const close = () => {
    set('');
    void checkout.refetch();
  };
  const all = view === 'contacts';
  const filtered = contacts.filter((c) =>
    (c.nickname + ' ' + c.wallet_id).toLowerCase().includes(q.toLowerCase()),
  );
  const people = (
    <article>
      <div className="between">
        <h2>{all ? 'Saved beneficiaries' : 'Quick send'}</h2>
        <button onClick={() => choose('save')} className="text">
          <Icon name="plus" />
          Add
        </button>
      </div>
      {all ? (
        <label>
          Search beneficiaries
          <input value={q} onChange={(e) => search(e.target.value)} />
        </label>
      ) : (
        <small>Select a saved recipient</small>
      )}
      <State query={saved} empty="Save a wallet to send money faster." />
      {all && contacts.length > 0 && !filtered.length && <p>No matching beneficiaries</p>}
      <div className={all ? '' : 'people'}>
        {filtered.slice(0, all ? undefined : 4).map((c) => (
          <div key={c.wallet_id} className="person">
            <button onClick={() => choose('send', c)} title={c.wallet_id}>
              <span className="avatar">{c.nickname[0].toUpperCase()}</span>
              <b>{c.nickname}</b>
              {all && <small>{c.wallet_id}</small>}
            </button>
            {all && (
              <div className="actions">
                <button onClick={() => choose('save', c)}>Rename</button>
                <button onClick={() => choose('delete', c)}>Delete</button>
              </div>
            )}
          </div>
        ))}
      </div>
      {!all && <Link to="/beneficiaries">Manage beneficiaries →</Link>}
    </article>
  );
  const hero = <Balance wallet={w} send={() => choose('send')} deposit={() => choose('deposit')} />;
  return (
    <>
      {checkout.isError && (
        <p role="alert">
          Cannot check recent payments.{' '}
          <button onClick={() => checkout.refetch()}>Retry checkout</button>
        </p>
      )}
      {latest && (
        <article className="between">
          <div>
            <b>Latest tracked payment · {money(latest.amount)}</b> <Status value={latest.status} />
            <small>
              To {latest.destination_wallet} · {latest.payment_id ?? 'Awaiting submission'}
            </small>
          </div>
          {latest.status === 'PREPARED' && (
            <button onClick={() => choose('retire')}>Retire checkout</button>
          )}
          <button onClick={() => choose('recover')}>
            {latest.payment_id ? 'Check payment status' : 'Recover payment'}
          </button>
        </article>
      )}
      {wallet.isError && (
        <p role="alert">
          Balance may be outdated. <button onClick={() => wallet.refetch()}>Refresh</button>
        </p>
      )}
      {view === 'overview' ? (
        <>
          <div className="between welcome">
            <div>
              <h1>Welcome, {user.email.split('@')[0]}</h1>
              <p>Your wallet at a glance</p>
            </div>
            <button onClick={() => wallet.refetch()} disabled={wallet.isFetching}>
              {wallet.isFetching ? 'Refreshing…' : 'Refresh balance'}
            </button>
          </div>
          <div className="grid">
            {hero}
            {people}
            <Statement id={id} compact />
            <Activity id={id} />
          </div>
          <Payments id={id} />
        </>
      ) : all ? (
        people
      ) : view === 'wallet' ? (
        <>
          <div className="grid">
            {hero}
            <Check id={id} />
          </div>
          <Statement id={id} />
        </>
      ) : (
        <>
          <Statement id={id} />
          <Payments id={id} />
        </>
      )}
      {mode === 'deposit' && <Deposit wallet={w} close={close} />}
      {(mode === 'send' || mode === 'recover') && (
        <Send
          wallet={w}
          initial={contact?.wallet_id}
          saved={contacts}
          close={close}
          previous={snapshot?.intent_id}
          recovery={mode === 'recover' ? snapshot : undefined}
          checked={checkout.isSuccess}
        />
      )}
      {mode === 'retire' && snapshot && (
        <Modal title="Retire checkout" close={close} busy={removal.busy}>
          <p>Stop the unsubmitted payment of {money(snapshot.amount)} to {snapshot.destination_wallet}?
            This permanently blocks retries with this reference. Accepted payments stay intact.</p>
          <ErrorText text={removal.error} />
          <button disabled={removal.busy} onClick={close}>Keep checkout</button>
          <button disabled={removal.busy} onClick={() => removal.run(async () => {
            try {
              await api.delete('/wallets/' + id + '/checkout', {
                headers: { 'Idempotency-Key': snapshot.intent_id },
              });
              close();
            } catch {
              removal.fail('Retirement unconfirmed. Close and check payment status before proceeding.');
              void checkout.refetch();
            }
          })}>Confirm retirement</button>
        </Modal>
      )}
      {mode === 'delete' && contact && (
        <Modal title="Delete beneficiary" close={close} busy={removal.busy}>
          <p>
            Remove {contact.nickname} ({contact.wallet_id}) from saved recipients? Transaction history
            stays intact.
          </p>
          <ErrorText text={removal.error} />
          <button disabled={removal.busy} onClick={close}>
            Keep beneficiary
          </button>
          <button
            disabled={removal.busy}
            onClick={() =>
              removal.run(async () => {
                await api.delete('/beneficiaries/' + contact.wallet_id);
                await saved.refetch();
                close();
              })
            }
          >
            Confirm deletion
          </button>
        </Modal>
      )}
      {mode === 'save' && <Beneficiary wallet={w} edit={contact} close={close} />}
    </>
  );
}
export default function Workspace({ user }: { user: User }) {
  return (
    <Routes>
      {Object.entries({
        '/': 'overview',
        '/wallet': 'wallet',
        '/history': 'history',
        '/beneficiaries': 'contacts',
      }).map(([path, view]) => (
        <Route key={path} path={path} element={<WalletArea key={path} user={user} view={view} />} />
      ))}
      <Route path="/account" element={<Account user={user} />} />
      <Route path="/webhooks" element={<Hooks />} />
      {user.role === 'ADMIN' && <Route path="/admin" element={<Operations />} />}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
