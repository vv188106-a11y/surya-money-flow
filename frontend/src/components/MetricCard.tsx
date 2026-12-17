import { useNavigate } from 'react-router-dom';
import { inr, pct } from '../format';
import { useCountUp, useFlash, useReducedMotion } from '../hooks';
import type { Card } from '../types';

const ACCENT: Record<string, string> = {
  principalIssued: 'cyan', outstandingPrincipal: 'cyan', interestAccrued: 'violet', interestCollected: 'emerald',
  confirmedPayments: 'emerald', overdueBalance: 'rose', todaysCollections: 'emerald', pendingVerification: 'amber',
};

/** Whether an increase is good, bad, or just information. Accrued and pending are never celebrated. */
function tone(key: string, dir: 'up' | 'down' | 'flat'): string {
  if (dir === 'flat') return 'neutral';
  if (key === 'overdueBalance') return dir === 'up' ? 'bad' : 'good';
  if (['interestCollected', 'confirmedPayments', 'todaysCollections'].includes(key)) return dir === 'up' ? 'good' : 'bad';
  return 'neutral';
}

export function MetricCard({ card }: { card: Card }) {
  const nav = useNavigate();
  const reduced = useReducedMotion();
  const shown = useCountUp(card.amount, reduced);
  const flash = useFlash(card.amount);
  const t = card.trend;
  const arrow = t ? (t.direction === 'up' ? '▲' : t.direction === 'down' ? '▼' : '■') : '';
  return (
    <button className={`metric accent-${ACCENT[card.key] ?? 'cyan'} ${flash ? 'flash' : ''}`}
            onClick={() => nav(`/transactions?${card.drill}`)}
            aria-label={`${card.title}: ${inr(card.amount)}. Open related records.`}>
      <span className="metric-title">{card.title}</span>
      <span className="metric-value">{inr(shown)}</span>
      <span className="metric-basis">{card.basis}{card.count !== null && ` · ${card.count} ${card.count === 1 ? 'record' : 'records'}`}</span>
      {t && (
        <span className={`trend trend-${tone(card.key, t.direction)}`}
              title={`Previous comparable period: ${inr(t.previous)}`}>
          {arrow} {t.changePct === null ? (t.direction === 'flat' ? 'No change' : 'New activity') : pct(t.changePct)}
          <em> vs previous period</em>
        </span>
      )}
    </button>
  );
}
