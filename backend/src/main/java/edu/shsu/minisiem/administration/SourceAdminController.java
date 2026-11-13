package edu.shsu.minisiem.administration;

import edu.shsu.minisiem.access.AccessPolicy;
import edu.shsu.minisiem.access.UserPrincipal;
import edu.shsu.minisiem.administration.service.AuditService;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/sources")
public class SourceAdminController {
    private final SourceAdminService service;
    private final AccessPolicy access;
    private final AuditService audit;
    private final JsonMapper json;

    public SourceAdminController(SourceAdminService service, AccessPolicy access,
                                 AuditService audit, JsonMapper json) {
        this.service = service;
        this.access = access;
        this.audit = audit;
        this.json = json;
    }

    @GetMapping
    public SourceAdminService.SourceList list(@AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        access.requireAdmin(actor);
        return service.list(page, size);
    }

    @GetMapping("/{id}")
    public SourceAdminService.SourceView get(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id) {
        access.requireAdmin(actor);
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SourceAdminService.SourceView create(@AuthenticationPrincipal UserPrincipal actor,
            @RequestBody SourceAdminService.NewSource input) {
        access.requireAdmin(actor);
        var result = service.create(input);
        audit(actor, "CREATE_SOURCE", result);
        return result;
    }

    @PatchMapping("/{id}")
    public SourceAdminService.SourceView edit(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id,
            @RequestBody SourceAdminService.SourceEdit input) {
        access.requireAdmin(actor);
        var result = service.edit(id, input);
        audit(actor, "UPDATE_SOURCE", result);
        return result;
    }

    private void audit(UserPrincipal actor, String action, SourceAdminService.SourceView changed) {
        String details = json.writeValueAsString(Map.of("name", changed.name(),
                "category", changed.category(), "enabled", changed.enabled()));
        audit.logAction(actor.userId(), actor.username(), action, "SOURCE",
                Long.toString(changed.sourceId()), null, "SUCCESS", details);
    }
}
