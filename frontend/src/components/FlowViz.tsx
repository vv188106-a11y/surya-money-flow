import type { ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { api } from '../api';
import { inr } from '../format';
import { useApi } from '../hooks';
import type { FlowResponse, FlowStage } from '../types';
import { Empty, ErrorBox, Explain, Loading, Panel } from './ui';

const svg = (d: ReactNode) => (
  <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{d}</svg>
);
const ICONS: Record<string, ReactNode> = {
  issued: svg(<><circle cx="12" cy="12" r="8.5" /><path d="M12 7.5v9M9.5 10c0-1 1-1.6 2.5-1.6s2.5.6 2.5 1.6-1 1.4-2.5 1.8-2.5.8-2.5 1.8 1 1.6 2.5 1.6 2.5-.6 2.5-1.6" /></>),
  accrues: svg(<><path d="M5 19L19 5" /><circle cx="7.5" cy="7.5" r="2.2" /><circle cx="16.5" cy="16.5" r="2.2" /></>),
  repayment: svg(<><rect x="3" y="6" width="18" height="12" rx="2" /><path d="M3 10h18M7 15h3" /></>),
  verification: svg(<><path d="M12 3l7 3v5c0 4.5-3 8-7 10-4-2-7-5.5-7-10V6l7-3z" /><path d="M9 12l2 2 4-4" /></>),
  ledger: svg(<><path d="M6 4h11a1 1 0 011 1v15H7a1 1 0 01-1-1V4z" /><path d="M9 9h6M9 13h6" /></>),
  settlement: svg(<><path d="M3 10l9-6 9 6" /><path d="M5 10v8M9.5 10v8M14.5 10v8M19 10v8M3 20h18" /></>),
};

const STATUS_CLS: Record<string, string> = {
  AWAITING_PAYMENT: 'st-amber', PAYMENT_PENDING_VERIFICATION: 'st-amber', PAYMENT_CONFIRMED: 'st-emerald',
  SETTLEMENT_PENDING: 'st-amber', SETTLED: 'st-emerald', FAILED_OR_REVERSED: 'st-rose', DISBURSED: 'st-cyan', NONE: 'st-none',
};

function Stage({ s, i, last, pulse }: { s: FlowStage; i: number; last: boolean; pulse: boolean }) {
  const nav = useNavigate();
  return (
    <li className="stage-wrap">
      <button className="stage" onClick={() => nav(`/transactions?${s.drill}`)}
              aria-label={`${s.label}: ${s.count} records, ${s.statusLabel}. Open records.`}>
        <span className="stage-icon">{ICONS[s.key]}</span>
        <span className="stage-label">{i + 1}. {s.label}</span>
        <span className="stage-count">{s.count}<small> {s.count === 1 ? 'record' : 'records'}</small></span>
        <span className="stage-amt">{inr(s.amount)}</span>
        <span className={`stage-status ${STATUS_CLS[s.status] ?? 'st-none'}`}>{s.statusLabel}</span>
      </button>
      {!last && <span className={`connector ${pulse ? 'pulse' : ''}`} aria-hidden="true"><i className="line" /></span>}
    </li>
  );
}

export function FlowViz() {
  const { data, error, loading, reload } = useApi<FlowResponse>(() => api('/analytics/flow'), []);
  const nav = useNavigate();
  // A connector pulses only when the stage it feeds has records actually waiting in it.
  const feeds = (idx: number) => !!data && data.stages[idx + 1]?.inProgress;
  return (
    <Panel title="Where the money is in its lifecycle"
           sub="Each step counts real records. The moving pulse appears only while records are genuinely waiting in the next step.">
      {error && <ErrorBox message={error} onRetry={reload} />}
      {!error && !data && loading && <Loading height={200} />}
      {data && data.stages[0].count === 0 && <Empty title="No loans yet">Once a loan is issued, each step fills in from real records.</Empty>}
      {data && data.stages[0].count > 0 && (
        <>
          <ol className="flow">
            {data.stages.map((s, i) => (
              <Stage key={s.key} s={s} i={i} last={i === data.stages.length - 1} pulse={feeds(i)} />
            ))}
          </ol>
          <div className="flow-foot">
            <button className="stage-status st-rose as-btn" disabled={data.exceptions.count === 0}
                    onClick={() => nav(`/transactions?${data.exceptions.drill}`)}>
              Failed or reversed: {data.exceptions.count} ({inr(data.exceptions.amount)})
            </button>
            <span className="muted">Failed and reversed payments never reach the ledger.</span>
          </div>
          <Explain>
            Principal issued counts loans. Interest accrues counts loans with a balance still unpaid. Customer repayment counts every payment attempt.
            Payment verification counts payments waiting for confirmation. Ledger updated counts confirmed payments only.
            Bank settlement counts confirmed payments that are settled or waiting to settle. Nothing here is estimated.
          </Explain>
        </>
      )}
    </Panel>
  );
}
