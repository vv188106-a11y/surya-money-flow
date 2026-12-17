package com.intrestflow.analytics;

import com.intrestflow.domain.Enums;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Pure ledger maths. No Spring, no database: every number on the dashboard is derived here from
 * plain records, so the rules can be unit-tested against known scenarios.
 *
 * Rules:
 *  - Only CONFIRMED payments with a confirmation date count (filtered once, in the constructor).
 *  - Principal outstanding   = principal disbursed - confirmed principal portions.
 *  - Interest accrued        = sum of daily accrual rows (never counted as money received).
 *  - Interest collected      = confirmed interest portions.
 *  - Total outstanding       = outstanding principal + (interest accrued - interest collected).
 *  - Net cash flow           = confirmed collections - principal disbursed - operating expenses.
 */
public final class LedgerCalculator {

    public record LoanRec(long id, long customerId, String customerName,
                          BigDecimal principal, LocalDate disbursedOn, LocalDate dueOn) {}
    public record AccrualRec(long loanId, LocalDate date, BigDecimal amount) {}
    public record PayRec(long id, long loanId, long customerId, String customerName,
                         BigDecimal amount, BigDecimal principal, BigDecimal interest,
                         Enums.PaymentMethod method, Enums.PaymentStatus status, LocalDate confirmedOn) {}
    public record ExpenseRec(LocalDate date, BigDecimal amount) {}

    public enum Metric {
        PRINCIPAL_OUTSTANDING(true), TOTAL_OUTSTANDING(true), CONFIRMED_COLLECTIONS(false),
        INTEREST_COLLECTED(false), INTEREST_ACCRUED(false), CASH_FLOW(false);
        public final boolean level;
        Metric(boolean level) { this.level = level; }
    }
    public enum Bucket { DAY, WEEK, MONTH }

    public record Point(LocalDate date, BigDecimal value) {}
    public record Position(BigDecimal principalIssued, BigDecimal principalRecovered, BigDecimal outstandingPrincipal,
                           BigDecimal interestAccrued, BigDecimal interestCollected, BigDecimal accruedUnpaid,
                           BigDecimal totalOutstanding) {}
    public record LoanBalance(LoanRec loan, BigDecimal principalOut, BigDecimal interestUnpaid,
                              BigDecimal total, long daysOverdue) {}
    public record MonthRow(YearMonth month, LocalDate from, LocalDate to, BigDecimal principalRecovered,
                           BigDecimal interestCollected, BigDecimal collections, BigDecimal interestAccrued,
                           BigDecimal disbursed, BigDecimal expenses, BigDecimal netCashFlow,
                           BigDecimal outstandingPrincipalEnd) {}
    private record Ev(LocalDate date, BigDecimal amt) {}

    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final List<LoanRec> loans;
    private final List<AccrualRec> accruals;
    private final List<PayRec> confirmed;
    private final List<ExpenseRec> expenses;

    public LedgerCalculator(List<LoanRec> loans, List<AccrualRec> accruals,
                            List<PayRec> payments, List<ExpenseRec> expenses) {
        this.loans = List.copyOf(loans);
        this.accruals = List.copyOf(accruals);
        // One row per payment id: feeding the same payment twice can never double-count it.
        Map<Long, PayRec> byId = new LinkedHashMap<>();
        for (PayRec p : payments) {
            if (p.status() == Enums.PaymentStatus.CONFIRMED && p.confirmedOn() != null) byId.putIfAbsent(p.id(), p);
        }
        this.confirmed = List.copyOf(byId.values());
        this.expenses = List.copyOf(expenses);
    }

    /** Simple daily interest on outstanding principal, 365-day year, rounded to paise. */
    public static BigDecimal dailyInterest(BigDecimal principalOutstanding, BigDecimal annualRatePercent) {
        if (principalOutstanding.signum() <= 0) return ZERO;
        return principalOutstanding.multiply(annualRatePercent)
                .divide(BigDecimal.valueOf(36500), 2, RoundingMode.HALF_UP);
    }

    // ---------- state ----------
    public boolean isEmpty() { return loans.isEmpty() && confirmed.isEmpty(); }

