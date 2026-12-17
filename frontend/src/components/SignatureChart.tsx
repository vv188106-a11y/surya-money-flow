import { useMemo, useState } from 'react';
import { Area, Bar, CartesianGrid, ComposedChart, Line, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { api } from '../api';
import { downloadCsv } from '../csv';
import { C, axisProps } from '../chartTheme';
import { inr, inrCompact, longDate, shortDate } from '../format';
import { useApi, useReducedMotion } from '../hooks';
import type { Metric, SeriesResponse } from '../types';
import { Empty, ErrorBox, Explain, Loading } from './ui';

const METRICS: { id: Metric; label: string; color: string }[] = [
  { id: 'TOTAL_OUTSTANDING', label: 'Total outstanding', color: C.cyan },
  { id: 'PRINCIPAL_OUTSTANDING', label: 'Principal outstanding', color: C.violet },
  { id: 'CONFIRMED_COLLECTIONS', label: 'Confirmed collections', color: C.emerald },
  { id: 'INTEREST_COLLECTED', label: 'Interest collected', color: C.emerald },
  { id: 'INTEREST_ACCRUED', label: 'Interest accrued', color: C.violet },
  { id: 'CASH_FLOW', label: 'Net cash flow', color: C.cyan },
];
type Mode = 'area' | 'line' | 'bars' | 'candles';
type Row = { date: string; value?: number; prev?: number; prevDate?: string; proj?: number; range?: [number, number]; open?: number; close?: number };

const NATURE: Record<string, { text: string; cls: string }> = {
  BALANCE: { text: 'Balance as of each date', cls: 'chip-cyan' },
  CONFIRMED: { text: 'Confirmed payments only', cls: 'chip-emerald' },
  ACCRUED: { text: 'Accrued, not received', cls: 'chip-violet' },
};

type CandleProps = { x: number; y: number; width: number; height: number; payload: Row };
function Candle({ x, y, width, height, payload }: CandleProps) {
  if (!payload.range || payload.open === undefined || payload.close === undefined) return null;
  const [lo, hi] = payload.range;
  const up = payload.close >= payload.open, color = up ? C.emerald : C.rose;
  const at = (v: number) => (hi === lo ? y : y + ((hi - v) / (hi - lo)) * height);
  const yo = at(payload.open), yc = at(payload.close), cx = x + width / 2, bw = Math.max(3, width * 0.6);
  return (
    <g>
      <line x1={cx} x2={cx} y1={y} y2={y + height} stroke={color} strokeWidth={1.4} />
      <rect x={cx - bw / 2} y={Math.min(yo, yc)} width={bw} height={Math.max(2, Math.abs(yo - yc))} fill={color} rx={1} />
    </g>
  );
}

/** Groups daily balance points into open/high/low/close candles (about 48 at most). */
function toCandles(points: { date: string; value: number }[]): Row[] {
  const g = Math.max(1, Math.ceil(points.length / 48)), out: Row[] = [];
  for (let i = 0; i < points.length; i += g) {
    const chunk = points.slice(i, i + g), vals = chunk.map(p => p.value);
    const lo = Math.min(...vals), hi = Math.max(...vals);
    out.push({ date: chunk[0].date, open: vals[0], close: vals[vals.length - 1], range: [lo, hi], value: vals[vals.length - 1] });
  }
  return out;
}

type TipProps = { active?: boolean; payload?: { payload?: unknown }[] };
function Tip({ active, payload, series, mode }: TipProps & { series: SeriesResponse; mode: Mode }) {
  if (!active || !payload?.length) return null;
  const r = payload[0].payload as Row | undefined;
  if (!r) return null;
  const isProj = r.value === undefined && r.proj !== undefined;
  return (
    <div className="tip">
      <div className="tip-date">{longDate(r.date)}</div>
      {mode === 'candles' && r.open !== undefined && r.range ? (
        <>
          <div className="tip-row"><span>Open</span><b>{inr(r.open)}</b></div>
          <div className="tip-row"><span>High</span><b>{inr(r.range[1])}</b></div>
          <div className="tip-row"><span>Low</span><b>{inr(r.range[0])}</b></div>
          <div className="tip-row"><span>Close</span><b>{inr(r.close ?? 0)}</b></div>
        </>
      ) : isProj ? (
        <div className="tip-row"><span>Projected, not received</span><b>{inr(r.proj ?? 0)}</b></div>
      ) : (
        <div className="tip-row"><span>{series.label}</span><b>{inr(r.value ?? 0)}</b></div>
      )}
      {r.prev !== undefined && r.prevDate && <div className="tip-row muted"><span>Previous · {shortDate(r.prevDate)}</span><b>{inr(r.prev)}</b></div>}
    </div>
  );
}

export function SignatureChart({ from, to, today }: { from: string; to: string; today: string }) {
  const reduced = useReducedMotion();
  const [metric, setMetric] = useState<Metric>('TOTAL_OUTSTANDING');
  const [mode, setMode] = useState<Mode>('area');
  const [compare, setCompare] = useState(false);
  const [hoverY, setHoverY] = useState<number | null>(null);
  const meta = METRICS.find(m => m.id === metric)!;
  const level = metric === 'PRINCIPAL_OUTSTANDING' || metric === 'TOTAL_OUTSTANDING';
  const effMode: Mode = mode === 'candles' && !level ? 'area' : mode === 'bars' && level ? 'area' : mode;

  const { data, error, loading, reload } = useApi<SeriesResponse>(
    () => api('/analytics/series', { metric, from, to, compare, bucket: effMode === 'candles' ? 'DAY' : undefined }),
    [metric, from, to, compare, effMode === 'candles']);

  const canCandle = level && (data?.points.length ?? 0) >= 8;

  const rows = useMemo<Row[]>(() => {
    if (!data || data.empty) return [];
    if (effMode === 'candles' && canCandle) return toCandles(data.points);
    const base: Row[] = data.points.map((p, i) => ({
      date: p.date, value: p.value, prev: data.previous?.[i]?.value, prevDate: data.previous?.[i]?.date,
    }));
    if (data.projection && data.projection.length && base.length) {
      base[base.length - 1] = { ...base[base.length - 1], proj: base[base.length - 1].value };
      data.projection.slice(1).forEach(p => base.push({ date: p.date, proj: p.value }));
    }
    return base;
  }, [data, effMode, canCandle]);

  const headline = useMemo(() => {
    if (!data || data.empty || !data.points.length) return null;
    if (data.kind === 'LEVEL') return { value: data.points[data.points.length - 1].value, note: `as of ${longDate(data.to)}` };
    return { value: data.points.reduce((s, p) => s + p.value, 0), note: `total, ${longDate(data.from)} to ${longDate(data.to)}` };
  }, [data]);

  const exportCsv = () => {
    if (!data) return;
    downloadCsv(`intrestflow-${metric.toLowerCase()}-${data.from}-to-${data.to}.csv`,
      ['Date', 'Value (INR)', 'Previous period date', 'Previous period value (INR)', 'Series', 'Nature', 'Bucket'],
      data.points.map((p, i) => [p.date, p.value.toFixed(2), data.previous?.[i]?.date ?? '', data.previous?.[i]?.value.toFixed(2) ?? '',
        data.label, data.nature, data.bucket]));
  };

  const single = !!data && !data.empty && data.points.length < 2;
  const nat = data ? NATURE[data.nature] : null;
  const modes: { id: Mode; label: string; show: boolean }[] = [
    { id: 'area', label: 'Area', show: true }, { id: 'line', label: 'Line', show: true },
    { id: 'bars', label: 'Bars', show: !level }, { id: 'candles', label: 'Candles', show: level },
  ];

  return (
    <section className="panel hero" aria-label="Signature financial chart">
      <header className="hero-head">
        <div>
          <div className="hero-title">
            <h2>{data?.label ?? meta.label}</h2>
            {nat && <span className={`chip ${nat.cls}`}>{nat.text}</span>}
          </div>
          {headline && <div className="hero-value"><span>{inr(headline.value)}</span><em>{headline.note}</em></div>}
        </div>
        <div className="panel-actions no-print">
          <button className="btn" onClick={exportCsv} disabled={!data || data.empty}>Export CSV</button>
        </div>
      </header>

      <div className="controls no-print">
        <div className="seg seg-scroll" role="group" aria-label="Series">
          {METRICS.map(m => (
            <button key={m.id} className={metric === m.id ? 'on' : ''} aria-pressed={metric === m.id}
                    onClick={() => { setMetric(m.id); setHoverY(null); }}>{m.label}</button>
          ))}
        </div>
        <div className="seg" role="group" aria-label="Chart type">
          {modes.filter(m => m.show).map(m => (
            <button key={m.id} className={effMode === m.id ? 'on' : ''} aria-pressed={effMode === m.id}
                    disabled={m.id === 'candles' && !canCandle && data !== null}
                    title={m.id === 'candles' ? 'Open, high, low and close of the balance over each period. Needs a balance series with at least 8 days.' : undefined}
                    onClick={() => setMode(m.id)}>{m.label}</button>
          ))}
        </div>
        <label className="check"><input type="checkbox" checked={compare} onChange={e => setCompare(e.target.checked)} /> Compare previous period</label>
      </div>

      <div className="chart-box">
        {error && <ErrorBox message={error} onRetry={reload} />}
        {!error && !data && loading && <Loading height={380} label="Loading chart…" />}
        {!error && data && data.empty && (
          <Empty title="No transactions in this range" height={380}>
            This chart is drawn only from ledger records. Disburse a loan and record confirmed payments, or pick a wider date range.
          </Empty>
        )}
        {!error && data && !data.empty && single && (
          <Empty title={`${data.label}: ${inr(data.points[0].value)}`} height={380}>
            A single day has one value, so there is no line to draw. Choose 7 days or longer to see a trend.
          </Empty>
        )}
        {!error && data && !data.empty && !single && (
          <div className={loading ? 'fade-busy' : ''}>
            <ResponsiveContainer width="100%" height={400}>
              <ComposedChart data={rows} margin={{ top: 12, right: 18, left: 4, bottom: 18 }}
                onMouseMove={(s: unknown) => {
                  const p = (s as { activePayload?: { payload: Row }[] } | undefined)?.activePayload?.[0]?.payload;
                  const v = p ? (p.value ?? p.proj) : undefined;
                  setHoverY(prev => (prev === (v ?? null) ? prev : v ?? null));
                }}
                onMouseLeave={() => setHoverY(null)}>
                <defs>
                  <linearGradient id="fillMain" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="0%" stopColor={meta.color} stopOpacity={0.32} />
                    <stop offset="100%" stopColor={meta.color} stopOpacity={0.02} />
                  </linearGradient>
                </defs>
                <CartesianGrid stroke={C.grid} strokeDasharray="2 6" vertical={false} />
                <XAxis dataKey="date" {...axisProps} tickFormatter={shortDate} minTickGap={36}
                       label={{ value: 'Date', position: 'insideBottom', offset: -10, fill: C.axis, fontSize: 11 }} />
                <YAxis {...axisProps} width={72} tickFormatter={inrCompact} domain={['auto', 'auto']}
                       label={{ value: 'Amount (INR)', angle: -90, position: 'insideLeft', offset: 6, fill: C.axis, fontSize: 11 }} />
                <Tooltip content={(p: TipProps) => <Tip {...p} series={data} mode={effMode} />}
                         cursor={{ stroke: C.axis, strokeDasharray: '4 4' }} isAnimationActive={false} />
                {hoverY !== null && <ReferenceLine y={hoverY} stroke={C.axis} strokeDasharray="4 4" ifOverflow="extendDomain" />}
                {effMode === 'area' && <Area type="monotone" dataKey="value" stroke={meta.color} strokeWidth={2.2} fill="url(#fillMain)"
                  dot={false} activeDot={{ r: 4, stroke: C.bg, strokeWidth: 2 }} isAnimationActive={!reduced} animationDuration={1000} connectNulls />}
                {effMode === 'line' && <Line type="monotone" dataKey="value" stroke={meta.color} strokeWidth={2.4}
                  dot={false} activeDot={{ r: 4 }} isAnimationActive={!reduced} animationDuration={1000} connectNulls />}
                {effMode === 'bars' && <Bar dataKey="value" fill={meta.color} radius={[3, 3, 0, 0]} maxBarSize={28}
                  isAnimationActive={!reduced} animationDuration={700} />}
                {effMode === 'candles' && <Bar dataKey="range" isAnimationActive={false}
                  shape={(p: unknown) => <Candle {...(p as CandleProps)} />} />}
                {compare && data.previous && effMode !== 'candles' && effMode !== 'bars' && (
                  <Line type="monotone" dataKey="prev" stroke={C.muted} strokeWidth={1.6} strokeDasharray="5 4" dot={false}
                        isAnimationActive={!reduced} animationDuration={900} connectNulls />
                )}
                {data.projection && effMode !== 'candles' && effMode !== 'bars' && (
                  <Line type="monotone" dataKey="proj" stroke={C.violet} strokeWidth={2} strokeDasharray="2 5" dot={false}
                        isAnimationActive={!reduced} animationDuration={900} connectNulls />
                )}
              </ComposedChart>
            </ResponsiveContainer>
            <ul className="legend" aria-label="Legend">
              <li><i style={{ background: meta.color }} /> {effMode === 'candles' ? 'Balance candles (rose = fell, green = rose)' : 'Selected period'}</li>
              {compare && data.previous && <li><i className="dash" /> Previous period ({data.previousFrom && shortDate(data.previousFrom)} – {data.previousTo && shortDate(data.previousTo)})</li>}
              {data.projection && effMode !== 'candles' && <li><i className="dash violet" /> Projected, assumes no repayments. Not received money.</li>}
              <li className="muted">Each point = one {data.bucket.toLowerCase()}</li>
            </ul>
            {compare && !data.previous && <p className="note">Not enough earlier history to compare this period honestly, so no comparison line is drawn.</p>}
            {effMode === 'candles' && <p className="note">Candles group the daily balance: body = first to last balance in the group, wick = lowest to highest.</p>}
          </div>
        )}
      </div>
      {data && <Explain>{data.explanation} Values come straight from database records filtered on the server to {longDate(data.from)} – {longDate(data.to)}{today === data.to ? ' (up to today)' : ''}.</Explain>}
    </section>
  );
}
