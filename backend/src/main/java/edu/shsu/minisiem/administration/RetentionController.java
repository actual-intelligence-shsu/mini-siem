package edu.shsu.minisiem.administration;

import edu.shsu.minisiem.access.AccessPolicy;
import edu.shsu.minisiem.access.UserPrincipal;
import edu.shsu.minisiem.administration.service.AuditService;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;
import java.time.OffsetDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Two-step retention: inspect exact counts, then explicitly confirm the purge. */
@RestController
@RequestMapping("/api/v1/admin/retention")
public class RetentionController {
    private final RetentionService retention;
    private final AccessPolicy access;
    private final AuditService audit;
    private final JsonMapper json;

    public RetentionController(RetentionService retention, AccessPolicy access,
                               AuditService audit, JsonMapper json) {
        this.retention = retention;
        this.access = access;
        this.audit = audit;
        this.json = json;
    }

    @GetMapping("/preview")
    public RetentionService.Preview preview(@AuthenticationPrincipal UserPrincipal actor,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime before) {
        access.requireAdmin(actor);
        return retention.preview(before);
    }

    @PostMapping("/purge")
    public RetentionService.PurgeResult purge(@AuthenticationPrincipal UserPrincipal actor,
            @RequestBody RetentionService.PurgeRequest request) {
        access.requireAdmin(actor);
        try {
            return retention.purge(request, actor.userId(), actor.username());
        } catch (RuntimeException problem) {
            // The purge transaction already rolled back; log failure separately.
            // If the DB itself is down, keep the original error for troubleshooting.
            try {
                String target = request == null || request.before() == null
                        ? "UNKNOWN" : request.before().toString();
                audit.logAction(actor.userId(), actor.username(), "RETENTION_PURGE",
                        "EVENT", target, null, "FAILURE",
                        json.writeValueAsString(Map.of("errorType", problem.getClass().getSimpleName())));
            } catch (RuntimeException auditFailure) {
                // DB unavailable; the HTTP request still correctly reports failure.
            }
            throw problem;
        }
    }
}