    public Optional<LocalDate> dataStart() {
        return java.util.stream.Stream.of(
                loans.stream().map(LoanRec::disbursedOn),
                accruals.stream().map(AccrualRec::date),
                confirmed.stream().map(PayRec::confirmedOn),
                expenses.stream().map(ExpenseRec::date))
            .flatMap(s -> s).min(Comparator.naturalOrder());
    }

    private static BigDecimal sum(java.util.stream.Stream<BigDecimal> s) {
        return s.reduce(ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
    }
    private static boolean within(LocalDate d, LocalDate from, LocalDate to) {
        return !d.isBefore(from) && !d.isAfter(to);
    }

    public Position positionAt(LocalDate d) {
        BigDecimal issued = sum(loans.stream().filter(l -> !l.disbursedOn().isAfter(d)).map(LoanRec::principal));
        BigDecimal rec = sum(confirmed.stream().filter(p -> !p.confirmedOn().isAfter(d)).map(PayRec::principal));
        BigDecimal acc = sum(accruals.stream().filter(a -> !a.date().isAfter(d)).map(AccrualRec::amount));
        BigDecimal col = sum(confirmed.stream().filter(p -> !p.confirmedOn().isAfter(d)).map(PayRec::interest));
        BigDecimal out = issued.subtract(rec);
        BigDecimal unpaid = acc.subtract(col);
        return new Position(issued, rec, out, acc, col, unpaid, out.add(unpaid));
    }

    // ---------- period sums (inclusive) ----------
    public BigDecimal collections(LocalDate f, LocalDate t) {
        return sum(confirmed.stream().filter(p -> within(p.confirmedOn(), f, t)).map(PayRec::amount));
    }
    public BigDecimal principalRecovered(LocalDate f, LocalDate t) {
        return sum(confirmed.stream().filter(p -> within(p.confirmedOn(), f, t)).map(PayRec::principal));
    }
    public BigDecimal interestCollected(LocalDate f, LocalDate t) {
        return sum(confirmed.stream().filter(p -> within(p.confirmedOn(), f, t)).map(PayRec::interest));
    }
    public BigDecimal interestAccrued(LocalDate f, LocalDate t) {
        return sum(accruals.stream().filter(a -> within(a.date(), f, t)).map(AccrualRec::amount));
    }
    public BigDecimal disbursed(LocalDate f, LocalDate t) {
        return sum(loans.stream().filter(l -> within(l.disbursedOn(), f, t)).map(LoanRec::principal));
    }
    public BigDecimal expenses(LocalDate f, LocalDate t) {
        return sum(expenses.stream().filter(e -> within(e.date(), f, t)).map(ExpenseRec::amount));
    }
    public BigDecimal netCashFlow(LocalDate f, LocalDate t) {
        return collections(f, t).subtract(disbursed(f, t)).subtract(expenses(f, t));
    }

    // ---------- time series ----------
    private List<Ev> events(Metric m) {
        List<Ev> ev = new ArrayList<>();
        switch (m) {
            case PRINCIPAL_OUTSTANDING -> {
                loans.forEach(l -> ev.add(new Ev(l.disbursedOn(), l.principal())));
                confirmed.forEach(p -> ev.add(new Ev(p.confirmedOn(), p.principal().negate())));
            }
            case TOTAL_OUTSTANDING -> {
                loans.forEach(l -> ev.add(new Ev(l.disbursedOn(), l.principal())));
                confirmed.forEach(p -> ev.add(new Ev(p.confirmedOn(), p.principal().negate())));
                accruals.forEach(a -> ev.add(new Ev(a.date(), a.amount())));
                confirmed.forEach(p -> ev.add(new Ev(p.confirmedOn(), p.interest().negate())));
            }
            case CONFIRMED_COLLECTIONS -> confirmed.forEach(p -> ev.add(new Ev(p.confirmedOn(), p.amount())));
            case INTEREST_COLLECTED -> confirmed.forEach(p -> ev.add(new Ev(p.confirmedOn(), p.interest())));
            case INTEREST_ACCRUED -> accruals.forEach(a -> ev.add(new Ev(a.date(), a.amount())));
            case CASH_FLOW -> {
                confirmed.forEach(p -> ev.add(new Ev(p.confirmedOn(), p.amount())));
                loans.forEach(l -> ev.add(new Ev(l.disbursedOn(), l.principal().negate())));
                expenses.forEach(e -> ev.add(new Ev(e.date(), e.amount().negate())));
            }
        }
        return ev;
    }

    public static Bucket autoBucket(LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        return days <= 120 ? Bucket.DAY : days <= 400 ? Bucket.WEEK : Bucket.MONTH;
    }

    private static LocalDate bucketStart(LocalDate d, LocalDate from, Bucket b) {
        return switch (b) {
            case DAY -> d;
            case WEEK -> from.plusDays(7 * (ChronoUnit.DAYS.between(from, d) / 7));
            case MONTH -> d.withDayOfMonth(1).isBefore(from) ? from : d.withDayOfMonth(1);
        };
    }

    /** Level metrics: value at the last day of each bucket. Flow metrics: sum inside each bucket. */
    public List<Point> series(Metric m, LocalDate from, LocalDate to, Bucket bucket) {
        if (to.isBefore(from)) throw new IllegalArgumentException("'to' is before 'from'");
        List<Ev> ev = events(m);
        BigDecimal running = m.level
                ? sum(ev.stream().filter(e -> e.date().isBefore(from)).map(Ev::amt)) : ZERO;
        Map<LocalDate, BigDecimal> daily = new HashMap<>();
        for (Ev e : ev) if (within(e.date(), from, to)) daily.merge(e.date(), e.amt(), BigDecimal::add);

        Map<LocalDate, BigDecimal> out = new LinkedHashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            BigDecimal delta = daily.getOrDefault(d, BigDecimal.ZERO);
            LocalDate key = bucketStart(d, from, bucket);
            if (m.level) { running = running.add(delta); out.put(key, running); }
            else out.merge(key, delta, BigDecimal::add);
        }
        return out.entrySet().stream()
                .map(e -> new Point(e.getKey(), e.getValue().setScale(2, RoundingMode.HALF_UP))).toList();
    }

