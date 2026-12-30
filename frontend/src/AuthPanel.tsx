import React, { useState } from 'react';
import axios from 'axios';
import { z } from 'zod';
import { Icon, Logo, Waves, ErrorText } from './ui';
import { getAccessToken, setAccessToken } from './authToken';

const api = axios.create({ baseURL: import.meta.env.VITE_API_BASE_URL || 'http://localhost:8181' });
const credentials = z.object({ email: z.email(), password: z.string().min(12) });
type Tokens = { accessToken: string; refreshToken: string };

export type User = { id: string; email: string; role: string };
export function AuthPanel({ onChange }: { onChange?: (user: User | null) => void } = {}) {
  const [visible, show] = useState(false);
  const [mode, choose] = useState<'register' | 'login'>('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [tokens, setTokens] = useState<Tokens | null>(null);
  const [profile, setProfile] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  async function authenticate(mode: 'login' | 'register') {
    if (busy) return;
    const parsed = credentials.safeParse({ email, password });
    if (!parsed.success) {
      setError('Enter a valid email and a password of at least 12 characters');
      return;
    }
    setBusy(true);
    setError('');
    try {
      const result = (await api.post<Tokens>(`/api/v1/auth/${mode}`, parsed.data)).data;
      setPassword('');
      choose('login');
      show(false);
      setTokens(result);
      setAccessToken(result.accessToken);
      const me = (
        await api.get('/api/v1/auth/me', { headers: { Authorization: `Bearer ${result.accessToken}` } })
      ).data;
      onChange?.(me);
      setProfile(`${me.email} (${me.role})`);
    } catch {
      setTokens(null);
      setAccessToken(null);
      setError(
        mode === 'login'
          ? 'Sign-in failed. Check your credentials and connection.'
          : 'Registration failed. Check your email or try signing in.',
      );
    } finally {
      setBusy(false);
    }
  }
  React.useEffect(() => {
    if (!tokens) return;
    const timer = window.setTimeout(async () => {
      try {
        const next = (
          await api.post<Tokens>('/api/v1/auth/refresh', { refreshToken: tokens.refreshToken })
        ).data;
        if (getAccessToken() === tokens.accessToken) {
          setAccessToken(next.accessToken);
          setTokens(next);
        }
      } catch {
        if (getAccessToken() === tokens.accessToken) {
          setTokens(null);
          setAccessToken(null);
          onChange?.(null);
          setError('Session expired. Sign in again.');
        }
      }
    }, 840000);
    return () => clearTimeout(timer);
  }, [tokens]);
  async function logout() {
    if (!tokens) return;
    try {
      await api.post(
        '/api/v1/auth/logout',
        { refreshToken: tokens.refreshToken },
        { headers: { Authorization: 'Bearer ' + tokens.accessToken } },
      );
    } catch {
      setError('Signed out locally. Server logout could not be confirmed.');
    } finally {
      setEmail('');
      setPassword('');
      onChange?.(null);
      setAccessToken(null);
      setTokens(null);
      setProfile('');
    }
  }
  React.useEffect(() => {
    function expire() {
      setAccessToken(null);
      setTokens(null);
      setPassword('');
      onChange?.(null);
      setError('Session expired. Sign in again.');
    }
    window.addEventListener('session-expired', expire);
    return () => window.removeEventListener('session-expired', expire);
  }, [onChange]);
  if (tokens)
    return (
      <details className="profile">
        <summary>
          <span className="avatar">{email[0]?.toUpperCase()}</span>
          <span>{email.split('@')[0]}</span>⌄
        </summary>
        <div className="popover">
          <small>{profile}</small>
          {onChange && (
            <button
              onClick={() => {
                window.history.pushState({}, '', '/account');
                window.dispatchEvent(new PopStateEvent('popstate'));
                document.querySelector('.profile')?.removeAttribute('open');
              }}
            >
              My account
            </button>
          )}
          <button onClick={logout}>
            <Icon name="exit" />
            Log out
          </button>
        </div>
      </details>
    );
  const signup = mode === 'register';
  return (
    <main className="auth">
      <section className="brand">
        <Logo />
        <div className="pitch">
          <span className="kicker">DIGITAL WALLET / INR</span>
          <h1>
            Your money,
            <br />
            <em>in motion.</em>
          </h1>
          <p>Send, track and reconcile payments in one secure workspace.</p>
        </div>
        <Waves />
        <div className="seal">
          <Icon name="shield" /> Simulation only · No real money
        </div>
      </section>
      <section className="access">
        <form
          className="stack"
          noValidate
          onSubmit={(e) => {
            e.preventDefault();
            void authenticate(mode);
          }}
        >
          <div className="tabs">
            {(['login', 'register'] as const).map((m) => (
              <button
                type="button"
                key={m}
                disabled={busy}
                aria-pressed={mode === m}
                onClick={() => {
                  choose(m);
                  setError('');
                  show(false);
                }}
              >
                {m === 'login' ? 'Sign in' : 'Create account'}
              </button>
            ))}
          </div>
          <div>
            <h1>{signup ? 'Create your wallet' : 'Welcome back'}</h1>
            <p>
              {signup
                ? 'Register with a synthetic email to get started.'
                : 'Log in to your Flow wallet.'}
            </p>
          </div>
          <label>
            Email
            <input
              type="email"
              autoComplete="username"
              placeholder="you@example.test"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
          </label>
          <div>
            <label htmlFor="secret">Password</label>
            <div className="password">
              <input
                id="secret"
                type={visible ? 'text' : 'password'}
                autoComplete={signup ? 'new-password' : 'current-password'}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
                aria-describedby="requirements"
              />
              <button
                type="button"
                className="icon"
                aria-label={visible ? 'Hide password' : 'Show password'}
                onClick={() => show(!visible)}
              >
                <Icon name="eye" />
              </button>
            </div>
            <small id="requirements">Use at least 12 characters. Never reuse a real password.</small>
          </div>
          <ErrorText text={error} />
          <button className="primary" disabled={busy}>
            {busy ? 'Please wait…' : signup ? 'Register' : 'Log in'}
            <Icon name="right" />
          </button>
          {!signup && (
            <div className="center">
              New to Flow?{' '}
              <button
                className="text"
                type="button"
                disabled={busy}
                onClick={() => {
                  choose('register');
                  setError('');
                }}
              >
                Register
              </button>
            </div>
          )}
        </form>
      </section>
    </main>
  );
}
