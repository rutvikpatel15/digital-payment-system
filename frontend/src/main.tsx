import React, { lazy, Suspense, useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter, NavLink, useLocation } from 'react-router-dom';
import { QueryClientProvider } from '@tanstack/react-query';
import { AuthPanel, type User } from './AuthPanel';
import { client, Icon, Logo, type SymbolName } from './ui';
import './local.css';

const Workspace = lazy(() => import('./Workspace'));
const links: [string, string, SymbolName][] = [
  ['/', 'Overview', 'home'],
  ['/wallet', 'Wallet', 'wallet'],
  ['/history', 'Transactions', 'history'],
  ['/beneficiaries', 'Beneficiaries', 'people'],
  ['/webhooks', 'Webhooks', 'hook'],
  ['/account', 'Account', 'settings'],
];
class Boundary extends React.Component<React.PropsWithChildren, { failed: boolean }> {
  state = { failed: false };
  static getDerivedStateFromError() {
    return { failed: true };
  }
  render() {
    return this.state.failed ? (
      <article role="alert">
        This screen could not open. Check your payment history before resubmitting.{' '}
        <button onClick={() => location.reload()}>Reload</button>
      </article>
    ) : (
      this.props.children
    );
  }
}
function App() {
  const [user, set] = useState<User | null>(null),
    [collapsed, collapse] = useState(false),
    [mobile, menu] = useState(false);
  const [dark, theme] = useState(() => localStorage.getItem('flow-theme') === 'dark');
  const route = useLocation().pathname;
  useEffect(() => {
    document.documentElement.dataset.theme = dark ? 'dark' : 'light';
    localStorage.setItem('flow-theme', dark ? 'dark' : 'light');
  }, [dark]);
  useEffect(() => {
    menu(false);
    document.documentElement.scrollTop = 0;
  }, [route]);
  const nav = [...links];
  if (user?.role === 'ADMIN') nav.push(['/admin', 'Operations', 'shield']);
  const title = nav.find(([path]) => path === route)?.[1] ?? 'Overview';
  const themeButton = (
    <button className="icon" aria-label={dark ? 'Light mode' : 'Dark mode'} onClick={() => theme(!dark)}>
      <Icon name={dark ? 'sun' : 'moon'} />
    </button>
  );
  return (
    <div
      className={
        'shell ' +
        (user ? 'signed ' : 'guest ') +
        (collapsed ? 'compact ' : '') +
        (mobile ? 'menuOpen' : '')
      }
      onKeyDown={(e) => {
        if (e.key === 'Escape') menu(false);
      }}
    >
      {user && (
        <aside>
          <Logo />
          <small className="section">WORKSPACE</small>
          <nav aria-label="Workspace">
            {nav.map(([path, name, icon]) => (
              <NavLink key={path} to={path} title={name} onClick={() => menu(false)}>
                <Icon name={icon} />
                <span>{name}</span>
              </NavLink>
            ))}
          </nav>
          <div className="asideFoot">
            <Icon name="shield" />
            <span>
              Simulation mode<small>No real funds</small>
            </span>
          </div>
        </aside>
      )}
      <div className="body">
        <header>
          {user && (
            <>
              <button
                className="icon desktop"
                aria-label="Toggle sidebar"
                onClick={() => collapse(!collapsed)}
              >
                <Icon name="menu" />
              </button>
              <button
                className="icon mobile"
                aria-expanded={mobile}
                aria-label="Navigation"
                onClick={() => menu(!mobile)}
              >
                <Icon name={mobile ? 'close' : 'menu'} />
              </button>
              <strong className="grow">{title}</strong>
            </>
          )}
          {themeButton}
          <AuthPanel
            onChange={(u) => {
              client.clear();
              set(u);
              menu(false);
            }}
          />
        </header>
        {user && (
          <main className="workspace">
            <Boundary key={user.id}>
              <Suspense fallback={<p role="status">Opening wallet...</p>}>
                <Workspace user={user} />
              </Suspense>
            </Boundary>
          </main>
        )}
      </div>
    </div>
  );
}
export function LocalApp() {
  return (
    <BrowserRouter>
      <QueryClientProvider client={client}>
        <App />
      </QueryClientProvider>
    </BrowserRouter>
  );
}
if (import.meta.env.VITE_MODE === 'full') void import('./FullMode');
else if (document.getElementById('root'))
  createRoot(document.getElementById('root')!).render(<LocalApp />);