    // ---------- per-loan balances ----------
    public List<LoanBalance> balancesAt(LocalDate d) {
        Map<Long, BigDecimal> rec = confirmed.stream().filter(p -> !p.confirmedOn().isAfter(d))
                .collect(Collectors.groupingBy(PayRec::loanId, Collectors.reducing(BigDecimal.ZERO, PayRec::principal, BigDecimal::add)));
        Map<Long, BigDecimal> paidInt = confirmed.stream().filter(p -> !p.confirmedOn().isAfter(d))
                .collect(Collectors.groupingBy(PayRec::loanId, Collectors.reducing(BigDecimal.ZERO, PayRec::interest, BigDecimal::add)));
        Map<Long, BigDecimal> acc = accruals.stream().filter(a -> !a.date().isAfter(d))
                .collect(Collectors.groupingBy(AccrualRec::loanId, Collectors.reducing(BigDecimal.ZERO, AccrualRec::amount, BigDecimal::add)));
        List<LoanBalance> out = new ArrayList<>();
        for (LoanRec l : loans) {
            if (l.disbursedOn().isAfter(d)) continue;
            BigDecimal pOut = l.principal().subtract(rec.getOrDefault(l.id(), BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal iUnpaid = acc.getOrDefault(l.id(), BigDecimal.ZERO)
                    .subtract(paidInt.getOrDefault(l.id(), BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal total = pOut.add(iUnpaid);
            long overdue = total.signum() > 0 && d.isAfter(l.dueOn()) ? ChronoUnit.DAYS.between(l.dueOn(), d) : 0;
            out.add(new LoanBalance(l, pOut, iUnpaid, total, overdue));
        }
        return out;
    }

    public BigDecimal overdueBalance(LocalDate d) {
        return sum(balancesAt(d).stream().filter(b -> b.daysOverdue() > 0).map(LoanBalance::total));
    }

    // ---------- monthly rollup ----------
    public MonthRow monthRow(YearMonth ym, LocalDate asOf) {
        LocalDate f = ym.atDay(1);
        LocalDate t = ym.atEndOfMonth().isAfter(asOf) ? asOf : ym.atEndOfMonth();
        BigDecimal pr = principalRecovered(f, t), ic = interestCollected(f, t);
        BigDecimal col = collections(f, t), dis = disbursed(f, t), exp = expenses(f, t);
        return new MonthRow(ym, f, t, pr, ic, col, interestAccrued(f, t), dis, exp,
                col.subtract(dis).subtract(exp), positionAt(t).outstandingPrincipal());
    }
}
