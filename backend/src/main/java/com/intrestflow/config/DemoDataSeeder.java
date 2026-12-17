package com.intrestflow.config;

import com.intrestflow.analytics.LedgerCalculator;
import com.intrestflow.domain.*;
import com.intrestflow.domain.Enums.*;
import com.intrestflow.repo.Repos.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * OPT-IN (profile "demo"). Writes ordinary database rows so you can see the dashboard populated while developing.
 * The UI shows a "demo data" notice when these customers exist. Never enable in production.
 * Interest follows the same rule as AccrualService, so the ledger stays internally consistent.
 */
@Component
@Profile("demo")
public class DemoDataSeeder implements ApplicationRunner {
    private final CustomerRepo customers; private final LoanRepo loans; private final AccrualRepo accruals;
    private final PaymentRepo payments; private final ExpenseRepo expenses; private final ZoneId zone;

    public DemoDataSeeder(CustomerRepo c, LoanRepo l, AccrualRepo a, PaymentRepo p, ExpenseRepo e,
                          @Value("${app.zone:Asia/Kolkata}") String zone) {
        this.customers = c; this.loans = l; this.accruals = a; this.payments = p; this.expenses = e; this.zone = ZoneId.of(zone);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (customers.count() > 0) return;
        LocalDate today = LocalDate.now(zone);
        Random rnd = new Random(42);
        String[] names = {"Asha Traders", "Bala Textiles", "Chitra Stores", "Devan Motors", "Esha Boutique", "Farook Hardware", "Gita Dairy", "Hari Agro"};
        int[] rate = {24, 18, 21, 24, 15, 30, 18, 24};
        int[] daysAgo = {300, 270, 240, 200, 170, 120, 80, 45};
        long[] principal = {250000, 120000, 180000, 300000, 90000, 150000, 60000, 200000};
        PaymentMethod[] methods = PaymentMethod.values();
        List<InterestAccrual> accrualRows = new ArrayList<>();
        List<Payment> paymentRows = new ArrayList<>();
        List<Loan> savedLoans = new ArrayList<>();

        for (int i = 0; i < names.length; i++) {
            Customer c = new Customer(); c.setName(names[i]); c.setPhone("90000000" + (10 + i));
            c = customers.save(c);
            Loan l = new Loan();
            l.setCustomer(c); l.setPrincipal(BigDecimal.valueOf(principal[i]).setScale(2));
            l.setAnnualRatePercent(BigDecimal.valueOf(rate[i]));
            l.setDisbursedOn(today.minusDays(daysAgo[i])); l.setDueOn(l.getDisbursedOn().plusDays(i % 2 == 0 ? 180 : 120));
            l = loans.save(l); savedLoans.add(l);

            BigDecimal principalOut = l.getPrincipal(), interestUnpaid = BigDecimal.ZERO;
            BigDecimal chunkSize = l.getPrincipal().multiply(new BigDecimal("0.10")).setScale(2, RoundingMode.HALF_UP);
            int maxPays = (i % 4 == 3) ? 2 : 99;             // every 4th customer stops paying and goes overdue
            int made = 0; LocalDate nextPay = l.getDisbursedOn().plusDays(30);
            for (LocalDate d = l.getDisbursedOn().plusDays(1); !d.isAfter(today); d = d.plusDays(1)) {
                BigDecimal amt = LedgerCalculator.dailyInterest(principalOut, l.getAnnualRatePercent());
                if (amt.signum() > 0) {
                    InterestAccrual a = new InterestAccrual(); a.setLoan(l); a.setAccrualDate(d); a.setAmount(amt);
                    accrualRows.add(a); interestUnpaid = interestUnpaid.add(amt);
                }
                if (d.equals(nextPay) && made < maxPays && principalOut.signum() > 0) {
                    BigDecimal chunk = chunkSize.min(principalOut);
                    Payment p = new Payment();
                    p.setLoan(l); p.setPrincipalPortion(chunk); p.setInterestPortion(interestUnpaid);
                    p.setAmount(chunk.add(interestUnpaid)); p.setMethod(methods[rnd.nextInt(methods.length)]);
                    p.setCreatedAt(d.atTime(10, 0)); p.setReference("DEMO-" + l.getId() + "-" + made);
                    if (d.equals(today)) {
                        p.setStatus(PaymentStatus.PENDING);                       // waits for verification, changes nothing
                    } else if (rnd.nextInt(14) == 0) {
                        p.setStatus(PaymentStatus.FAILED);
                    } else if (rnd.nextInt(20) == 0) {
                        p.setStatus(PaymentStatus.REVERSED); p.setConfirmedOn(d);
                    } else {
                        p.setStatus(PaymentStatus.CONFIRMED); p.setConfirmedOn(d);
                        if (d.isAfter(today.minusDays(3))) p.setSettlementStatus(SettlementStatus.SETTLEMENT_PENDING);
                        else { p.setSettlementStatus(SettlementStatus.SETTLED); p.setSettledOn(d.plusDays(1)); }
                        principalOut = principalOut.subtract(chunk); interestUnpaid = BigDecimal.ZERO;
                    }
                    paymentRows.add(p); made++; nextPay = nextPay.plusDays(30);
                }
            }
        }
        // two payments waiting for verification today
        for (int k = 0; k < 2; k++) {
            Payment p = new Payment(); Loan l = savedLoans.get(k);
            p.setLoan(l); p.setPrincipalPortion(new BigDecimal("4000.00")); p.setInterestPortion(new BigDecimal("1000.00"));
            p.setAmount(new BigDecimal("5000.00")); p.setMethod(PaymentMethod.UPI); p.setStatus(PaymentStatus.PENDING);
            p.setReference("DEMO-PENDING-" + k); paymentRows.add(p);
        }
        accruals.saveAll(accrualRows);
        payments.saveAll(paymentRows);

        List<Expense> exp = new ArrayList<>();
        for (int m = 9; m >= 0; m--) {
            Expense e = new Expense(); e.setCategory(m % 2 == 0 ? "Collection agent fees" : "Software and office");
            e.setAmount(BigDecimal.valueOf(3000 + rnd.nextInt(5000)).setScale(2));
            e.setSpentOn(today.minusMonths(m).withDayOfMonth(Math.min(5, today.getDayOfMonth())));
            exp.add(e);
        }
        expenses.saveAll(exp);
    }
}
