package com.intrestflow.analytics;

import com.intrestflow.analytics.LedgerCalculator.Bucket;
import com.intrestflow.analytics.LedgerCalculator.Metric;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Every endpoint requires a valid JWT with ADMIN or MANAGER role. Date filtering happens on the server. */
@RestController
@RequestMapping("/api/analytics")
@PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
public class AnalyticsController {
    private static final long MAX_SPAN_DAYS = 3660;
    private final AnalyticsService service;
    private final org.springframework.core.env.Environment env;

    public AnalyticsController(AnalyticsService service, org.springframework.core.env.Environment env) {
        this.service = service; this.env = env;
    }

    /** Lets the UI show a clear notice when the opt-in demo profile (sample rows) is active. */
    @GetMapping("/meta")
    public java.util.Map<String, Object> meta() {
        return java.util.Map.of("demoData", env.acceptsProfiles(org.springframework.core.env.Profiles.of("demo")),
                                "today", service.today().toString());
    }

    private record Range(LocalDate from, LocalDate to) {}

    private Range range(LocalDate from, LocalDate to) {
        LocalDate today = service.today();
        LocalDate t = to == null ? today : to;
        if (t.isAfter(today)) t = today;                       // the ledger has no future actuals
        LocalDate f = from == null ? t.minusDays(29) : from;
        if (f.isAfter(t)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'from' must be on or before 'to'");
        if (java.time.temporal.ChronoUnit.DAYS.between(f, t) > MAX_SPAN_DAYS)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date range too large");
        return new Range(f, t);
    }

    @GetMapping("/summary")
    public Dto.Summary summary(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Range r = range(from, to);
        return service.summary(r.from(), r.to());
    }

    @GetMapping("/series")
    public Dto.SeriesResponse series(@RequestParam String metric,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                     @RequestParam(required = false) String bucket,
                                     @RequestParam(defaultValue = "false") boolean compare) {
        Metric m; Bucket b = null;
        try { m = Metric.valueOf(metric.toUpperCase()); }
        catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown metric: " + metric); }
        try { if (bucket != null && !bucket.isBlank()) b = Bucket.valueOf(bucket.toUpperCase()); }
        catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown bucket: " + bucket); }
        Range r = range(from, to);
        return service.series(m, r.from(), r.to(), b, compare);
    }

    @GetMapping("/flow")
    public Dto.FlowResponse flow() { return service.flow(); }

    @GetMapping("/activity")
    public List<Dto.Activity> activity(@RequestParam(defaultValue = "12") int limit) { return service.activity(limit); }

    @GetMapping("/monthly")
    public List<Dto.MonthDto> monthly(@RequestParam(defaultValue = "12") int months) {
        return service.monthly(Math.max(1, Math.min(months, 36)));
    }

    @GetMapping("/distribution")
    public Dto.Distribution distribution(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Range r = range(from, to);
        return service.distribution(r.from(), r.to());
    }

    @GetMapping("/transactions")
    public List<Dto.TxRow> transactions(@RequestParam(defaultValue = "payments") String kind,
                                        @RequestParam(required = false) String status,
                                        @RequestParam(required = false) String settlement,
                                        @RequestParam(required = false) String method,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                        @RequestParam(defaultValue = "false") boolean hasInterest,
                                        @RequestParam(required = false) String scope) {
        if (from != null && to != null && from.isAfter(to))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'from' must be on or before 'to'");
        return service.transactions(kind, status, settlement, method, from, to, hasInterest, scope);
    }
}
