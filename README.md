# IntrestFlow Financial Terminal

Spring Boot 3 + React/TypeScript (Recharts) analytics module: signature chart, 8 metric cards, money-lifecycle flow,
Analytics page, records drill-down, CSV export, print report, compact mode, reduced-motion support.

## Run
Backend (Java 17+, Maven):
    cd backend
    mvn spring-boot:run -Dspring-boot.run.profiles=h2,demo      # no MySQL, sample rows
    mvn spring-boot:run                                          # MySQL (set DB_URL, DB_USER, DB_PASSWORD, JWT_SECRET)
Frontend (Node 18+):
    cd frontend && npm install && npm run dev                    # http://localhost:5173 (proxies /api to :8080)

Dev users (change via app.users.* properties): admin/admin123, manager/manager123, staff/staff123.
ADMIN and MANAGER can open analytics; STAFF gets 403. Demo profile writes sample rows and the UI shows a notice.

## Merging into your existing app
- Copy `analytics/`, the `domain` entities you do not already have, and `repo/Repos.java`. Map `Loan`, `Payment`,
  `InterestAccrual`, `Expense` to your own tables (the only required facts are listed in `LedgerCalculator`).
- Keep your own SecurityConfig; just require ADMIN/MANAGER on `/api/analytics/**`. `security/` is standalone only.
- Frontend: copy `components/`, `pages/Analytics.tsx`, `pages/Dashboard.tsx`, `pages/Transactions.tsx`, `hooks.ts`,
  `format.ts`, `csv.ts`, `chartTheme.ts`, `styles.css`, and mount routes in your router.

## Ledger rules (all in `LedgerCalculator`, unit-tested)
- Only payments with status CONFIRMED count; pending, failed, reversed, refunded are excluded. Duplicate payment ids count once.
- Outstanding principal = issued - confirmed principal portions. Interest accrued = daily accrual rows (never "received").
- Interest collected = confirmed interest portions. Total outstanding = principal + (accrued - collected).
- Net cash flow = confirmed collections - principal disbursed - expenses. Nothing is labelled profit.
- Daily accrual: outstanding principal x rate / 365, rounded to paise, one row per loan per day (unique key), nightly job
  plus `POST /api/admin/accruals/run` for backfill. If your app already accrues interest, feed your rows in instead.

## Endpoints (JWT, ADMIN/MANAGER)
GET /api/analytics/{summary,series,flow,activity,monthly,distribution,transactions,meta}
