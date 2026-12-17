package com.intrestflow.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity @Table(name = "expenses", indexes = @Index(columnList = "spentOn"))
public class Expense {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private String category;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;
    @Column(nullable = false) private LocalDate spentOn;
    public Long getId() { return id; }
    public String getCategory() { return category; }
    public void setCategory(String c) { this.category = c; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal a) { this.amount = a; }
    public LocalDate getSpentOn() { return spentOn; }
    public void setSpentOn(LocalDate d) { this.spentOn = d; }
}
