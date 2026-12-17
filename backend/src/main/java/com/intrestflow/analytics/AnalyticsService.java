package com.intrestflow.analytics;

import static java.time.temporal.ChronoUnit.DAYS;

import com.intrestflow.analytics.LedgerCalculator.*;
import com.intrestflow.domain.*;
import com.intrestflow.domain.Enums.PaymentStatus;
import com.intrestflow.domain.Enums.SettlementStatus;
import com.intrestflow.repo.Repos.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AnalyticsService {
    private static final BigDecimal Z = LedgerCalculator.ZERO;

    private final LoanRepo loanRepo;
    private final AccrualRepo accrualRepo;
    private final PaymentRepo paymentRepo;
    private final ExpenseRepo expenseRepo;
    private final ZoneId zone;

    public AnalyticsService(LoanRepo loanRepo, AccrualRepo accrualRepo, PaymentRepo paymentRepo,
                            ExpenseRepo expenseRepo, @Value("${app.zone:Asia/Kolkata}") String zone) {
        this.loanRepo = loanRepo; this.accrualRepo = accrualRepo;
        this.paymentRepo = paymentRepo; this.expenseRepo = expenseRepo;
        this.zone = ZoneId.of(zone);
    }

    public LocalDate today() { return LocalDate.now(zone); }

    // ------------------------------------------------------------------ loading
    private record Snap(LedgerCalculator calc, List<Loan> loans, List<Payment> payments) {}

    private Snap snap() {
        LocalDate t = today();
        List<Loan> ls = loanRepo.disbursedUpTo(t);
        List<Payment> ps = paymentRepo.allWithLoan();
        LedgerCalculator calc = new LedgerCalculator(
                ls.stream().map(l -> new LoanRec(l.getId(), l.getCustomer().getId(), l.getCustomer().getName(),
                        l.getPrincipal(), l.getDisbursedOn(), l.getDueOn())).toList(),
                accrualRepo.upTo(t).stream()
                        .map(a -> new AccrualRec(a.getLoan().getId(), a.getAccrualDate(), a.getAmount())).toList(),
                ps.stream().map(this::rec).toList(),
                expenseRepo.findBySpentOnLessThanEqual(t).stream()
                        .map(e -> new ExpenseRec(e.getSpentOn(), e.getAmount())).toList());
        return new Snap(calc, ls, ps);
    }

    private PayRec rec(Payment p) {
        Customer c = p.getLoan().getCustomer();
        return new PayRec(p.getId(), p.getLoan().getId(), c.getId(), c.getName(), p.getAmount(),
                p.getPrincipalPortion(), p.getInterestPortion(), p.getMethod(), p.getStatus(), p.getConfirmedOn());
    }

    private static boolean confirmedIn(Payment p, LocalDate f, LocalDate t) {
        return p.getStatus() == PaymentStatus.CONFIRMED && p.getConfirmedOn() != null
                && !p.getConfirmedOn().isBefore(f) && !p.getConfirmedOn().isAfter(t);
    }

    private static Dto.Trend trend(BigDecimal cur, BigDecimal prev, boolean valid) {
        if (!valid) return null;
        int c = cur.compareTo(prev);
        BigDecimal pct = prev.signum() == 0 ? null
                : cur.subtract(prev).multiply(BigDecimal.valueOf(100)).divide(prev.abs(), 1, RoundingMode.HALF_UP);
        return new Dto.Trend(prev, pct, c > 0 ? "up" : c < 0 ? "down" : "flat");
    }

    // ------------------------------------------------------------------ summary cards
    public Dto.Summary summary(LocalDate from, LocalDate to) {
        Snap s = snap(); LedgerCalculator c = s.calc(); LocalDate today = today();
        if (c.isEmpty()) return new Dto.Summary(from, to, true, List.of(), Z, null);

        long len = DAYS.between(from, to) + 1;
        LocalDate pf = from.minusDays(len), pt = from.minusDays(1);
        LocalDate start = c.dataStart().orElse(null);
        boolean flowOk = start != null && !start.isAfter(pf);   // data existed before the comparison window began
        boolean levelOk = start != null && !start.isAfter(pt);

        Position pos = c.positionAt(to), prev = c.positionAt(pt);
        String q = "from=" + from + "&to=" + to;
        List<LoanBalance> bal = c.balancesAt(to);
        long overdueN = bal.stream().filter(b -> b.daysOverdue() > 0).count();
        long confN = s.payments().stream().filter(p -> confirmedIn(p, from, to)).count();
        long intN = s.payments().stream().filter(p -> confirmedIn(p, from, to) && p.getInterestPortion().signum() > 0).count();
        long todayN = s.payments().stream().filter(p -> confirmedIn(p, today, today)).count();
        List<Payment> pending = s.payments().stream().filter(p -> p.getStatus() == PaymentStatus.PENDING).toList();
        BigDecimal pendingAmt = pending.stream().map(Payment::getAmount).reduce(Z, BigDecimal::add);
        LocalDate yday = today.minusDays(1);
        String basisAsOf = "as of " + to;
        String basisPeriod = "in selected period";

        List<Dto.Card> cards = List.of(
            new Dto.Card("principalIssued", "Total principal issued", "cumulative, " + basisAsOf, pos.principalIssued(),
                    (long) s.loans().stream().filter(l -> !l.getDisbursedOn().isAfter(to)).count(),
                    trend(pos.principalIssued(), prev.principalIssued(), levelOk), "kind=loans&scope=all"),
            new Dto.Card("outstandingPrincipal", "Outstanding principal", basisAsOf, pos.outstandingPrincipal(),
                    bal.stream().filter(b -> b.principalOut().signum() > 0).count(),
                    trend(pos.outstandingPrincipal(), prev.outstandingPrincipal(), levelOk), "kind=loans&scope=open"),
            new Dto.Card("interestAccrued", "Interest accrued (not yet received)", basisPeriod,
                    c.interestAccrued(from, to), null,
                    trend(c.interestAccrued(from, to), c.interestAccrued(pf, pt), flowOk), "kind=loans&scope=open"),
            new Dto.Card("interestCollected", "Interest collected", basisPeriod + ", confirmed only",
                    c.interestCollected(from, to), intN,
                    trend(c.interestCollected(from, to), c.interestCollected(pf, pt), flowOk),
                    "kind=payments&status=CONFIRMED&hasInterest=true&" + q),
            new Dto.Card("confirmedPayments", "Confirmed payments received", basisPeriod,
                    c.collections(from, to), confN,
                    trend(c.collections(from, to), c.collections(pf, pt), flowOk),
                    "kind=payments&status=CONFIRMED&" + q),
            new Dto.Card("overdueBalance", "Overdue balance", basisAsOf, c.overdueBalance(to), overdueN,
                    trend(c.overdueBalance(to), c.overdueBalance(pt), levelOk), "kind=loans&scope=overdue"),
            new Dto.Card("todaysCollections", "Today's collections", "confirmed today (" + today + ")",
                    c.collections(today, today), todayN,
                    trend(c.collections(today, today), c.collections(yday, yday),
                          start != null && !start.isAfter(yday)),
                    "kind=payments&status=CONFIRMED&from=" + today + "&to=" + today),
            new Dto.Card("pendingVerification", "Pending payment verification", "right now, not counted as collected",
                    pendingAmt, (long) pending.size(), null, "kind=payments&status=PENDING"));

        // PROJECTED: interest the open loans would accrue over 30 days if nothing is repaid. Never mixed into actuals.
        Map<Long, BigDecimal> pOut = c.balancesAt(today).stream()
                .collect(Collectors.toMap(b -> b.loan().id(), LoanBalance::principalOut));
        BigDecimal projected = s.loans().stream().filter(l -> l.getStatus() == Enums.LoanStatus.ACTIVE)
                .map(l -> LedgerCalculator.dailyInterest(pOut.getOrDefault(l.getId(), BigDecimal.ZERO), l.getAnnualRatePercent())
                        .multiply(BigDecimal.valueOf(30)))
                .reduce(Z, BigDecimal::add);
        return new Dto.Summary(from, to, false, cards, projected,
                "Projection: next 30 days of interest on open principal, assuming no repayments. Not received money.");
    }

    // ------------------------------------------------------------------ chart series
    private static String[] meta(Metric m) {   // label, nature, explanation
        return switch (m) {
            case PRINCIPAL_OUTSTANDING -> new String[]{"Principal outstanding", "BALANCE",
                    "Principal issued minus confirmed principal repayments, as of the end of each period."};
            case TOTAL_OUTSTANDING -> new String[]{"Total outstanding balance", "BALANCE",
                    "Outstanding principal plus accrued interest that has not yet been collected."};
            case CONFIRMED_COLLECTIONS -> new String[]{"Confirmed collections", "CONFIRMED",
                    "Payments verified as confirmed, by confirmation date. Pending, failed, refunded and reversed payments are excluded."};
            case INTEREST_COLLECTED -> new String[]{"Interest collected", "CONFIRMED",
                    "Interest portion of confirmed payments only."};
            case INTEREST_ACCRUED -> new String[]{"Interest accrued", "ACCRUED",
                    "Interest earned on paper per day. This is NOT money received."};
            case CASH_FLOW -> new String[]{"Net cash flow", "CONFIRMED",
                    "Confirmed collections minus principal disbursed minus operating expenses."};
        };
    }

    private static List<Dto.Pt> pts(List<Point> l) { return l.stream().map(p -> new Dto.Pt(p.date(), p.value())).toList(); }

    public Dto.SeriesResponse series(Metric m, LocalDate from, LocalDate to, Bucket bucket, boolean compare) {
        Snap s = snap(); LedgerCalculator c = s.calc(); LocalDate today = today();
        Bucket b = bucket != null ? bucket : LedgerCalculator.autoBucket(from, to);
        String[] meta = meta(m);
        if (c.isEmpty()) {
            return new Dto.SeriesResponse(m.name(), meta[0], m.level ? "LEVEL" : "FLOW", meta[1], meta[2], b.name(),
                    from, to, true, List.of(), null, null, null, null);
        }
        List<Dto.Pt> points = pts(c.series(m, from, to, b));

        List<Dto.Pt> previous = null; LocalDate pf = null, pt = null;
        if (compare) {
            long len = DAYS.between(from, to) + 1;
            pf = from.minusDays(len); pt = from.minusDays(1);
            LocalDate start = c.dataStart().orElse(null);
            if (start != null && !start.isAfter(pf)) previous = pts(c.series(m, pf, pt, b));
            else { pf = null; pt = null; }   // not enough history: no comparison rather than a misleading one
        }

        // PROJECTED line (dashed in the UI): total balance if nothing is repaid and interest keeps accruing.
        List<Dto.Pt> projection = null;
        if (m == Metric.TOTAL_OUTSTANDING && to.equals(today)) {
            Map<Long, BigDecimal> pOut = c.balancesAt(today).stream()
                    .collect(Collectors.toMap(x -> x.loan().id(), LoanBalance::principalOut));
            BigDecimal daily = s.loans().stream().filter(l -> l.getStatus() == Enums.LoanStatus.ACTIVE)
                    .map(l -> LedgerCalculator.dailyInterest(pOut.getOrDefault(l.getId(), BigDecimal.ZERO), l.getAnnualRatePercent()))
                    .reduce(Z, BigDecimal::add);
            if (daily.signum() > 0) {
                BigDecimal run = c.positionAt(today).totalOutstanding();
                List<Dto.Pt> pr = new ArrayList<>();
                pr.add(new Dto.Pt(today, run));
                for (int i = 1; i <= 30; i++) { run = run.add(daily); pr.add(new Dto.Pt(today.plusDays(i), run)); }
                projection = pr;
            }
        }
        boolean empty = points.stream().allMatch(p -> p.value().signum() == 0) && !m.level;
        return new Dto.SeriesResponse(m.name(), meta[0], m.level ? "LEVEL" : "FLOW", meta[1], meta[2], b.name(),
                from, to, empty, points, previous, pf, pt, projection);
    }

    // ------------------------------------------------------------------ cash-flow lifecycle
    public Dto.FlowResponse flow() {
        Snap s = snap(); LocalDate today = today();
        List<Loan> loans = s.loans(); List<Payment> ps = s.payments();
        List<LoanBalance> bal = s.calc().balancesAt(today);
        long open = bal.stream().filter(b -> b.total().signum() > 0).count();
        BigDecimal unpaidInt = bal.stream().map(LoanBalance::interestUnpaid).filter(v -> v.signum() > 0).reduce(Z, BigDecimal::add);
        boolean accruedToday = accrualRepo.existsByAccrualDate(today);

        Predicate<Payment> pend = p -> p.getStatus() == PaymentStatus.PENDING;
        Predicate<Payment> conf = p -> p.getStatus() == PaymentStatus.CONFIRMED;
        Predicate<Payment> bad = p -> p.getStatus() == PaymentStatus.FAILED || p.getStatus() == PaymentStatus.REVERSED
                || p.getStatus() == PaymentStatus.REFUNDED;
        long nPend = ps.stream().filter(pend).count(), nConf = ps.stream().filter(conf).count(), nBad = ps.stream().filter(bad).count();
        long nSetPend = ps.stream().filter(p -> conf.test(p) && p.getSettlementStatus() == SettlementStatus.SETTLEMENT_PENDING).count();
        long nSettled = ps.stream().filter(p -> conf.test(p) && p.getSettlementStatus() == SettlementStatus.SETTLED).count();
        BigDecimal aPend = sumAmt(ps, pend), aConf = sumAmt(ps, conf), aBad = sumAmt(ps, bad);
        BigDecimal aSet = sumAmt(ps, p -> conf.test(p) && p.getSettlementStatus() != SettlementStatus.NOT_APPLICABLE);

        List<Dto.FlowStage> st = new ArrayList<>();
        st.add(new Dto.FlowStage("issued", "Principal issued", loans.size(),
                loans.stream().map(Loan::getPrincipal).reduce(Z, BigDecimal::add), "DISBURSED", "Disbursed", false,
                Map.of("active", loans.stream().filter(l -> l.getStatus() == Enums.LoanStatus.ACTIVE).count(),
                       "closed", loans.stream().filter(l -> l.getStatus() != Enums.LoanStatus.ACTIVE).count()),
                "kind=loans&scope=all"));
        st.add(new Dto.FlowStage("accrues", "Interest accrues", open, unpaidInt,
                open > 0 ? "AWAITING_PAYMENT" : "NONE", open > 0 ? "Awaiting payment" : "Nothing accruing",
                accruedToday, Map.of("loansWithBalance", open), "kind=loans&scope=open"));
        st.add(new Dto.FlowStage("repayment", "Customer repayment", ps.size(),
                ps.stream().map(Payment::getAmount).reduce(Z, BigDecimal::add),
                nPend > 0 ? "PAYMENT_PENDING_VERIFICATION" : nConf > 0 ? "PAYMENT_CONFIRMED" : "AWAITING_PAYMENT",
                nPend > 0 ? "Payment pending verification" : nConf > 0 ? "Payment confirmed" : "Awaiting payment",
                false, Map.of("pending", nPend, "confirmed", nConf, "failedOrReversed", nBad), "kind=payments"));
        st.add(new Dto.FlowStage("verification", "Payment verification", nPend, aPend,
                nPend > 0 ? "PAYMENT_PENDING_VERIFICATION" : "NONE", nPend > 0 ? "Payment pending verification" : "Nothing waiting",
                nPend > 0, Map.of("pending", nPend), "kind=payments&status=PENDING"));
        st.add(new Dto.FlowStage("ledger", "Ledger updated", nConf, aConf, "PAYMENT_CONFIRMED", "Payment confirmed", false,
                Map.of("confirmed", nConf), "kind=payments&status=CONFIRMED"));
        st.add(new Dto.FlowStage("settlement", "Bank settlement", nSetPend + nSettled, aSet,
                nSetPend > 0 ? "SETTLEMENT_PENDING" : nSettled > 0 ? "SETTLED" : "NONE",
                nSetPend > 0 ? "Settlement pending" : nSettled > 0 ? "Settled" : "Nothing to settle",
                nSetPend > 0, Map.of("settlementPending", nSetPend, "settled", nSettled),
                "kind=payments&status=CONFIRMED&settlement=" + (nSetPend > 0 ? "SETTLEMENT_PENDING" : "SETTLED")));
        Dto.FlowStage ex = new Dto.FlowStage("exceptions", "Failed or reversed", nBad, aBad,
                nBad > 0 ? "FAILED_OR_REVERSED" : "NONE", nBad > 0 ? "Failed or reversed" : "None", false,
                Map.of("failedOrReversed", nBad), "kind=payments&status=EXCEPTIONS");
        return new Dto.FlowResponse(st, ex);
    }

    private static BigDecimal sumAmt(List<Payment> ps, Predicate<Payment> f) {
        return ps.stream().filter(f).map(Payment::getAmount).reduce(Z, BigDecimal::add);
    }

    // ------------------------------------------------------------------ activity feed
    public List<Dto.Activity> activity(int limit) {
        List<Dto.Activity> out = new ArrayList<>();
        for (Payment p : paymentRepo.recent(PageRequest.of(0, Math.max(1, Math.min(limit, 50))))) {
            String title = switch (p.getStatus()) {
                case PENDING -> "Payment awaiting verification";
                case CONFIRMED -> "Payment confirmed";
                case FAILED -> "Payment failed";
                case REVERSED -> "Payment reversed";
                case REFUNDED -> "Payment refunded";
            };
            out.add(new Dto.Activity("PAYMENT", title, p.getLoan().getCustomer().getName() + " via " + p.getMethod(),
                    p.getAmount(), p.getStatus().name(), p.getCreatedAt(),
                    "kind=payments&status=" + p.getStatus().name()));
        }
        loanRepo.disbursedUpTo(today()).stream()
                .sorted(Comparator.comparing(Loan::getDisbursedOn).reversed()).limit(limit)
                .forEach(l -> out.add(new Dto.Activity("LOAN", "Loan disbursed", l.getCustomer().getName(),
                        l.getPrincipal(), "DISBURSED", l.getDisbursedOn().atStartOfDay(), "kind=loans&scope=all")));
        return out.stream().sorted(Comparator.comparing(Dto.Activity::at).reversed()).limit(limit).toList();
    }

    // ------------------------------------------------------------------ monthly analytics
    public List<Dto.MonthDto> monthly(int months) {
        Snap s = snap(); LedgerCalculator c = s.calc(); LocalDate today = today();
        if (c.isEmpty()) return List.of();
        LocalDate start = c.dataStart().orElse(today);
        List<Dto.MonthDto> out = new ArrayList<>();
        YearMonth cur = YearMonth.from(today);
        for (int i = months - 1; i >= 0; i--) {
            YearMonth ym = cur.minusMonths(i);
            MonthRow r = c.monthRow(ym, today);
            boolean partial = ym.equals(cur) && today.isBefore(ym.atEndOfMonth());
            YearMonth pm = ym.minusMonths(1);
            // Comparable window: same number of elapsed days in the previous month (full month if this one is complete).
            LocalDate cf = pm.atDay(1);
            LocalDate ct = partial ? pm.atDay(Math.min(today.getDayOfMonth(), pm.lengthOfMonth())) : pm.atEndOfMonth();
            boolean ok = !start.isAfter(cf);
            BigDecimal prevCol = ok ? c.collections(cf, ct) : null;
            BigDecimal pct = (ok && prevCol.signum() != 0)
                    ? r.collections().subtract(prevCol).multiply(BigDecimal.valueOf(100)).divide(prevCol, 1, RoundingMode.HALF_UP) : null;
            String note = !ok ? "No earlier data to compare" : partial
                    ? "Compared with " + cf + " to " + ct + " (same elapsed days)" : "Compared with full " + pm;
            out.add(new Dto.MonthDto(ym.toString(), ym.getMonth().name().substring(0, 1) + ym.getMonth().name().substring(1, 3).toLowerCase() + " " + ym.getYear(),
                    partial, r.collections(), r.principalRecovered(), r.interestCollected(), r.interestAccrued(),
                    r.disbursed(), r.expenses(), r.netCashFlow(), r.outstandingPrincipalEnd(), prevCol, pct, note));
        }
        return out;
    }

    // ------------------------------------------------------------------ distributions
    public Dto.Distribution distribution(LocalDate from, LocalDate to) {
        Snap s = snap(); LedgerCalculator c = s.calc();
        List<Payment> conf = s.payments().stream().filter(p -> confirmedIn(p, from, to)).toList();

        Map<String, List<Payment>> byCust = conf.stream().collect(Collectors.groupingBy(p -> p.getLoan().getCustomer().getName()));
        List<Dto.Slice> custAll = byCust.entrySet().stream()
                .map(e -> new Dto.Slice(e.getKey(), e.getValue().stream().map(Payment::getAmount).reduce(Z, BigDecimal::add), e.getValue().size()))
                .sorted(Comparator.comparing(Dto.Slice::value).reversed()).toList();
        List<Dto.Slice> customers = new ArrayList<>(custAll.stream().limit(7).toList());
        if (custAll.size() > 7) {
            List<Dto.Slice> rest = custAll.subList(7, custAll.size());
            customers.add(new Dto.Slice("Others (" + rest.size() + ")",
                    rest.stream().map(Dto.Slice::value).reduce(Z, BigDecimal::add), rest.stream().mapToLong(Dto.Slice::count).sum()));
        }
        List<Dto.Slice> methods = conf.stream().collect(Collectors.groupingBy(Payment::getMethod)).entrySet().stream()
                .map(e -> new Dto.Slice(e.getKey().name(), e.getValue().stream().map(Payment::getAmount).reduce(Z, BigDecimal::add), e.getValue().size()))
                .sorted(Comparator.comparing(Dto.Slice::value).reversed()).toList();

        List<LoanBalance> bal = c.balancesAt(to).stream().filter(b -> b.total().signum() > 0).toList();
        String[] names = {"Not yet due", "1–30 days overdue", "31–60 days overdue", "61–90 days overdue", "Over 90 days overdue"};
        BigDecimal[] sums = new BigDecimal[5]; long[] cnt = new long[5];
        Arrays.fill(sums, Z);
        for (LoanBalance b : bal) {
            long d = b.daysOverdue();
            int i = d == 0 ? 0 : d <= 30 ? 1 : d <= 60 ? 2 : d <= 90 ? 3 : 4;
            sums[i] = sums[i].add(b.total()); cnt[i]++;
        }
        List<Dto.Slice> aging = new ArrayList<>();
        for (int i = 0; i < 5; i++) aging.add(new Dto.Slice(names[i], sums[i], cnt[i]));
        BigDecimal due = sums[0];
        BigDecimal overdue = sums[1].add(sums[2]).add(sums[3]).add(sums[4]);
        return new Dto.Distribution(customers, methods, aging, due, overdue);
    }

    // ------------------------------------------------------------------ drill-down records
    public List<Dto.TxRow> transactions(String kind, String status, String settlement, String method,
                                        LocalDate from, LocalDate to, boolean hasInterest, String scope) {
        Snap s = snap(); LocalDate today = today();
        List<Dto.TxRow> rows = new ArrayList<>();
        if ("loans".equals(kind)) {
            for (LoanBalance b : s.calc().balancesAt(today)) {
                boolean overdue = b.daysOverdue() > 0, open = b.total().signum() > 0;
                if ("overdue".equals(scope) && !overdue) continue;
                if ("open".equals(scope) && !open) continue;
                String st = overdue ? "OVERDUE" : open ? "OPEN" : "CLEARED";
                rows.add(new Dto.TxRow("LOAN", b.loan().id(), b.loan().disbursedOn(), b.loan().customerName(), b.total(),
                        b.principalOut(), b.interestUnpaid(), st, null, null,
                        "Due " + b.loan().dueOn() + (overdue ? " · " + b.daysOverdue() + " days overdue" : "")));
            }
            rows.sort(Comparator.comparing(Dto.TxRow::amount).reversed());
            return rows.stream().limit(500).toList();
        }
        for (Payment p : s.payments()) {
            LocalDate when = p.getConfirmedOn() != null ? p.getConfirmedOn() : p.getCreatedAt().toLocalDate();
            if (from != null && when.isBefore(from)) continue;
            if (to != null && when.isAfter(to)) continue;
            if (status != null && !status.isBlank()) {
                if ("EXCEPTIONS".equals(status)) {
                    if (p.getStatus() == PaymentStatus.PENDING || p.getStatus() == PaymentStatus.CONFIRMED) continue;
                } else if (!p.getStatus().name().equals(status)) continue;
            }
            if (settlement != null && !settlement.isBlank() && !p.getSettlementStatus().name().equals(settlement)) continue;
            if (method != null && !method.isBlank() && !p.getMethod().name().equals(method)) continue;
            if (hasInterest && p.getInterestPortion().signum() <= 0) continue;
            rows.add(new Dto.TxRow("PAYMENT", p.getId(), when, p.getLoan().getCustomer().getName(), p.getAmount(),
                    p.getPrincipalPortion(), p.getInterestPortion(), p.getStatus().name(), p.getSettlementStatus().name(),
                    p.getMethod().name(), p.getReference()));
        }
        rows.sort(Comparator.comparing(Dto.TxRow::date).reversed());
        return rows.stream().limit(500).toList();
    }
}
