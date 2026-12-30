import { useState } from 'react';
import { api, State, Pages, Status, ErrorText, Modal, useData, useTask, refresh, date } from './ui';
type Hook = { id: string; destination: string; enabled: boolean };
type Delivery = {
  id: string;
  type: string;
  status: string;
  eventId: string;
  attempts: number;
  createdAt: string;
};
type Attempt = { attempt: number; outcome: string; httpStatus?: number; startedAt: string };
function Attempts({ path }: { path: string }) {
  const [page, set] = useState(0);
  const log = useData<Attempt[]>(path + '/attempts?page=' + page + '&size=20');
  return (
    <div className="inset">
      <State query={log} />
      {log.data?.map((a) => (
        <p key={a.attempt}>
          #{a.attempt} · {date(a.startedAt)} · {a.outcome} {a.httpStatus}
        </p>
      ))}
      <Pages page={page} set={set} more={log.data?.length === 20} />
    </div>
  );
}
function Deliveries({ id, enabled, retry }: { id: string; enabled: boolean; retry: (path: string) => void }) {
  const [page, set] = useState(0),
    [failed, toggle] = useState(false),
    [current, open] = useState('');
  const url = '/webhooks/' + id + '/deliveries';
  const list = useData<Delivery[]>(url + '?failed=' + failed + '&page=' + page + '&size=20');
  return (
    <section>
      <label>
        <input
          type="checkbox"
          checked={failed}
          onChange={() => {
            toggle(!failed);
            set(0);
          }}
        />{' '}
        Failed deliveries only
      </label>
      <State query={list} />
      {list.data?.map((d) => (
        <div key={d.id}>
          <p>
            {d.type} · {date(d.createdAt)} <Status value={d.status} />
          </p>
          Event {d.eventId}{' '}
          <button onClick={() => open(current === d.id ? '' : d.id)}>Attempts ({d.attempts})</button>
          {current === d.id && <Attempts path={url + '/' + d.id} />}
          {enabled && d.status === 'DEAD_LETTER' && (
            <button onClick={() => retry(url + '/' + d.id + '/retry')}>Retry delivery</button>
          )}
        </div>
      ))}
      <Pages page={page} set={set} more={list.data?.length === 20} />
    </section>
  );
}
export default function Webhooks() {
  const [page, set] = useState(0),
    [view, open] = useState(''),
    [secret, show] = useState('');
  const [action, choose] = useState<{ title: string; hook?: Hook; retry?: string }>();
  const list = useData<Hook[]>('/webhooks?page=' + page + '&size=20'),
    t = useTask();
  const close = () => {
    choose(undefined);
    show('');
    t.fail('');
  };
  const hook = action?.hook,
    edit = !hook || action?.title === 'Change destination';
  return (
    <article>
      <div className="between">
        <h2>Webhook subscriptions</h2>
        <button className="primary" onClick={() => choose({ title: 'Register webhook' })}>
          Register webhook
        </button>
      </div>
      <p>
        Use an allowlisted test receiver. Secrets appear once after registration, replacement or
        rotation.
      </p>
      <State query={list} empty="No subscriptions yet." />
      {list.data?.map((h) => (
        <div className="inset" key={h.id}>
          <h3>{h.destination}</h3>
          <p>
            {h.enabled ? 'Enabled' : 'Disabled'} · {h.id}
          </p>
          <div className="actions">
            <button onClick={() => open(view === h.id ? '' : h.id)}>Delivery history</button>
            {['Change destination', h.enabled ? 'Disable' : 'Enable', 'Rotate secret', 'Delete'].map(
              (title) => (
                <button key={title} onClick={() => choose({ hook: h, title })}>
                  {title}
                </button>
              ),
            )}
          </div>
          {view === h.id && (
            <Deliveries
              id={h.id} enabled={h.enabled}
              retry={(retry) => choose({ title: 'Retry delivery', hook: h, retry })}
            />
          )}
        </div>
      ))}
      <Pages page={page} set={set} more={list.data?.length === 20} />
      {action && (
        <Modal title={action.title} close={close} busy={t.busy}>
          {secret ? (
            <>
              <p>Save securely now. Closing hides this secret.</p>
              <code>{secret}</code>
              <button onClick={close}>Done</button>
            </>
          ) : (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                const destination = new FormData(e.currentTarget).get('destination');
                void t.run(async () => {
                  const url = '/webhooks/' + hook?.id;
                  const response = action.retry
                    ? await api.post(action.retry)
                    : !hook
                      ? await api.post('/webhooks', { destination })
                      : edit
                        ? await api.put(url, { destination })
                        : action.title === 'Delete'
                          ? await api.delete(url)
                          : action.title === 'Rotate secret'
                            ? await api.post(url + '/rotate')
                            : await api.put(url + '/state', { enabled: !hook.enabled });
                  if (response.data?.secret) show(response.data.secret);
                  else close();
                  await refresh();
                });
              }}
            >
              <p>{hook?.destination}</p>
              {edit && (
                <label>
                  Destination URL
                  <input name="destination" type="url" required defaultValue={hook?.destination} />
                </label>
              )}
              <p>
                Confirm this operation. Replacement and rotation invalidate the previous secret. Deletion
                cannot be undone.
              </p>
              <ErrorText text={t.error} />
              <button className="primary" disabled={t.busy}>
                Confirm
              </button>
            </form>
          )}
        </Modal>
      )}
    </article>
  );
}
