package edu.shsu.minisiem.investigation;

import java.time.OffsetDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Event search and detail for signed-in Analysts and Admins (see access/Config.java). */
@RestController
@RequestMapping("/api/v1/events")
public class EventController {
    private final EventQueryService events;

    public EventController(EventQueryService events) {
        this.events = events;
    }

    @GetMapping
    public EventQueryService.EventPage search(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) Long sourceId,
            @RequestParam(required = false) Long batchId,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String accountKey,
            @RequestParam(required = false) String host,
            @RequestParam(required = false) String sourceIp,
            @RequestParam(required = false) String destinationIp,
            @RequestParam(required = false) String domain,
            @RequestParam(required = false) String timeQuality,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) Long alertId,
            @RequestParam(required = false) String q) {
        return events.search(new EventQueryService.Filters(page, size, from, to, sourceId, batchId,
                category, eventType, outcome, accountKey, host, sourceIp, destinationIp,
                domain, timeQuality, severity, alertId, q));
    }

    // Expose the values available for event filters
    @GetMapping("/filter-options")
    public EventQueryService.FilterOptions filterOptions() {
        return events.filterOptions();
    }

    @GetMapping("/{id}")
    public EventQueryService.EventDetail detail(@PathVariable long id) {
        return events.detail(id);
    }
}
