package com.intrestflow.analytics;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** API response shapes. Money is serialised as plain decimals (2 dp). */
public final class Dto {
    private Dto() {}

    public record Trend(BigDecimal previous, BigDecimal changePct, String direction) {}
    /** basis explains what the number means (e.g. "in selected period", "as of 22 Oct"). drill = query string for /transactions. */
    public record Card(String key, String title, String basis, BigDecimal amount, Long count, Trend trend, String drill) {}
    public record Summary(LocalDate from, LocalDate to, boolean empty, List<Card> cards,
                          BigDecimal projectedInterest30d, String projectedNote) {}

    public record Pt(LocalDate date, BigDecimal value) {}
    public record SeriesResponse(String metric, String label, String kind, String nature, String explanation,
                                 String bucket, LocalDate from, LocalDate to, boolean empty,
                                 List<Pt> points, List<Pt> previous, LocalDate previousFrom, LocalDate previousTo,
                                 List<Pt> projection) {}

    public record FlowStage(String key, String label, long count, BigDecimal amount, String status,
                            String statusLabel, boolean inProgress, Map<String, Long> breakdown, String drill) {}
    public record FlowResponse(List<FlowStage> stages, FlowStage exceptions) {}

    public record Activity(String kind, String title, String detail, BigDecimal amount, String status,
                           LocalDateTime at, String drill) {}

    public record MonthDto(String month, String label, boolean partial, BigDecimal collections,
                           BigDecimal principalRecovered, BigDecimal interestCollected, BigDecimal interestAccrued,
                           BigDecimal disbursed, BigDecimal expenses, BigDecimal netCashFlow,
                           BigDecimal outstandingPrincipalEnd, BigDecimal comparablePrevCollections,
                           BigDecimal collectionsChangePct, String comparableNote) {}

    public record Slice(String name, BigDecimal value, long count) {}
    public record Distribution(List<Slice> customers, List<Slice> methods, List<Slice> aging,
                               BigDecimal due, BigDecimal overdue) {}

    public record TxRow(String kind, long id, LocalDate date, String customer, BigDecimal amount,
                        BigDecimal principal, BigDecimal interest, String status, String settlement,
                        String method, String note) {}
}
