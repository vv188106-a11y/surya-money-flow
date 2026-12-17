export type Trend = { previous: number; changePct: number | null; direction: 'up' | 'down' | 'flat' };
export type Card = { key: string; title: string; basis: string; amount: number; count: number | null; trend: Trend | null; drill: string };
export type Summary = { from: string; to: string; empty: boolean; cards: Card[]; projectedInterest30d: number; projectedNote: string | null };
export type Pt = { date: string; value: number };
export type Metric = 'PRINCIPAL_OUTSTANDING' | 'TOTAL_OUTSTANDING' | 'CONFIRMED_COLLECTIONS' | 'INTEREST_COLLECTED' | 'INTEREST_ACCRUED' | 'CASH_FLOW';
export type SeriesResponse = {
  metric: Metric; label: string; kind: 'LEVEL' | 'FLOW'; nature: 'BALANCE' | 'CONFIRMED' | 'ACCRUED'; explanation: string;
  bucket: 'DAY' | 'WEEK' | 'MONTH'; from: string; to: string; empty: boolean;
  points: Pt[]; previous: Pt[] | null; previousFrom: string | null; previousTo: string | null; projection: Pt[] | null;
};
export type FlowStage = { key: string; label: string; count: number; amount: number; status: string; statusLabel: string; inProgress: boolean; breakdown: Record<string, number>; drill: string };
export type FlowResponse = { stages: FlowStage[]; exceptions: FlowStage };
export type Activity = { kind: 'PAYMENT' | 'LOAN'; title: string; detail: string; amount: number; status: string; at: string; drill: string };
export type Month = {
  month: string; label: string; partial: boolean; collections: number; principalRecovered: number; interestCollected: number;
  interestAccrued: number; disbursed: number; expenses: number; netCashFlow: number; outstandingPrincipalEnd: number;
  comparablePrevCollections: number | null; collectionsChangePct: number | null; comparableNote: string;
};
export type Slice = { name: string; value: number; count: number };
export type Distribution = { customers: Slice[]; methods: Slice[]; aging: Slice[]; due: number; overdue: number };
export type TxRow = {
  kind: 'PAYMENT' | 'LOAN'; id: number; date: string; customer: string; amount: number; principal: number; interest: number;
  status: string; settlement: string | null; method: string | null; note: string | null;
};
export type Meta = { demoData: boolean; today: string };
