package edu.shsu.minisiem.investigation;

import edu.shsu.minisiem.access.AccessPolicy;
import edu.shsu.minisiem.access.UserPrincipal;
import edu.shsu.minisiem.administration.service.AuditService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

/** Analyst case-management endpoints. Authentication and CSRF reuse Hudson's setup. */
@RestController
@RequestMapping("/api/v1/incidents")
public class IncidentController {
    private final IncidentService incidents;
    private final AccessPolicy access;
    private final AuditService audit;
    private final JsonMapper json;

    public IncidentController(IncidentService incidents, AccessPolicy access,
                              AuditService audit, JsonMapper json) {
        this.incidents = incidents;
        this.access = access;
        this.audit = audit;
        this.json = json;
    }

    // List incidents with structured filters and an optional search term
    @GetMapping
    public IncidentService.Page list(@AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) Long ownerId,
            @RequestParam(required = false) String q) {
        access.requireAnalyst(actor);
        return incidents.list(page, size, status, severity, ownerId, q);
    }

    @GetMapping("/assignees")
    public List<IncidentService.Assignee> assignees(@AuthenticationPrincipal UserPrincipal actor) {
        access.requireAnalyst(actor);
        return incidents.assignees();
    }

    @GetMapping("/{id}")
    public IncidentService.Detail get(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id) {
        access.requireAnalyst(actor);
        return incidents.get(id);
    }

    // Create and audit an incident submitted by an analyst or admin.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IncidentService.Detail create(@AuthenticationPrincipal UserPrincipal actor,
                                         @RequestBody IncidentService.Create input) {
        access.requireAnalyst(actor);
        var saved = incidents.create(input, actor.userId());
        log(actor, "CREATE_INCIDENT", saved.incident().incidentId(),
                Map.of("status", saved.incident().status(), "alertCount", saved.alerts().size(),
                        "noteCount", saved.notes().size()));
        return saved;
    }

    @PatchMapping("/{id}")
    public IncidentService.Detail edit(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id,
                                       @RequestBody IncidentService.Edit input) {
        access.requireAnalyst(actor);
        var saved = incidents.edit(id, input);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("status", saved.incident().status());
        details.put("severity", saved.incident().severity());
        details.put("rowVersion", saved.incident().rowVersion());
        log(actor, "UPDATE_INCIDENT", id, details);
        if (input.status() != null) {
            log(actor, "INCIDENT_STATUS_CHANGE", id, Map.of("status", saved.incident().status()));
        }
        if (input.alertIds() != null) {
            log(actor, "LINK_INCIDENT_ALERTS", id, Map.of("alertCount", saved.alerts().size()));
        }
        return saved;
    }

    @PostMapping("/{id}/alerts")
    public IncidentService.Detail link(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id,
                                       @RequestBody IncidentService.LinkAlerts input) {
        access.requireAnalyst(actor);
        var saved = incidents.linkAlerts(id, input);
        log(actor, "LINK_INCIDENT_ALERTS", id, Map.of("alertCount", saved.alerts().size()));
        return saved;
    }

    @PostMapping("/{id}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    public IncidentService.Detail note(@AuthenticationPrincipal UserPrincipal actor, @PathVariable long id,
                                       @RequestBody IncidentService.NewNote input) {
        access.requireAnalyst(actor);
        var saved = incidents.addNote(id, input, actor.userId());
        // No note text in audit JSON: the permanent note itself holds the content.
        log(actor, "ADD_INCIDENT_NOTE", id, Map.of("noteCount", saved.notes().size()));
        return saved;
    }

    private void log(UserPrincipal actor, String action, long id, Map<String, ?> details) {
        audit.logAction(actor.userId(), actor.username(), action, "INCIDENT", Long.toString(id),
                null, "SUCCESS", json.writeValueAsString(details));
    }
}
