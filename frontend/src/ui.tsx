import { useEffect, useRef, useState, type ReactNode } from 'react';
import { useQuery, QueryClient } from '@tanstack/react-query';
import axios from 'axios';
import { getAccessToken } from './authToken';

export const client = new QueryClient({
  defaultOptions: { queries: { retry: false, staleTime: 15000, refetchOnWindowFocus: false } },
});
export const api = axios.create({
  baseURL: (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8181') + '/api/v1',
  timeout: 15000,
  transformResponse: [
    (raw: unknown) => {
      if (typeof raw !== 'string' || !raw) return raw;
      // Modern engines expose the original JSON numeral. Keep decimal text for financial values.
      return JSON.parse(raw, (key: string, value: unknown, context?: { source?: string }) =>
        typeof value === 'number' &&
        [
          'amount',
          'balance',
          'volume',
          'ledgerBalance',
          'originalAmount',
          'totalRefunded',
          'remainingRefundable',
        ].includes(key)
          ? (context?.source ?? String(value))
          : value,
      );
    },
  ],
});
api.interceptors.request.use((c) => {
  if (getAccessToken()) c.headers.set('Authorization', 'Bearer ' + getAccessToken());
  return c;
});
api.interceptors.response?.use(
  (r) => r,
  (error) => {
    if (
      error.response?.status === 401 &&
      getAccessToken() &&
      error.config?.headers?.Authorization === 'Bearer ' + getAccessToken()
    )
      window.dispatchEvent(new Event('session-expired'));
    return Promise.reject(error);
  },
);
export type Decimal = string | number;
export type Wallet = { id: string; balance: Decimal };
export type Contact = { wallet_id: string; nickname: string };
export type Entry = { operation_id: string; amount: Decimal; created_at: string };
export type Payment = {
  id: string;
  amount: Decimal;
  status: string;
  created_at: string;
  destination_wallet: string;
  transfer_id?: string;
};
export function useData<T>(url: string, enabled = true, poll = false) {
  return useQuery<T>({
    queryKey: [url],
    enabled,
    queryFn: async ({ signal }) => (await api.get<T>(url, { signal })).data,
    refetchInterval: poll ? 5000 : false,
  });
}
export const refresh = () => client.invalidateQueries();
export function explain(e: unknown) {
  const status = axios.isAxiosError(e) ? e.response?.status : 0;
  return status === 403
    ? 'You do not have permission for this action.'
    : status === 404
      ? 'Record not found. Check the reference.'
      : status === 409
        ? 'Conflicting request. Check the latest status.'
        : status === 400
          ? 'Check the request details and limits.'
          : 'Unable to confirm the request. Check your connection and history before retrying.';
}
export function useTask() {
  const [busy, set] = useState(false),
    [error, fail] = useState(''),
    lock = useRef(false);
  async function run(task: () => Promise<unknown>) {
    if (lock.current) return;
    lock.current = true;
    set(true);
    fail('');
    try {
      await task();
    } catch (e) {
      fail(explain(e));
    } finally {
      set(false);
      lock.current = false;
    }
  }
  return { busy, error, fail, run };
}
export const money = (value: Decimal) =>
  new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' }).format(value as number);
export const date = (iso: string) =>
  new Date(iso).toLocaleString('en-IN', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  });
