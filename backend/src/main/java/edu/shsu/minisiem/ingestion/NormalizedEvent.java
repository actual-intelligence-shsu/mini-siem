package edu.shsu.minisiem.ingestion;

import java.time.Instant;

/** Values stored in the event table after validation and normalization. */
public record NormalizedEvent(
        String category,
        String eventType,
        String outcome,
        Instant occurredAt,
        String timeQuality,
        String accountKey,
        String host,
        String srcIp,
        String dstIp,
        Integer dstPort,
        String domain,
        String baseDomain,
        String rawJson,
        String fingerprint) {
}
