import { useRef, useState, type ReactNode } from 'react';
import { Bar, BarChart, CartesianGrid, Cell, Legend, Line, LineChart, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { api } from '../api';
import { RangeBar, rangeFor, type Range } from '../components/RangeBar';
import { Empty, ErrorBox, Explain, Loading, Panel } from '../components/ui';
import { C, SLICE_COLORS, axisProps } from '../chartTheme';
import { downloadCsv } from '../csv';
import { inr, inrCompact, longDate, pct } from '../format';
import { useApi, useReducedMotion } from '../hooks';
import type { Distribution, Month, Slice } from '../types';

const tipStyle = { background: '#0b1324', border: `1px solid ${C.grid}`, borderRadius: 10, color: C.text, fontSize: 13 };
const money = (v: unknown) => inr(Number(v));

function Donut({ data, empty }: { data: Slice[]; empty: string }) {
  const reduced = useReducedMotion();
  const total = data.reduce((s, d) => s + d.value, 0);
  if (!data.length || total <= 0) return <Empty title={empty} height={200} />;
  return (
    <div className="donut">
      <ResponsiveContainer width="100%" height={220}>
        <PieChart>
          <Pie data={data} dataKey="value" nameKey="name" innerRadius={62} outerRadius={96} paddingAngle={2} stroke={C.bg}
               isAnimationActive={!reduced} animationDuration={800}>
            {data.map((_, i) => <Cell key={i} fill={SLICE_COLORS[i % SLICE_COLORS.length]} />)}
          </Pie>
          <Tooltip contentStyle={tipStyle} formatter={money} />
        </PieChart>
      </ResponsiveContainer>
      <ul className="slice-list">
        {data.map((d, i) => (
          <li key={d.name}><i style={{ background: SLICE_COLORS[i % SLICE_COLORS.length] }} /><span>{d.name}</span>
            <b>{inr(d.value)}</b><small>{((d.value / total) * 100).toFixed(1)}%</small></li>
        ))}
      </ul>
    </div>
  );
}

function MonthChart({ children, data }: { children: ReactNode; data: Month[] }) {
  return (
    <ResponsiveContainer width="100%" height={280}>
      {/* children are Recharts series; the wrapper keeps axis styling consistent */}
      <BarChart data={data} margin={{ top: 8, right: 12, left: 4, bottom: 8 }}>
        <CartesianGrid stroke={C.grid} strokeDasharray="2 6" vertical={false} />
        <XAxis dataKey="label" {...axisProps} />
        <YAxis {...axisProps} width={64} tickFormatter={inrCompact} />
        <Tooltip contentStyle={tipStyle} formatter={money} cursor={{ fill: 'rgba(120,140,190,.08)' }} />
        {children}
      </BarChart>
    </ResponsiveContainer>
  );
}

export default function Analytics({ today }: { today: string }) {
  const reduced = useReducedMotion();
  const [months, setMonths] = useState(12);
  const [range, setRange] = useState<Range>(() => rangeFor('90d', today));
  const lastGood = useRef(range);
  const invalid = range.from > range.to;
  if (!invalid) lastGood.current = range;
  const eff = invalid ? lastGood.current : range;

  const m = useApi<Month[]>(() => api('/analytics/monthly', { months }), [months]);
  const d = useApi<Distribution>(() => api('/analytics/distribution', { from: eff.from, to: eff.to }), [eff.from, eff.to]);
  const anim = { isAnimationActive: !reduced, animationDuration: 800 };
  const latest = m.data && m.data.length ? m.data[m.data.length - 1] : null;

  const exportMonths = (name: string, cols: [string, (r: Month) => number | string | null][]) => m.data &&
    downloadCsv(`intrestflow-${name}.csv`, ['Month', ...cols.map(c => c[0])], m.data.map(r => [r.month, ...cols.map(c => c[1](r))]));
  const exportSlices = (name: string, rows: Slice[] | undefined) => rows &&
    downloadCsv(`intrestflow-${name}-${eff.from}-to-${eff.to}.csv`, ['Group', 'Amount (INR)', 'Records'], rows.map(r => [r.name, r.value.toFixed(2), r.count]));
  const csvBtn = (onClick: () => void, disabled: boolean) => <button className="btn" onClick={onClick} disabled={disabled}>Export CSV</button>;
  const monthsEmpty = !!m.data && m.data.length === 0;

  const monthPanel = (title: string, sub: string, chart: () => ReactNode, explain: ReactNode, exp: () => void) => (
    <Panel title={title} sub={sub} actions={csvBtn(exp, !m.data?.length)}>
      {m.error && <ErrorBox message={m.error} onRetry={m.reload} />}
      {!m.error && !m.data && m.loading && <Loading height={280} />}
      {monthsEmpty && <Empty title="No ledger records yet" height={280}>Charts here are built from confirmed payments, accrued interest and loans.</Empty>}
      {m.data && m.data.length > 0 && <>{chart()}<Explain>{explain}</Explain></>}
    </Panel>
  );

  return (
    <div className="stack">
      <div className="page-head">
        <div>
          <h1>Business performance</h1>
          <p className="sub">Computed from verified ledger records. Lending collections are not profit; see the cash-flow statement below.</p>
        </div>
        <div className="head-actions no-print">
          <label className="field">Months
            <select value={months} onChange={e => setMonths(Number(e.target.value))}>
              {[6, 12, 24, 36].map(n => <option key={n} value={n}>{n}</option>)}
            </select></label>
          <button className="btn" onClick={() => window.print()}>Print report</button>
        </div>
      </div>

      <div className="grid-2">
        {monthPanel('Monthly confirmed collections', latest ? `Latest: ${latest.label}${latest.partial ? ' (month to date)' : ''}` : '',
          () => (
            <>
              <MonthChart data={m.data!}><Bar dataKey="collections" name="Confirmed collections" fill={C.emerald} radius={[4, 4, 0, 0]} {...anim} /></MonthChart>
              {latest && <p className="note">Month over month: {latest.collectionsChangePct === null ? 'not enough comparable data' : <b className={latest.collectionsChangePct >= 0 ? 'good' : 'bad'}>{pct(latest.collectionsChangePct)}</b>} · {latest.comparableNote}</p>}
            </>),
          <>Sum of payments with status Confirmed, by the date they were confirmed. Pending, failed, refunded and reversed payments are excluded.</>,
          () => exportMonths('monthly-collections', [['Confirmed collections (INR)', r => r.collections.toFixed(2)]]))}

        {monthPanel('Principal versus interest collected', 'Stacked, confirmed payments only',
          () => (
            <MonthChart data={m.data!}>
              <Legend />
              <Bar dataKey="principalRecovered" name="Principal recovered" stackId="a" fill={C.violet} {...anim} />
              <Bar dataKey="interestCollected" name="Interest collected" stackId="a" fill={C.emerald} radius={[4, 4, 0, 0]} {...anim} />
            </MonthChart>),
          <>Each confirmed payment is split into the principal portion and the interest portion recorded on it. Together they equal the month&apos;s confirmed collections.</>,
          () => exportMonths('principal-vs-interest', [['Principal recovered (INR)', r => r.principalRecovered.toFixed(2)], ['Interest collected (INR)', r => r.interestCollected.toFixed(2)]]))}

        {monthPanel('Outstanding principal trend', 'Balance at the end of each month',
          () => (
            <ResponsiveContainer width="100%" height={280}>
              <LineChart data={m.data!} margin={{ top: 8, right: 12, left: 4, bottom: 8 }}>
                <CartesianGrid stroke={C.grid} strokeDasharray="2 6" vertical={false} />
                <XAxis dataKey="label" {...axisProps} /><YAxis {...axisProps} width={64} tickFormatter={inrCompact} />
                <Tooltip contentStyle={tipStyle} formatter={money} />
                <Line type="monotone" dataKey="outstandingPrincipalEnd" name="Outstanding principal" stroke={C.cyan} strokeWidth={2.4} dot={{ r: 3, fill: C.cyan }} {...anim} />
              </LineChart>
            </ResponsiveContainer>),
          <>Principal issued up to month end minus confirmed principal repayments up to month end. The current month shows the balance as of today.</>,
          () => exportMonths('outstanding-principal', [['Outstanding principal at month end (INR)', r => r.outstandingPrincipalEnd.toFixed(2)]]))}

        {monthPanel('Interest accrued versus collected', 'Accrued is earned on paper; collected is cash received',
          () => (
            <MonthChart data={m.data!}>
              <Legend />
              <Bar dataKey="interestAccrued" name="Interest accrued (not received)" fill={C.violet} radius={[4, 4, 0, 0]} {...anim} />
              <Bar dataKey="interestCollected" name="Interest collected (confirmed)" fill={C.emerald} radius={[4, 4, 0, 0]} {...anim} />
            </MonthChart>),
          <>Accrued interest is the sum of daily accrual records posted in the month. Collected interest is the interest portion of confirmed payments. A gap means interest is earned but still unpaid.</>,
          () => exportMonths('accrued-vs-collected', [['Interest accrued (INR)', r => r.interestAccrued.toFixed(2)], ['Interest collected (INR)', r => r.interestCollected.toFixed(2)]]))}
      </div>

      <div className="page-head sub-head no-print">
        <div><h2>Distribution</h2><p className="sub">{longDate(eff.from)} – {longDate(eff.to)}</p></div>
        <RangeBar range={range} today={today} onChange={setRange} />
      </div>

      <div className="grid-3">
        <Panel title="Customer repayment distribution" sub="Confirmed payments by customer" actions={csvBtn(() => exportSlices('customers', d.data?.customers), !d.data?.customers.length)}>
          {d.error && <ErrorBox message={d.error} onRetry={d.reload} />}
          {!d.error && !d.data && d.loading && <Loading height={220} />}
          {d.data && <Donut data={d.data.customers} empty="No confirmed payments in this range" />}
          <Explain>Confirmed payment amounts grouped by customer. The seven largest are shown; the rest are combined as Others.</Explain>
        </Panel>
        <Panel title="Payment-method distribution" sub="Confirmed payments by method" actions={csvBtn(() => exportSlices('methods', d.data?.methods), !d.data?.methods.length)}>
          {d.data && <Donut data={d.data.methods} empty="No confirmed payments in this range" />}
          {!d.data && d.loading && <Loading height={220} />}
          <Explain>Confirmed payment amounts grouped by the method recorded on the payment.</Explain>
        </Panel>
        <Panel title="Due versus overdue balances" sub={d.data ? `Due ${inr(d.data.due)} · Overdue ${inr(d.data.overdue)}` : undefined}
               actions={csvBtn(() => exportSlices('aging', d.data?.aging), !d.data?.aging.length)}>
          {!d.data && d.loading && <Loading height={220} />}
          {d.data && d.data.aging.every(a => a.value === 0) && <Empty title="No open balances" height={200}>Nothing is currently owed.</Empty>}
          {d.data && !d.data.aging.every(a => a.value === 0) && (
            <ResponsiveContainer width="100%" height={240}>
              <BarChart data={d.data.aging} layout="vertical" margin={{ top: 4, right: 12, left: 8, bottom: 4 }}>
                <CartesianGrid stroke={C.grid} strokeDasharray="2 6" horizontal={false} />
                <XAxis type="number" {...axisProps} tickFormatter={inrCompact} />
                <YAxis type="category" dataKey="name" {...axisProps} width={118} />
                <Tooltip contentStyle={tipStyle} formatter={money} cursor={{ fill: 'rgba(120,140,190,.08)' }} />
                <Bar dataKey="value" name="Balance" radius={[0, 4, 4, 0]} {...anim}>
                  {d.data.aging.map((_, i) => <Cell key={i} fill={i === 0 ? C.cyan : C.rose} fillOpacity={i === 0 ? 1 : 0.55 + i * 0.12} />)}
                </Bar>
              </BarChart>
            </ResponsiveContainer>)}
          <Explain>Each loan&apos;s balance is outstanding principal plus unpaid accrued interest as of the end date. A loan is overdue once its due date has passed and a balance remains.</Explain>
        </Panel>
      </div>

      <Panel title="Cash-flow statement" sub="Principal, interest and expenses are kept apart. This is not a profit statement."
             actions={csvBtn(() => exportMonths('cash-flow', [
               ['Principal recovered (INR)', r => r.principalRecovered.toFixed(2)], ['Interest collected (INR)', r => r.interestCollected.toFixed(2)],
               ['Interest accrued, not received (INR)', r => r.interestAccrued.toFixed(2)], ['Principal disbursed (INR)', r => r.disbursed.toFixed(2)],
               ['Operating expenses (INR)', r => r.expenses.toFixed(2)], ['Net cash flow (INR)', r => r.netCashFlow.toFixed(2)]]), !m.data?.length)}>
        {m.data && m.data.length > 0 && (
          <div className="table-wrap">
            <table>
              <thead><tr><th>Month</th><th className="num">Principal recovered</th><th className="num">Interest collected</th>
                <th className="num muted">Interest accrued (not received)</th><th className="num">Principal disbursed</th>
                <th className="num">Operating expenses</th><th className="num">Net cash flow</th></tr></thead>
              <tbody>{[...m.data].reverse().map(r => (
                <tr key={r.month}>
                  <td>{r.label}{r.partial && <small className="muted"> (to date)</small>}</td>
                  <td className="num">{inr(r.principalRecovered)}</td><td className="num">{inr(r.interestCollected)}</td>
                  <td className="num muted">{inr(r.interestAccrued)}</td><td className="num">{inr(r.disbursed)}</td>
                  <td className="num">{inr(r.expenses)}</td><td className={`num ${r.netCashFlow >= 0 ? 'good' : 'bad'}`}><b>{inr(r.netCashFlow)}</b></td>
                </tr>))}</tbody>
            </table>
          </div>)}
        <Explain>
          Principal recovered and interest collected come from confirmed payments. Interest accrued is shown greyed because it has not been received.
          Net cash flow = confirmed collections − principal disbursed − operating expenses. New lending makes net cash flow negative even when the business is healthy,
          and interest revenue is only what was actually collected.
        </Explain>
      </Panel>

      <Panel title="Month-over-month changes" sub="Compared against a comparable period"
             actions={csvBtn(() => exportMonths('month-over-month', [['Collections (INR)', r => r.collections.toFixed(2)],
               ['Comparable previous collections (INR)', r => r.comparablePrevCollections?.toFixed(2) ?? ''], ['Change %', r => r.collectionsChangePct ?? ''], ['Basis', r => r.comparableNote]]), !m.data?.length)}>
        {m.data && m.data.length > 0 && (
          <div className="table-wrap">
            <table>
              <thead><tr><th>Month</th><th className="num">Collections</th><th className="num">Comparable previous</th><th className="num">Change</th><th>Basis</th></tr></thead>
              <tbody>{[...m.data].reverse().map(r => (
                <tr key={r.month}>
                  <td>{r.label}</td><td className="num">{inr(r.collections)}</td>
                  <td className="num">{r.comparablePrevCollections === null ? '—' : inr(r.comparablePrevCollections)}</td>
                  <td className={`num ${r.collectionsChangePct === null ? '' : r.collectionsChangePct >= 0 ? 'good' : 'bad'}`}>{r.collectionsChangePct === null ? '—' : pct(r.collectionsChangePct)}</td>
                  <td className="muted">{r.comparableNote}</td>
                </tr>))}</tbody>
            </table>
          </div>)}
        <Explain>A complete month is compared with the full previous month. The current month is compared with the same number of elapsed days of the previous month, so a half-finished month is never compared with a full one. No change is shown when earlier data does not exist.</Explain>
      </Panel>
    </div>
  );
}
