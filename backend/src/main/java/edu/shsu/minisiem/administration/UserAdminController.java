package edu.shsu.minisiem.administration;

import edu.shsu.minisiem.access.AccessPolicy;
import edu.shsu.minisiem.access.UserPrincipal;
import edu.shsu.minisiem.administration.service.AuditService;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** /api/v1/admin/** also has a security-filter role check. */
@RestController
@RequestMapping("/api/v1/admin/users")
public class UserAdminController {
    private final UserAdminService service;
    private final AccessPolicy access;
    private final AuditService audit;
    private final JsonMapper json;

    public UserAdminController(UserAdminService service, AccessPolicy access,
                               AuditService audit, JsonMapper json) {
        this.service = service;
        this.access = access;
        this.audit = audit;
        this.json = json;
    }

    @GetMapping
    public UserAdminService.UserList list(@AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        access.requireAdmin(actor);
        return service.list(page, size);
    }

    @GetMapping("/{id}")
    public UserAdminService.UserView get(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id) {
        access.requireAdmin(actor);
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserAdminService.UserView create(@AuthenticationPrincipal UserPrincipal actor,
            @RequestBody UserAdminService.NewUser input) {
        access.requireAdmin(actor);
        var saved = service.create(input);
        audit(actor, "CREATE_USER", saved, true);
        return saved;
    }

    @PatchMapping("/{id}")
    public UserAdminService.UserView edit(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id,
            @RequestBody UserAdminService.UserEdit input) {
        access.requireAdmin(actor);
        var saved = service.edit(id, input, actor.userId());
        audit(actor, "UPDATE_USER", saved, input.password() != null);
        return saved;
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id,
            @RequestParam int expectedVersion) {
        access.requireAdmin(actor);
        var deleted = service.delete(id, expectedVersion, actor.userId());
        audit(actor, "DELETE_USER", deleted, false);
    }

    private void audit(UserPrincipal actor, String action, UserAdminService.UserView changed,
                       boolean passwordChanged) {
        // Fixed a bug here where an audit entry could accidentally expose a new
        // password if we logged the original request. Only safe summary fields go in!
        String details = json.writeValueAsString(Map.of(
                "role", changed.role(), "active", changed.active(),
                "rowVersion", changed.rowVersion(), "passwordChanged", passwordChanged));
        audit.logAction(actor.userId(), actor.username(), action, "APP_USER",
                Long.toString(changed.userId()), null, "SUCCESS", details);
    }
}