export const short = (id?: string) => (id ? id.slice(0, 8) + '…' + id.slice(-4) : '—');
export const key = () => crypto.randomUUID();
export async function download(path: string, csv = false) {
  const r = await api.get<Blob>(path + (csv ? '/export' : '/document'), { responseType: 'blob' });
  const a = document.createElement('a');
  a.href = URL.createObjectURL(r.data);
  a.download = path.split('/').pop() + (csv ? '.csv' : '.pdf');
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 5000);
}
const paths = {
  home: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  wallet: 'M20 8V5H5a2 2 0 0 0 0 4h16v11H5a2 2 0 0 1-2-2V7M21 13h-5v3h5',
  send: 'M3 10 21 3l-7 18-3-8-8-3Zm8 3L21 3',
  history: 'M3 11a9 9 0 1 1 2 7M3 4v7h6m3-4v6l3 2',
  people:
    'M15 20v-2a4 4 0 0 0-4-4H7a4 4 0 0 0-4 4v2M9 4a4 4 0 1 0 .01 8A4 4 0 0 0 9 4M16 5a3 3 0 0 1 0 6m1 3q4 1 4 6',
  hook: 'M8 5 2 12l6 7m8-14 6 7-6 7m-2-16-4 18',
  plus: 'M12 5v14M5 12h14',
  eye: 'M2 12Q12 -3 22 12Q12 27 2 12M12 9a3 3 0 1 0 .01 6A3 3 0 0 0 12 9',
  moon: 'M20 15A9 9 0 0 1 9 4 9 9 0 1 0 20 15Z',
  sun: 'M12 7a5 5 0 1 0 .01 10A5 5 0 0 0 12 7M12 1v2m0 18v2M1 12h2m18 0h2M4 4l2 2m12 12 2 2M4 20l2-2M18 6l2-2',
  copy: 'M9 9h11v12H9zM5 16H4V3h11v2',
  close: 'M5 5l14 14M5 19 19 5',
  menu: 'M3 6h18M3 12h18M3 18h18',
  up: 'M5 19 19 5M6 5h13v13',
  down: 'M19 5 5 19m0-13v13h13',
  right: 'M4 12h16m-6-6 6 6-6 6',
  check: 'M4 12l5 5L20 6',
  export: 'M12 3v12m-5-5 5 5 5-5M3 16v5h18v-5',
  exit: 'M10 4H4v16h6m-1-8h12m-5-5 5 5-5 5',
  settings: 'M4 7h7m4 0h5M4 17h3m4 0h9M11 4v6h4V4zM7 14v6h4v-6z',
  shield: 'M12 2 3 6v5q0 7 9 11 9-4 9-11V6zM8 12l3 3 5-6',
};
export type SymbolName = keyof typeof paths;
export function Icon({ name }: { name: SymbolName }) {
  return (
    <svg
      aria-hidden="true"
      width="20"
      height="20"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinejoin="round"
      strokeLinecap="round"
    >
      <path d={paths[name]} />
    </svg>
  );
}
export function Logo() {
  return (
    <strong className="logo">
      <svg width="36" height="36" viewBox="0 0 40 40" aria-hidden="true">
        <path fill="#10c49a" d="M2 21 14 4h24L26 21H16L6 36H1l10-15zm13 3h10L16 36H7z" />
      </svg>
      Flow
    </strong>
  );
}
export function Waves() {
  return (
    <svg className="waves" viewBox="0 0 540 360" preserveAspectRatio="none" aria-hidden="true">
      {Array.from({ length: 40 }, (_, i) => (
        <path
          key={i}
          d={
            'M-40 ' +
            (345 + i * 4) +
            ' C210 ' +
            (120 + i * 9) +
            ' 280 ' +
            (490 - i * 11) +
            ' 580 ' +
            (-100 + i * 8)
          }
          stroke="currentColor"
          fill="none"
          opacity={0.24 + i * 0.012}
        />
      ))}
    </svg>
  );
}
export function Copy({ value }: { value: string }) {
  const [msg, set] = useState('');
  return (
    <>
      <button
        className="icon"
        aria-label="Copy reference"
        onClick={async () => {
          try {
            await navigator.clipboard.writeText(value);
            set('Copied');
          } catch {
            set('Select and copy manually');
          }
        }}
      >
        <Icon name="copy" />
      </button>
      {msg && <small role="status">{msg}</small>}
    </>
  );
}
export function Status({ value }: { value: string }) {
  return <span className={'badge ' + value}>{value.replaceAll('_', ' ')}</span>;
}
export function ErrorText({ text }: { text?: string }) {
  return text ? (
    <p className="error" role="alert">
      {text}
    </p>
  ) : null;
}
export function State({
  query,
  empty = 'No entries yet.',
}: {
  query: { isLoading: boolean; isError: boolean; data?: unknown; refetch: () => unknown };
  empty?: string;
}) {
  if (query.isError)
    return (
      <div role="alert">
        Could not load data. <button onClick={() => query.refetch()}>Retry</button>
      </div>
    );
  if (query.isLoading)
    return (
      <p role="status" className="loading">
        Loading…
      </p>
    );
  return Array.isArray(query.data) && !query.data.length ? <p className="empty">{empty}</p> : null;
}
export function Modal({
  title,
  close,
  children,
  busy = false,
}: {
  title: string;
  close: () => void;
  children: ReactNode;
  busy?: boolean;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const opener = document.activeElement as HTMLElement;
    const d = ref.current!;
    if (d.showModal) d.showModal();
    else d.setAttribute('open', '');
    d.querySelector<HTMLElement>('input,textarea')?.focus();
    return () => {
      d.close?.();
      opener?.focus();
    };
  }, []);
  return (
    <dialog
      ref={ref}
      aria-label={title}
      onCancel={(e) => {
        e.preventDefault();
        if (!busy) close();
      }}
    >
      <div className="between">
        <h2>{title}</h2>
        <button className="icon" disabled={busy} onClick={close} aria-label="Close">
          <Icon name="close" />
        </button>
      </div>
      {children}
    </dialog>
  );
}
export function Pages({ page, set, more }: { page: number; set: (n: number) => void; more: boolean }) {
  return (
    <div className="between pages">
      <button disabled={!page} onClick={() => set(page - 1)}>
        Previous
      </button>
      <span>Page {page + 1}</span>
      <button disabled={!more} onClick={() => set(page + 1)}>
        Next
      </button>
    </div>
  );
}
