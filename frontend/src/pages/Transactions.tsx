import { useSearchParams } from 'react-router-dom';
import { api } from '../api';
import { Empty, ErrorBox, Loading, Panel } from '../components/ui';
import { downloadCsv } from '../csv';
import { inr, longDate } from '../format';
import { useApi } from '../hooks';
import type { TxRow } from '../types';

const STATUSES = ['', 'PENDING', 'CONFIRMED', 'FAILED', 'REVERSED', 'REFUNDED', 'EXCEPTIONS'];
const STATUS_CLS: Record<string, string> = {
  CONFIRMED: 'st-emerald', SETTLED: 'st-emerald', PENDING: 'st-amber', OPEN: 'st-amber',
  FAILED: 'st-rose', REVERSED: 'st-rose', REFUNDED: 'st-rose', OVERDUE: 'st-rose', CLEARED: 'st-emerald',
};

export default function Transactions() {
  const [sp, setSp] = useSearchParams();
  const kind = sp.get('kind') === 'loans' ? 'loans' : 'payments';
  const q = { kind, status: sp.get('status') ?? '', settlement: sp.get('settlement') ?? '', method: sp.get('method') ?? '',
    from: sp.get('from') ?? '', to: sp.get('to') ?? '', hasInterest: sp.get('hasInterest') === 'true', scope: sp.get('scope') ?? '' };
  const { data, error, loading, reload } = useApi<TxRow[]>(() => api('/analytics/transactions', q), [sp.toString()]);

  const set = (patch: Record<string, string>) => {
    const n = new URLSearchParams(sp);
    Object.entries(patch).forEach(([k, v]) => (v ? n.set(k, v) : n.delete(k)));
    setSp(n, { replace: true });
  };
  const total = (data ?? []).reduce((s, r) => s + r.amount, 0);
  const chips = [q.status && `Status: ${q.status}`, q.settlement && `Settlement: ${q.settlement}`, q.hasInterest && 'With interest portion',
    q.scope && `Scope: ${q.scope}`, q.from && `From ${longDate(q.from)}`, q.to && `To ${longDate(q.to)}`].filter(Boolean) as string[];

  const exportCsv = () => data && downloadCsv(`intrestflow-${kind}.csv`,
    ['Date', 'Customer', 'Amount (INR)', 'Principal (INR)', 'Interest (INR)', 'Status', 'Settlement', 'Method', 'Note'],
    data.map(r => [r.date, r.customer, r.amount.toFixed(2), r.principal.toFixed(2), r.interest.toFixed(2), r.status, r.settlement ?? '', r.method ?? '', r.note ?? '']));

  return (
    <div className="stack">
      <div className="page-head">
        <div><h1>Records</h1><p className="sub">Filtered from the card or step you opened. Change filters to explore.</p></div>
      </div>
      <Panel title={kind === 'loans' ? 'Loans and balances' : 'Payments'}
             sub={data ? `${data.length} records · total ${inr(total)}` : undefined}
             actions={<button className="btn" onClick={exportCsv} disabled={!data?.length}>Export CSV</button>}>
        <div className="controls no-print">
          <div className="seg" role="group" aria-label="Record type">
            <button className={kind === 'payments' ? 'on' : ''} onClick={() => setSp(new URLSearchParams({ kind: 'payments' }))}>Payments</button>
            <button className={kind === 'loans' ? 'on' : ''} onClick={() => setSp(new URLSearchParams({ kind: 'loans', scope: 'open' }))}>Loans</button>
          </div>
          {kind === 'payments' ? (
            <>
              <label className="field">Status
                <select value={q.status} onChange={e => set({ status: e.target.value })}>
                  {STATUSES.map(s => <option key={s} value={s}>{s === '' ? 'All' : s === 'EXCEPTIONS' ? 'Failed or reversed' : s[0] + s.slice(1).toLowerCase()}</option>)}
                </select></label>
              <label className="field">From <input type="date" value={q.from} onChange={e => set({ from: e.target.value })} /></label>
              <label className="field">To <input type="date" value={q.to} onChange={e => set({ to: e.target.value })} /></label>
            </>
          ) : (
            <label className="field">Show
              <select value={q.scope} onChange={e => set({ scope: e.target.value })}>
                <option value="">All loans</option><option value="open">With a balance</option><option value="overdue">Overdue</option>
              </select></label>
          )}
          {chips.length > 0 && <button className="btn" onClick={() => setSp(new URLSearchParams({ kind }))}>Clear filters</button>}
        </div>
        {chips.length > 0 && <ul className="chips">{chips.map(c => <li key={c} className="chip chip-cyan">{c}</li>)}</ul>}
        {error && <ErrorBox message={error} onRetry={reload} />}
        {!error && !data && loading && <Loading />}
        {data && data.length === 0 && <Empty title="No records match these filters">Try clearing a filter or widening the dates.</Empty>}
        {data && data.length > 0 && (
          <div className="table-wrap">
            <table>
              <thead><tr>
                <th>{kind === 'loans' ? 'Disbursed' : 'Date'}</th><th>Customer</th>
                <th className="num">{kind === 'loans' ? 'Balance' : 'Amount'}</th><th className="num">Principal</th>
                <th className="num">{kind === 'loans' ? 'Interest unpaid' : 'Interest'}</th><th>Status</th>
                {kind === 'payments' && <><th>Settlement</th><th>Method</th></>}
                <th>{kind === 'loans' ? 'Details' : 'Reference'}</th>
              </tr></thead>
              <tbody>{data.map(r => (
                <tr key={`${r.kind}-${r.id}`}>
                  <td>{longDate(r.date)}</td><td>{r.customer}</td>
                  <td className="num">{inr(r.amount)}</td><td className="num">{inr(r.principal)}</td><td className="num">{inr(r.interest)}</td>
                  <td><span className={`stage-status ${STATUS_CLS[r.status] ?? 'st-none'}`}>{r.status}</span></td>
                  {kind === 'payments' && <><td>{r.settlement === 'NOT_APPLICABLE' ? '—' : r.settlement}</td><td>{r.method}</td></>}
                  <td className="muted">{r.note ?? ''}</td>
                </tr>))}
              </tbody>
            </table>
          </div>
        )}
      </Panel>
    </div>
  );
}
