package com.intrestflow.domain;

public final class Enums {
    private Enums() {}
    public enum LoanStatus { ACTIVE, CLOSED, WRITTEN_OFF }
    /** Only CONFIRMED payments ever count as collections. */
    public enum PaymentStatus { PENDING, CONFIRMED, FAILED, REVERSED, REFUNDED }
    public enum SettlementStatus { NOT_APPLICABLE, SETTLEMENT_PENDING, SETTLED }
    public enum PaymentMethod { CASH, UPI, BANK_TRANSFER, CHEQUE, CARD }
}
