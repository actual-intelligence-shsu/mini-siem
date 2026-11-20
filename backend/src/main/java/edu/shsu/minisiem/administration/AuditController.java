package edu.shsu.minisiem.administration;

import edu.shsu.minisiem.administration.model.AuditEntry;
import edu.shsu.minisiem.administration.repository.AuditRepository;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import jakarta.persistence.criteria.Predicate;

/** Read-only administrative audit history; /api/v1/admin/** is ADMIN-gated in Config. */
@RestController
@RequestMapping("/api/v1/admin/audit")
public class AuditController {
    private final AuditRepository repository;

    public AuditController(AuditRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public Page<AuditView> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        if (page < 0 || size < 1 || size > 100 || (from != null && to != null && from.isAfter(to))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid audit filters or pagination");
        }
        Specification<AuditEntry> matches = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (actor != null && !actor.isBlank())
                predicates.add(builder.equal(root.get("actorNameAtTime"), actor));
            if (action != null && !action.isBlank())
                predicates.add(builder.equal(root.get("action"), action));
            if (targetId != null && !targetId.isBlank())
                predicates.add(builder.equal(root.get("targetId"), targetId));
            if (targetType != null && !targetType.isBlank())
                predicates.add(builder.equal(root.get("targetType"), targetType));
            // Match the audit keyword across multiple fields
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.strip().toLowerCase(Locale.ROOT)
                        .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("actorNameAtTime")), pattern, '!'),
                        builder.like(builder.lower(root.get("action")), pattern, '!'),
                        builder.like(builder.lower(root.get("targetId")), pattern, '!'),
                        builder.like(builder.lower(root.get("targetType")), pattern, '!'),
                        builder.like(builder.lower(root.get("outcome")), pattern, '!')));
            }
            if (from != null)
                predicates.add(builder.greaterThanOrEqualTo(root.get("occurredAt"), from));
            if (to != null)
                predicates.add(builder.lessThanOrEqualTo(root.get("occurredAt"), to));
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        return repository.findAll(matches,
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("auditId"))))
                .map(AuditView::from);
    }

    public record AuditView(Long auditId, Long actorUserId, String actorNameAtTime,
                            String action, String targetType, String targetId,
                            OffsetDateTime occurredAt, String outcome, String detailsJson) {
        static AuditView from(AuditEntry e) {
            return new AuditView(e.getAuditId(), e.getActorUserId(), e.getActorNameAtTime(),
                    e.getAction(), e.getTargetType(), e.getTargetId(),
                    e.getOccurredAt(), e.getOutcome(), e.getDetailsJson());
        }
    }
}
