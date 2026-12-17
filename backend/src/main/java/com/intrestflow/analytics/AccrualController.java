package com.intrestflow.analytics;

import java.time.LocalDate;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/accruals")
@PreAuthorize("hasRole('ADMIN')")
public class AccrualController {
    private final AccrualService service; private final AnalyticsService analytics;
    public AccrualController(AccrualService service, AnalyticsService analytics) { this.service = service; this.analytics = analytics; }

    /** Backfill / catch-up. Safe to run repeatedly. */
    @PostMapping("/run")
    public Map<String, Object> run() {
        int n = service.accrueThrough(analytics.today());
        return Map.of("rowsCreated", n);
    }
}
