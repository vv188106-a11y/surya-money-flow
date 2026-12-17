import { addDays } from '../format';

export type Preset = 'today' | '7d' | '30d' | '90d' | '1y' | 'custom';
export type Range = { preset: Preset; from: string; to: string };

const PRESETS: { id: Preset; label: string }[] = [
  { id: 'today', label: 'Today' }, { id: '7d', label: '7 days' }, { id: '30d', label: '30 days' },
  { id: '90d', label: '90 days' }, { id: '1y', label: '1 year' }, { id: 'custom', label: 'Custom' },
];

export function rangeFor(preset: Preset, today: string, prev?: Range): Range {
  switch (preset) {
    case 'today': return { preset, from: today, to: today };
    case '7d': return { preset, from: addDays(today, -6), to: today };
    case '30d': return { preset, from: addDays(today, -29), to: today };
    case '90d': return { preset, from: addDays(today, -89), to: today };
    case '1y': return { preset, from: addDays(today, -364), to: today };
    default: return { preset: 'custom', from: prev?.from ?? addDays(today, -29), to: prev?.to ?? today };
  }
}

export function RangeBar({ range, today, onChange }: { range: Range; today: string; onChange: (r: Range) => void }) {
  const bad = range.from > range.to;
  return (
    <div className="rangebar no-print">
      <div className="seg" role="group" aria-label="Date range">
        {PRESETS.map(p => (
          <button key={p.id} className={range.preset === p.id ? 'on' : ''} aria-pressed={range.preset === p.id}
                  onClick={() => onChange(rangeFor(p.id, today, range))}>{p.label}</button>
        ))}
      </div>
      {range.preset === 'custom' && (
        <div className="dates">
          <label>From <input type="date" value={range.from} max={today}
            onChange={e => e.target.value && onChange({ ...range, from: e.target.value })} /></label>
          <label>To <input type="date" value={range.to} max={today} min={range.from}
            onChange={e => e.target.value && onChange({ ...range, to: e.target.value })} /></label>
          {bad && <span className="field-error" role="alert">Start date must be on or before the end date.</span>}
        </div>
      )}
    </div>
  );
}
