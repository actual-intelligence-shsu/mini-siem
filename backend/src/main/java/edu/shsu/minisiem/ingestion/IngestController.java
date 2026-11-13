package edu.shsu.minisiem.ingestion;

import java.io.IOException;
import java.util.Map;
import edu.shsu.minisiem.access.UserPrincipal;
import edu.shsu.minisiem.administration.service.AuditService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import tools.jackson.databind.json.JsonMapper;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Upload entry point. The access module must provide an authenticated ADMIN principal. */
@RestController
@RequestMapping("/api/v1/admin")
public class IngestController {
    private final IngestService service;
    private final AuditService auditService;
    private final JsonMapper json;

    public IngestController(IngestService service, AuditService auditService, JsonMapper json) {
        this.service = service;
        this.auditService = auditService;
        this.json = json;
    }

    @PostMapping(value = "/ingest", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public IngestSummary ingest(@RequestParam("sourceId") long sourceId, @RequestParam("file") MultipartFile file,
                                HttpServletRequest request, @AuthenticationPrincipal UserPrincipal user) throws IOException {
        if (request.getUserPrincipal() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to upload events");
        }
        if (!request.isUserInRole("ADMIN")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator role required");
        }
        if (sourceId <= 0 || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a source and a nonempty JSONL file");
        }
        IngestSummary summary = service.ingest(sourceId, request.getUserPrincipal().getName(), file.getInputStream());
        // IngestService's transaction has committed when it returns.
        // Log only after completion so a rolled-back batch does not claim success.
        auditService.logAction(user == null ? null : user.userId(),
                request.getUserPrincipal().getName(), "IMPORT_EVENTS", "IMPORT_BATCH",
                Long.toString(summary.batchId()), null, "SUCCESS",
                json.writeValueAsString(Map.of("sourceId", sourceId, "accepted", summary.accepted(),
                        "rejected", summary.rejected(), "duplicates", summary.duplicates(),
                        "alertsCreated", summary.alerts(), "detectionStatus", summary.detectionStatus())));
        return summary;
    }
}
