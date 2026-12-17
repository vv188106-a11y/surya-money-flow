import { useCallback, useEffect, useState } from 'react';
import { NavLink, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { api, getToken, setToken, setUnauthorizedHandler } from './api';
import { ErrorBox, Loading } from './components/ui';
import { isoDate } from './format';
import { useApi } from './hooks';
import type { Meta } from './types';
import Analytics from './pages/Analytics';
import Dashboard from './pages/Dashboard';
import Login from './pages/Login';
import Transactions from './pages/Transactions';

function readDensity(): 'compact' | 'comfortable' {
  try { return localStorage.getItem('intrestflow.density') === 'compact' ? 'compact' : 'comfortable'; } catch { return 'comfortable'; }
}

function Shell({ onLogout }: { onLogout: () => void }) {
  const loc = useLocation();
  const [density, setDensity] = useState(readDensity);
  const meta = useApi<Meta>(() => api('/analytics/meta'), []);
  useEffect(() => {
    document.documentElement.dataset.density = density;
    try { localStorage.setItem('intrestflow.density', density); } catch { /* storage unavailable */ }
  }, [density]);
  const today = meta.data?.today ?? isoDate(new Date());

  return (
    <>
      <header className="top no-print">
        <div className="brand">IntrestFlow<span>Financial Terminal</span></div>
        <nav aria-label="Main">
          <NavLink to="/" end>Dashboard</NavLink>
          <NavLink to="/analytics">Analytics</NavLink>
          <NavLink to="/transactions">Records</NavLink>
        </nav>
        <div className="top-actions">
          <button className="btn" aria-pressed={density === 'compact'}
                  onClick={() => setDensity(d => (d === 'compact' ? 'comfortable' : 'compact'))}>
            {density === 'compact' ? 'Comfortable view' : 'Compact view'}
          </button>
          <button className="btn" onClick={onLogout}>Sign out</button>
        </div>
      </header>
      {meta.data?.demoData && (
        <div className="banner no-print" role="note">
          Demo data profile is active. The records on screen are sample rows in the development database, not real business data.
        </div>
      )}
      <main className="page" key={loc.pathname}>
        {meta.error && <ErrorBox message={meta.error} onRetry={meta.reload} />}
        {!meta.error && !meta.data && <Loading height={300} />}
        {meta.data && (
          <Routes>
            <Route path="/" element={<Dashboard today={today} />} />
            <Route path="/analytics" element={<Analytics today={today} />} />
            <Route path="/transactions" element={<Transactions />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        )}
      </main>
    </>
  );
}

export default function App() {
  const [authed, setAuthed] = useState(() => !!getToken());
  const logout = useCallback(() => { setToken(null); setAuthed(false); }, []);
  useEffect(() => { setUnauthorizedHandler(logout); }, [logout]);
  return authed ? <Shell onLogout={logout} /> : <Login onLogin={() => setAuthed(true)} />;
}
