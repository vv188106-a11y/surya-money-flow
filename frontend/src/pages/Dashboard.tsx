import { useRef, useState } from 'react';
import { api } from '../api';
import { ActivityFeed } from '../components/ActivityFeed';
import { FlowViz } from '../components/FlowViz';
import { MetricCard } from '../components/MetricCard';
import { RangeBar, rangeFor, type Range } from '../components/RangeBar';
import { SignatureChart } from '../components/SignatureChart';
import { Empty, ErrorBox, Loading } from '../components/ui';
import { inr, longDate } from '../format';
import { useApi } from '../hooks';
import type { Summary } from '../types';

export default function Dashboard({ today }: { today: string }) {
  const [range, setRange] = useState<Range>(() => rangeFor('30d', today));
  const lastGood = useRef<Range>(range);
  const invalid = range.from > range.to;
  if (!invalid) lastGood.current = range;
  const eff = invalid ? lastGood.current : range;

  const sum = useApi<Summary>(() => api('/analytics/summary', { from: eff.from, to: eff.to }), [eff.from, eff.to]);

  return (
    <div className="stack">
      <div className="page-head">
        <div>
          <h1>Financial command centre</h1>
          <p className="sub">{longDate(eff.from)} – {longDate(eff.to)} · every figure is read from confirmed ledger records</p>
        </div>
        <RangeBar range={range} today={today} onChange={setRange} />
      </div>

      <SignatureChart from={eff.from} to={eff.to} today={today} />

      <section aria-label="Key metrics">
        {sum.error && <ErrorBox message={sum.error} onRetry={sum.reload} />}
        {!sum.error && !sum.data && sum.loading && <Loading height={200} label="Loading metrics…" />}
        {sum.data?.empty && <Empty title="No loans or payments recorded yet">Metrics appear once you issue a loan.</Empty>}
        {sum.data && !sum.data.empty && (
          <>
            <div className="cards">{sum.data.cards.map(c => <MetricCard key={c.key} card={c} />)}</div>
            <p className="note projected">
              <b>Projected, not received:</b> {inr(sum.data.projectedInterest30d)} of interest would accrue over the next 30 days
              if nothing is repaid. {sum.data.projectedNote}
            </p>
          </>
        )}
      </section>

      <FlowViz />
      <ActivityFeed />
    </div>
  );
}
