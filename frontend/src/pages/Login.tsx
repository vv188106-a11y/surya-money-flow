import { FormEvent, useState } from 'react';
import { api, setToken } from '../api';

export default function Login({ onLogin }: { onLogin: () => void }) {
  const [username, setU] = useState(''), [password, setP] = useState('');
  const [error, setError] = useState<string | null>(null), [busy, setBusy] = useState(false);
  async function submit(e: FormEvent) {
    e.preventDefault(); setBusy(true); setError(null);
    try {
      const r = await api<{ token: string }>('/auth/login', undefined, { method: 'POST', body: JSON.stringify({ username, password }) });
      setToken(r.token); onLogin();
    } catch (err) { setError(err instanceof Error ? err.message : 'Sign-in failed'); }
    finally { setBusy(false); }
  }
  return (
    <main className="login">
      <form className="panel login-card" onSubmit={submit}>
        <h1>IntrestFlow</h1>
        <p className="sub">Sign in to open the financial terminal.</p>
        <label>Username<input value={username} onChange={e => setU(e.target.value)} autoComplete="username" required autoFocus /></label>
        <label>Password<input type="password" value={password} onChange={e => setP(e.target.value)} autoComplete="current-password" required /></label>
        {error && <p className="field-error" role="alert">{error}</p>}
        <button className="btn btn-primary" disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</button>
      </form>
    </main>
  );
}
