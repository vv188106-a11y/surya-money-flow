package com.intrestflow.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A repayment. principalPortion + interestPortion = amount.
 * The ledger only counts rows with status CONFIRMED, dated by confirmedOn.
 */
@Entity
@Table(name = "payments", indexes = {@Index(columnList = "status"), @Index(columnList = "confirmedOn")})
public class Payment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY) private Loan loan;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal principalPortion;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal interestPortion;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Enums.PaymentMethod method;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Enums.PaymentStatus status = Enums.PaymentStatus.PENDING;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Enums.SettlementStatus settlementStatus = Enums.SettlementStatus.NOT_APPLICABLE;
    @Column(nullable = false) private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDate confirmedOn;
    private LocalDate settledOn;
    private String reference;

    public Long getId() { return id; }
    public Loan getLoan() { return loan; }
    public void setLoan(Loan l) { this.loan = l; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal a) { this.amount = a; }
    public BigDecimal getPrincipalPortion() { return principalPortion; }
    public void setPrincipalPortion(BigDecimal p) { this.principalPortion = p; }
    public BigDecimal getInterestPortion() { return interestPortion; }
    public void setInterestPortion(BigDecimal i) { this.interestPortion = i; }
    public Enums.PaymentMethod getMethod() { return method; }
    public void setMethod(Enums.PaymentMethod m) { this.method = m; }
    public Enums.PaymentStatus getStatus() { return status; }
    public void setStatus(Enums.PaymentStatus s) { this.status = s; }
    public Enums.SettlementStatus getSettlementStatus() { return settlementStatus; }
    public void setSettlementStatus(Enums.SettlementStatus s) { this.settlementStatus = s; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime t) { this.createdAt = t; }
    public LocalDate getConfirmedOn() { return confirmedOn; }
    public void setConfirmedOn(LocalDate d) { this.confirmedOn = d; }
    public LocalDate getSettledOn() { return settledOn; }
    public void setSettledOn(LocalDate d) { this.settledOn = d; }
    public String getReference() { return reference; }
    public void setReference(String r) { this.reference = r; }
}
