package com.intrestflow.analytics;

import com.intrestflow.domain.*;
import com.intrestflow.repo.Repos.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posts one interest_accruals row per active loan per day. Rows are real ledger records.
 * Rule: interest for day D = outstanding principal at the start of D (confirmed principal paid before D) x rate / 365.
 * The unique key (loan, date) plus the existence check make re-runs and backfills idempotent: no double accrual.
 */
@Service
public class AccrualService {
    private static final Logger log = LoggerFactory.getLogger(AccrualService.class);
    private final LoanRepo loans; private final AccrualRepo accruals; private final PaymentRepo payments;
    private final ZoneId zone;

    public AccrualService(LoanRepo loans, AccrualRepo accruals, PaymentRepo payments,
                          @Value("${app.zone:Asia/Kolkata}") String zone) {
        this.loans = loans; this.accruals = accruals; this.payments = payments; this.zone = ZoneId.of(zone);
    }

    @Scheduled(cron = "${app.accrual-cron:0 5 0 * * *}", zone = "${app.zone:Asia/Kolkata}")
    public void nightly() { int n = accrueThrough(LocalDate.now(zone)); log.info("Interest accrual posted {} rows", n); }

    /** Posts any missing accrual rows up to and including 'through'. Returns the number of rows created. */
    @Transactional
    public synchronized int accrueThrough(LocalDate through) {
        List<Loan> active = loans.findByStatus(Enums.LoanStatus.ACTIVE);
        Map<Long, List<Payment>> paid = payments.confirmedUpTo(through).stream()
                .collect(Collectors.groupingBy(p -> p.getLoan().getId()));
        Set<String> existing = accruals.upTo(through).stream()
                .map(a -> a.getLoan().getId() + "|" + a.getAccrualDate()).collect(Collectors.toSet());
        List<InterestAccrual> toSave = new ArrayList<>();
        for (Loan l : active) {
            List<Payment> lp = paid.getOrDefault(l.getId(), List.of());
            for (LocalDate d = l.getDisbursedOn().plusDays(1); !d.isAfter(through); d = d.plusDays(1)) {
                if (existing.contains(l.getId() + "|" + d)) continue;
                final LocalDate day = d;
                BigDecimal recovered = lp.stream().filter(p -> p.getConfirmedOn().isBefore(day))
                        .map(Payment::getPrincipalPortion).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal amount = LedgerCalculator.dailyInterest(l.getPrincipal().subtract(recovered), l.getAnnualRatePercent());
                if (amount.signum() <= 0) continue;
                InterestAccrual a = new InterestAccrual();
                a.setLoan(l); a.setAccrualDate(d); a.setAmount(amount);
                toSave.add(a);
            }
        }
        accruals.saveAll(toSave);
        return toSave.size();
    }
}
