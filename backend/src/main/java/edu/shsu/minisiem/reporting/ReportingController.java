package edu.shsu.minisiem.reporting;

import edu.shsu.minisiem.access.AccessPolicy;
import edu.shsu.minisiem.access.UserPrincipal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Dashboard and report data for the frontend's pink graphs n stuff. */
@RestController
public class ReportingController {
    private final ReportingService reports;
    private final AccessPolicy access;

    public ReportingController(ReportingService reports, AccessPolicy access) {
        this.reports = reports;
        this.access = access;
    }

    @GetMapping({"/api/v1/dashboard", "/api/v1/reports/summary"})
    public ReportingService.Summary summary(@AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(defaultValue = "24h") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        access.requireAnalyst(actor);
        return reports.summary(reports.range(period, from, to));
    }

    @GetMapping(value = "/api/v1/reports/export", produces = "text/csv")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(defaultValue = "summary") String type,
            @RequestParam(defaultValue = "24h") String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        access.requireAnalyst(actor);
        var range = reports.range(period, from, to);
        String csv = reports.csv(type, range);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=mini-siem-" + type + ".csv")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
