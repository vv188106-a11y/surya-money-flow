package com.intrestflow.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity @Table(name = "loans", indexes = @Index(columnList = "disbursedOn"))
public class Loan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY) private Customer customer;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal principal;
    /** Simple interest, annual percentage (e.g. 24.00). */
    @Column(nullable = false, precision = 7, scale = 3) private BigDecimal annualRatePercent;
    @Column(nullable = false) private LocalDate disbursedOn;
    @Column(nullable = false) private LocalDate dueOn;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Enums.LoanStatus status = Enums.LoanStatus.ACTIVE;

    public Long getId() { return id; }
    public Customer getCustomer() { return customer; }
    public void setCustomer(Customer c) { this.customer = c; }
    public BigDecimal getPrincipal() { return principal; }
    public void setPrincipal(BigDecimal p) { this.principal = p; }
    public BigDecimal getAnnualRatePercent() { return annualRatePercent; }
    public void setAnnualRatePercent(BigDecimal r) { this.annualRatePercent = r; }
    public LocalDate getDisbursedOn() { return disbursedOn; }
    public void setDisbursedOn(LocalDate d) { this.disbursedOn = d; }
    public LocalDate getDueOn() { return dueOn; }
    public void setDueOn(LocalDate d) { this.dueOn = d; }
    public Enums.LoanStatus getStatus() { return status; }
    public void setStatus(Enums.LoanStatus s) { this.status = s; }
}
