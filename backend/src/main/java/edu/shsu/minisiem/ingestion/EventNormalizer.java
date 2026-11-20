package edu.shsu.minisiem.ingestion;

import java.net.InetAddress;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Converts a JSONL row to the shared event fields used by every source. */
@Component
public class EventNormalizer {
    private final JsonMapper json;
    private final List<SourceAdapter> adapters = SourceAdapters.all();

    public EventNormalizer(JsonMapper json) {
        this.json = json;
    }

    public NormalizedEvent normalize(String line, String sourceCategory, long sourceId) {
        JsonNode raw;
        try {
            raw = json.readTree(line);
        } catch (JacksonException exception) {
            throw new InvalidRecordException("Invalid JSON");
        }
        if (raw == null || !raw.isObject()) {
            throw new InvalidRecordException("Each line must contain one JSON object");
        }

        // The selected source tells us which set of required fields to check, differentt log formats can then use the same event fields
        String category = sourceCategory.toUpperCase(Locale.ROOT);
        SourceAdapter adapter = adapters.stream()
                .filter(candidate -> candidate.supports(category))
                .findFirst()
                .orElseThrow(() -> new InvalidRecordException("Unsupported source category: " + category));

        String type = required(raw, 100, "event_type", "eventType", "type", "action");
        String outcome = required(raw, 50, "outcome", "result").toUpperCase(Locale.ROOT);
        // Use the same outcome names even if two vendors use different spellings.
        outcome = switch (outcome) {
            case "SUCCEEDED", "OK" -> "SUCCESS";
            case "FAILED" -> "FAILURE";
            case "DENIED", "BLOCKED" -> "DENY";
            case "ALLOWED" -> "ALLOW";
            default -> outcome;
        };

        String accountKey = optional(raw, 150, "account_key", "accountKey", "username", "user");
        String host = optional(raw, 255, "host", "hostname", "computer");
        String srcIp = ip(optional(raw, 45, "src_ip", "source_ip", "sourceIp"), "src_ip");
        String dstIp = ip(optional(raw, 45, "dst_ip", "destination_ip", "destinationIp"), "dst_ip");
        Integer dstPort = port(raw);
        String domain = optional(raw, 255, "domain", "fqdn", "query_name");
        if (domain != null) {
            domain = domain.toLowerCase(Locale.ROOT);
            if (domain.endsWith(".")) {
                domain = domain.substring(0, domain.length() - 1);
            }
        }
        String baseDomain = optional(raw, 255, "base_domain", "baseDomain");
        if (baseDomain != null) {
            baseDomain = baseDomain.toLowerCase(Locale.ROOT);
        } else if (domain != null) {
            // Sufficient for sample domains like a.example.com; see ingestion guide.
            String[] labels = domain.split("\\.");
            baseDomain = labels.length < 2 ? domain : labels[labels.length - 2] + "." + labels[labels.length - 1];
        }

        String timestampText = optional(raw, 80, "occurred_at", "timestamp", "time", "event_time");
        Instant occurredAt = null;
        if (timestampText != null) {
            try {
                occurredAt = OffsetDateTime.parse(timestampText).toInstant();
            } catch (DateTimeParseException ignored) {
                // Keep the original input in raw_json and mark the time unknown.
            }
        }
        String timeQuality = occurredAt == null ? "UNKNOWN" : "ORIGINAL";
        NormalizedEvent event = new NormalizedEvent(category, type.toUpperCase(Locale.ROOT), outcome,
                occurredAt, timeQuality, accountKey, host, srcIp, dstIp, dstPort,
                domain, baseDomain, json.writeValueAsString(raw), fingerprint(sourceId, raw));
        adapter.validate(event);
        return event;
    }

    public boolean supports(String category) {
        return adapters.stream().anyMatch(adapter -> adapter.supports(category.toUpperCase(Locale.ROOT)));
    }

    private static String required(JsonNode raw, int maxLength, String... keys) {
        String value = optional(raw, maxLength, keys);
        if (value == null) {
            throw new InvalidRecordException("Missing required " + keys[0]);
        }
        return value;
    }

    private static String optional(JsonNode raw, int maxLength, String... keys) {
        for (String key : keys) {
            JsonNode node = raw.get(key);
            if (node == null || node.isNull()) {
                continue;
            }
            if (!node.isTextual()) {
                throw new InvalidRecordException(key + " must be text");
            }
            String value = node.asText().trim();
            if (value.length() > maxLength) {
                throw new InvalidRecordException(key + " is too long (maximum " + maxLength + " characters)");
            }
            if (!value.isEmpty()) {
                return value;
            }
        }
        return null;
    }

    private static Integer port(JsonNode raw) {
        JsonNode node = raw.has("dst_port") ? raw.get("dst_port") : raw.get("destination_port");
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isIntegralNumber() || !node.canConvertToInt()) {
            throw new InvalidRecordException("dst_port must be a whole number");
        }
        int value = node.intValue();
        if (value < 0 || value > 65535) {
            throw new InvalidRecordException("dst_port must be between 0 and 65535");
        }
        return value;
    }

    private static String ip(String value, String field) {
        if (value == null) return null;
        if (value.contains(":")) {
            // The colon identifies an IPv6 literal. Never resolve arbitrary hostnames.
            if (value.contains("%")) throw new InvalidRecordException(field + " must be an IP address");
            try {
                if (InetAddress.getByName(value).getAddress().length == 16) return value;
            } catch (Exception ignored) { }
        } else {
            String[] parts = value.split("\\.", -1);
            if (parts.length == 4) {
                boolean valid = true;
                for (String part : parts) {
                    if (!part.matches("[0-9]{1,3}") || Integer.parseInt(part) > 255) {
                        valid = false;
                        break;
                    }
                }
                if (valid) return value;
            }
        }
        throw new InvalidRecordException(field + " must be an IPv4 or IPv6 address");
    }

    // Make a repeatable identifier for the raw record and its source. the database uses this to avoid saving an identical record twice <3
    private String fingerprint(long sourceId, JsonNode raw) {
        String canonical = json.writeValueAsString(sorted(raw));
        byte[] input = (sourceId + "\n" + canonical).getBytes(StandardCharsets.UTF_8);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    // Sorting object keys makes the same JSON record hash identically even if key order changes.
    private Object sorted(JsonNode node) {
        if (node.isObject()) {
            Map<String, Object> result = new TreeMap<>();
            node.properties().forEach(entry -> result.put(entry.getKey(), sorted(entry.getValue())));
            return result;
        }
        if (node.isArray()) {
            List<Object> result = new ArrayList<>();
            node.forEach(child -> result.add(sorted(child)));
            return result;
        }
        if (node.isNumber()) return node.numberValue();
        if (node.isBoolean()) return node.booleanValue();
        if (node.isNull()) return null;
        return node.asText();
    }
}
