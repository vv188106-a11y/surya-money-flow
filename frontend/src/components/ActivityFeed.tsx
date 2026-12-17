import { useNavigate } from 'react-router-dom';
import { api } from '../api';
import { dateTime, inr } from '../format';
import { useApi } from '../hooks';
import type { Activity } from '../types';
import { Empty, ErrorBox, Loading, Panel } from './ui';

const DOT: Record<string, string> = {
  CONFIRMED: 'st-emerald', PENDING: 'st-amber', FAILED: 'st-rose', REVERSED: 'st-rose', REFUNDED: 'st-rose', DISBURSED: 'st-cyan',
};

export function ActivityFeed() {
  const nav = useNavigate();
  const { data, error, loading, reload } = useApi<Activity[]>(() => api('/analytics/activity', { limit: 12 }), []);
  return (
    <Panel title="Recent activity" sub="Newest loan and payment events">
      {error && <ErrorBox message={error} onRetry={reload} />}
      {!error && !data && loading && <Loading height={260} />}
      {data && data.length === 0 && <Empty title="No activity yet">Loans and payments appear here as they are recorded.</Empty>}
      {data && data.length > 0 && (
        <ul className="feed">
          {data.map((a, i) => (
            <li key={i}>
              <button onClick={() => nav(`/transactions?${a.drill}`)}>
                <i className={`dot ${DOT[a.status] ?? 'st-none'}`} />
                <span className="feed-main"><b>{a.title}</b><small>{a.detail}</small></span>
                <span className="feed-side"><b>{inr(a.amount)}</b><small>{dateTime(a.at)}</small></span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </Panel>
  );
}
