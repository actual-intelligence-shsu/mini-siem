package edu.shsu.minisiem.administration;

import edu.shsu.minisiem.access.AccessPolicy;
import edu.shsu.minisiem.access.UserPrincipal;
import edu.shsu.minisiem.administration.service.AuditService;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/admin/context")
public class ContextController {
    private final ContextService service;
    private final AccessPolicy access;
    private final AuditService audit;
    private final JsonMapper json;

    public ContextController(ContextService service, AccessPolicy access,
                             AuditService audit, JsonMapper json) {
        this.service = service;
        this.access = access;
        this.audit = audit;
        this.json = json;
    }

    @GetMapping
    public ContextService.ContextList list(@AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        access.requireAdmin(actor);
        return service.list(page, size);
    }

    @GetMapping("/{id}")
    public ContextService.ContextView get(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id) {
        access.requireAdmin(actor);
        return service.get(id);
    }

    @GetMapping("/{id}/revisions")
    public List<ContextService.RevisionView> history(@AuthenticationPrincipal UserPrincipal actor,
            @PathVariable long id) {
        access.requireAdmin(actor);
        return service.history(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ContextService.ContextView create(@AuthenticationPrincipal UserPrincipal actor,
            @RequestBody ContextService.ContextInput input) {
        access.requireAdmin(actor);
        var saved = service.create(input);
        audit(actor, "CREATE_ACCOUNT_CONTEXT", Long.toString(saved.accountId()),
                json.writeValueAsString(Map.of("status", saved.status(),
                        "revisionNo", saved.revisionNo(), "rowVersion", saved.rowVersion())));
        return saved;
    }

    @PatchMapping("/{id}")
    public ContextService.ContextView edit(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id,
            @RequestBody ContextService.ContextEdit input) {
        access.requireAdmin(actor);
        var saved = service.edit(id, input);
        audit(actor, "UPDATE_ACCOUNT_CONTEXT", Long.toString(id),
                json.writeValueAsString(Map.of("status", saved.status(),
                        "revisionNo", saved.revisionNo(), "rowVersion", saved.rowVersion())));
        return saved;
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ContextService.ImportResult importCsv(@AuthenticationPrincipal UserPrincipal actor,
            @RequestParam("file") MultipartFile file) throws IOException {
        access.requireAdmin(actor);
        if (file.isEmpty() || file.getSize() > 2_000_000) {
            AdminChecks.bad("Choose a nonempty UTF-8 CSV file smaller than 2 MB");
        }
        var result = service.importCsv(file.getInputStream());
        String counts = json.writeValueAsString(Map.of(
                "added", result.added(), "updated", result.updated(),
                "unchanged", result.unchanged(), "rejected", result.rejected()));
        audit(actor, "IMPORT_ACCOUNT_CONTEXT", "CSV", counts);
        return result;
    }

    private void audit(UserPrincipal actor, String action, String target, String details) {
        audit.logAction(actor.userId(), actor.username(), action, "ACCOUNT_CONTEXT", target,
                null, "SUCCESS", details);
    }
}
