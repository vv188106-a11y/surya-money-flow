package com.intrestflow.analytics;

import static org.junit.jupiter.api.Assertions.*;

import com.intrestflow.analytics.LedgerCalculator.*;
import com.intrestflow.domain.Enums.PaymentMethod;
import com.intrestflow.domain.Enums.PaymentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Known ledger scenario, every expected figure worked out by hand (see comments). */
class LedgerCalculatorTest {

    static BigDecimal b(String s) { return new BigDecimal(s); }
    static LocalDate d(String s) { return LocalDate.parse(s); }
    static void eq(String expected, BigDecimal actual) {
        assertEquals(0, b(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    // L1: A, 100000 @24%, 2026-01-01, due 2026-04-01.  L2: B, 50000 @18%, 2026-02-01, due 2026-03-01.
    static final LoanRec L1 = new LoanRec(1, 1, "Asha", b("100000.00"), d("2026-01-01"), d("2026-04-01"));
    static final LoanRec L2 = new LoanRec(2, 2, "Bala", b("50000.00"), d("2026-02-01"), d("2026-03-01"));
    static final List<AccrualRec> ACC = List.of(
            new AccrualRec(1, d("2026-01-02"), b("65.75")), new AccrualRec(1, d("2026-01-03"), b("65.75")),
            new AccrualRec(1, d("2026-01-04"), b("65.75")),
            new AccrualRec(2, d("2026-02-02"), b("24.66")), new AccrualRec(2, d("2026-02-03"), b("24.66")));
    // P1 confirmed 10000 principal + 131.50 interest. P2 pending, P3 failed, P5 reversed -> all excluded.
    static final PayRec P1 = new PayRec(1, 1, 1, "Asha", b("10131.50"), b("10000.00"), b("131.50"), PaymentMethod.UPI, PaymentStatus.CONFIRMED, d("2026-01-03"));
    static final PayRec P2 = new PayRec(2, 1, 1, "Asha", b("5000.00"), b("5000.00"), b("0.00"), PaymentMethod.CASH, PaymentStatus.PENDING, null);
    static final PayRec P3 = new PayRec(3, 2, 2, "Bala", b("2000.00"), b("2000.00"), b("0.00"), PaymentMethod.UPI, PaymentStatus.FAILED, null);
    static final PayRec P4 = new PayRec(4, 2, 2, "Bala", b("3024.66"), b("3000.00"), b("24.66"), PaymentMethod.CASH, PaymentStatus.CONFIRMED, d("2026-02-03"));
    static final PayRec P5 = new PayRec(5, 2, 2, "Bala", b("1000.00"), b("1000.00"), b("0.00"), PaymentMethod.CARD, PaymentStatus.REVERSED, d("2026-02-03"));
    static final List<ExpenseRec> EXP = List.of(new ExpenseRec(d("2026-01-10"), b("500.00")));

    static LedgerCalculator calc() { return new LedgerCalculator(List.of(L1, L2), ACC, List.of(P1, P2, P3, P4, P5), EXP); }

    @Test void positionExcludesPendingFailedAndReversed() {
        Position p = calc().positionAt(d("2026-02-03"));
        eq("150000.00", p.principalIssued());
        eq("13000.00", p.principalRecovered());
        eq("137000.00", p.outstandingPrincipal());
        eq("246.57", p.interestAccrued());      // 3*65.75 + 2*24.66
        eq("156.16", p.interestCollected());    // 131.50 + 24.66
        eq("90.41", p.accruedUnpaid());
        eq("137090.41", p.totalOutstanding());
    }

    @Test void accruedInterestIsNeverCountedAsCollected() {
        Position p = calc().positionAt(d("2026-01-02"));
        eq("65.75", p.interestAccrued());
        eq("0.00", p.interestCollected());
        eq("100065.75", p.totalOutstanding());
    }

    @Test void periodSums() {
        LedgerCalculator c = calc();
        eq("13156.16", c.collections(d("2026-01-01"), d("2026-02-28")));
        eq("156.16", c.interestCollected(d("2026-01-01"), d("2026-02-28")));
        eq("13000.00", c.principalRecovered(d("2026-01-01"), d("2026-02-28")));
        eq("-137343.84", c.netCashFlow(d("2026-01-01"), d("2026-02-03"))); // 13156.16 - 150000 - 500
    }

    @Test void duplicatePaymentRowsAreNotDoubleCounted() {
        LedgerCalculator c = new LedgerCalculator(List.of(L1, L2), ACC, List.of(P1, P1, P4, P4), EXP);
        eq("13156.16", c.collections(d("2026-01-01"), d("2026-02-28")));
    }

    @Test void overdueBalances() {
        LedgerCalculator c = calc();
        eq("0.00", c.overdueBalance(d("2026-02-20")));
        eq("47024.66", c.overdueBalance(d("2026-03-10")));   // L2: 47000 + (49.32-24.66... accrued 49.32 - paid 24.66)
        eq("137090.41", c.overdueBalance(d("2026-04-02")));  // L1 90065.75 + L2 47024.66
        LoanBalance lb = c.balancesAt(d("2026-03-10")).stream().filter(x -> x.loan().id() == 2).findFirst().orElseThrow();
        assertEquals(9L, lb.daysOverdue());
    }

    @Test void levelSeriesDaily() {
        List<Point> s = calc().series(Metric.PRINCIPAL_OUTSTANDING, d("2026-01-01"), d("2026-01-04"), Bucket.DAY);
        assertEquals(4, s.size());
        eq("100000.00", s.get(0).value()); eq("100000.00", s.get(1).value());
        eq("90000.00", s.get(2).value());  eq("90000.00", s.get(3).value());
        eq("90065.75", calc().series(Metric.TOTAL_OUTSTANDING, d("2026-01-01"), d("2026-01-04"), Bucket.DAY).get(3).value());
    }

    @Test void levelSeriesUsesOpeningBalanceBeforeRange() {
        List<Point> s = calc().series(Metric.PRINCIPAL_OUTSTANDING, d("2026-01-04"), d("2026-01-05"), Bucket.DAY);
        eq("90000.00", s.get(0).value());
    }

    @Test void flowSeriesDailyAndWeekly() {
        List<Point> daily = calc().series(Metric.CONFIRMED_COLLECTIONS, d("2026-01-01"), d("2026-01-04"), Bucket.DAY);
        eq("0.00", daily.get(1).value()); eq("10131.50", daily.get(2).value());
        List<Point> weekly = calc().series(Metric.CONFIRMED_COLLECTIONS, d("2026-01-01"), d("2026-01-14"), Bucket.WEEK);
        assertEquals(2, weekly.size());
        eq("10131.50", weekly.get(0).value()); eq("0.00", weekly.get(1).value());
        List<Point> acc = calc().series(Metric.INTEREST_ACCRUED, d("2026-01-01"), d("2026-01-04"), Bucket.DAY);
        eq("0.00", acc.get(0).value()); eq("65.75", acc.get(3).value());
    }

    @Test void monthRowSeparatesPrincipalInterestAndCashFlow() {
        MonthRow m = calc().monthRow(YearMonth.of(2026, 2), d("2026-02-28"));
        eq("3024.66", m.collections()); eq("3000.00", m.principalRecovered()); eq("24.66", m.interestCollected());
        eq("49.32", m.interestAccrued()); eq("50000.00", m.disbursed()); eq("0.00", m.expenses());
        eq("-46975.34", m.netCashFlow()); eq("137000.00", m.outstandingPrincipalEnd());
    }

    @Test void dailyInterestRoundsToPaise() {
        eq("65.75", LedgerCalculator.dailyInterest(b("100000.00"), b("24")));
        eq("24.66", LedgerCalculator.dailyInterest(b("50000.00"), b("18")));
        eq("0.00", LedgerCalculator.dailyInterest(b("0.00"), b("24")));
    }

    @Test void emptyLedger() {
        LedgerCalculator c = new LedgerCalculator(List.of(), List.of(), List.of(), List.of());
        assertTrue(c.isEmpty());
        assertTrue(c.dataStart().isEmpty());
        eq("0.00", c.positionAt(d("2026-01-01")).totalOutstanding());
    }

    @Test void dataStartIsEarliestRecord() {
        assertEquals(d("2026-01-01"), calc().dataStart().orElseThrow());
    }
}
