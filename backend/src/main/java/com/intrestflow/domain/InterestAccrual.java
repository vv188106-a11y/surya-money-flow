package com.intrestflow.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/** One row per loan per day. The unique key makes double-posting impossible. */
@Entity
@Table(name = "interest_accruals",
       uniqueConstraints = @UniqueConstraint(columnNames = {"loan_id", "accrualDate"}),
       indexes = @Index(columnList = "accrualDate"))
public class InterestAccrual {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY) private Loan loan;
    @Column(nullable = false) private LocalDate accrualDate;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;

    public Long getId() { return id; }
    public Loan getLoan() { return loan; }
    public void setLoan(Loan l) { this.loan = l; }
    public LocalDate getAccrualDate() { return accrualDate; }
    public void setAccrualDate(LocalDate d) { this.accrualDate = d; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal a) { this.amount = a; }
}
