import React, { useState } from 'react';
import axios from 'axios';
import { z } from 'zod';
import { getAccessToken, setAccessToken } from './authToken';

const api = axios.create({ baseURL: import.meta.env.VITE_API_BASE_URL || 'http://localhost:8181' });
const credentials = z.object({ email: z.email(), password: z.string().min(12) });
type Tokens = { accessToken: string; refreshToken: string };

export type User = {id:string;email:string;role:string}
export function AuthPanel({onChange}:{onChange?:(user:User|null)=>void}={}) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [tokens, setTokens] = useState<Tokens | null>(null);
  const [profile, setProfile] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  async function authenticate(mode: 'login' | 'register') {
    const parsed = credentials.safeParse({ email, password });
    if (!parsed.success) { setError('Enter a valid email and a password of at least 12 characters'); return; }
    setBusy(true); setError('');
    try {
      const result = (await api.post<Tokens>(`/api/v1/auth/${mode}`, parsed.data)).data;
      setPassword('');
      setTokens(result);
      setAccessToken(result.accessToken);
      const me = (await api.get('/api/v1/auth/me', { headers: { Authorization: `Bearer ${result.accessToken}` } })).data;
      onChange?.(me);
      setProfile(`${me.email} (${me.role})`);
    } catch {
      setTokens(null);
      setAccessToken(null);
      setError(mode === 'login' ? 'Sign-in failed. Check your credentials and connection.' : 'Registration failed. Check your email or try signing in.');
    }
    finally { setBusy(false); }
  }
  React.useEffect(()=>{
     if(!tokens)return;
     const timer=window.setTimeout(async()=>{
       try{
         const next=(await api.post<Tokens>('/api/v1/auth/refresh',{refreshToken:tokens.refreshToken})).data;
         if(getAccessToken()===tokens.accessToken){setAccessToken(next.accessToken);setTokens(next)}
       }catch{if(getAccessToken()===tokens.accessToken){setTokens(null);setAccessToken(null);onChange?.(null);setError('Session expired. Sign in again.')}}
     },840000)
     return ()=>clearTimeout(timer)
   },[tokens])
   async function logout() {
    if (!tokens) return;
    try { await api.post('/api/v1/auth/logout', { refreshToken: tokens.refreshToken }, {headers:{Authorization:"Bearer "+tokens.accessToken}}); }
    catch { setError('Signed out locally. Server logout could not be confirmed.'); }
    finally { setEmail(''); setPassword(''); onChange?.(null); setAccessToken(null); setTokens(null); setProfile(''); }
  }
  return <section className="max-w-4xl mx-auto p-6"><div className="card space-y-3">
    <h2 className="text-xl font-semibold">Account</h2>
    {tokens ? <><p>Signed in: {profile}</p><button onClick={logout}>Log out</button></> : <>
      <input className="w-full" aria-label="Email" type="email" value={email} onChange={event => setEmail(event.target.value)} placeholder="Email" />
      <input className="w-full" aria-label="Password" type="password" value={password} onChange={event => setPassword(event.target.value)} placeholder="Password (12+ characters)" />
      <div className="flex gap-3"><button disabled={busy} onClick={() => authenticate('login')}>Log in</button><button disabled={busy} onClick={() => authenticate('register')}>Register</button></div>
    </>}
    {error && <p role="alert" className="text-red-700">{error}</p>}
  </div></section>;
}

