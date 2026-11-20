package edu.shsu.minisiem.detection;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * The eight seeded DET rules, kept separate from SQL and HTTP so each threshold
 * can be tested with ordinary Java values. Matches always include their evidence.
 */
public final class DetectionRules {
    private DetectionRules() { }

    public record Event(long id, long batchId, long sourceId, String category,
                        String type, String outcome, String account, String host,
                        String srcIp, String dstIp, Integer dstPort,
                        String domain, String baseDomain, Instant occurredAt, String timeQuality) {
        public boolean timed() { return occurredAt != null && "ORIGINAL".equals(timeQuality); }
    }

    public record Config(String ruleId, String severity, boolean enabled,
                         Map<String, Object> values, Map<String, Integer> revisions) {
        public int number(String name) {
            Object value = values.get(name);
            if (!(value instanceof Number n) || n.intValue() <= 0) {
                throw new IllegalArgumentException("Missing or invalid positive rule setting: " + ruleId + "/" + name);
            }
            return n.intValue();
        }
        public double ratio(String name) {
            Object value = values.get(name);
            if (!(value instanceof Number n) || n.doubleValue() <= 0) {
                throw new IllegalArgumentException("Missing or invalid rule ratio: " + name);
            }
            return n.doubleValue();
        }
        public Set<Integer> approvedPorts() {
            Object value = values.get("approved_outbound_ports");
            if (!(value instanceof List<?> list)) throw new IllegalArgumentException("Missing approved outbound ports");
            Set<Integer> ports = new HashSet<>();
            for (Object item : list) {
                if (!(item instanceof Number number) || number.intValue() < 0 || number.intValue() > 65535) {
                    throw new IllegalArgumentException("Invalid approved outbound port");
                }
                ports.add(number.intValue());
            }
            return ports;
        }
        public Map<String, Object> snapshot() {
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("settings", values);
            snapshot.put("revisions", revisions);
            return snapshot;
        }
    }

    public record AccountStatus(String status, int revision) { }

    public record Match(String ruleId, String severity, String entityKey, String anchor,
                        String reason, Instant from, Instant to,
                        Map<String, Object> metrics, List<Long> evidence) { }

    private static final Comparator<Event> BY_TIME = Comparator.comparing(Event::occurredAt)
            .thenComparingLong(Event::id);

    // Each rule looks for a different pattern and returns matches with evidence, DetectionEngine handles saving the results to the database.
    public static List<Match> evaluate(Config config, List<Event> events, Map<String, AccountStatus> accountStatuses) {
        if (!config.enabled()) return List.of();
        return switch (config.ruleId()) {
            case "DET-01" -> repeatedFailures(config, events);
            case "DET-02" -> mfaFatigue(config, events);
            case "DET-03" -> inactiveAccounts(config, events, accountStatuses);
            case "DET-04" -> privilegeChanges(config, events);
            case "DET-05" -> externalScan(config, events);
            case "DET-06" -> outboundPort(config, events);
            case "DET-07" -> dnsBurst(config, events);
            case "DET-08" -> volumeTrend(config, events);
            default -> List.of();
        };
    }

    private static boolean authentication(Event e) {
        if (!Set.of("IAM", "WINDOWS", "LINUX").contains(e.category())) return false;
        String t = e.type().toUpperCase(Locale.ROOT);
        return t.contains("LOGIN") || t.contains("LOGON") || t.contains("AUTH")
                || t.contains("SIGN_IN") || t.contains("4624") || t.contains("4625");
    }

    private static List<Match> repeatedFailures(Config config, List<Event> events) {
        return windows(config, events, e -> authentication(e) && "FAILURE".equals(e.outcome())
                        && hasText(e.account()), Event::account,
                config.number("min_failed_logins"), config.number("window_seconds"),
                (key, window) -> match(config, key, window, "Repeated failed authentication for " + key,
                        Map.of("failedLogins", window.size(), "windowSeconds", config.number("window_seconds"))));
    }

    //collect approvals separately so we can check if a burst of denials is followed by an approval for the same account :D
    private static List<Match> mfaFatigue(Config config, List<Event> events) {
        Map<String, List<Event>> approvals = grouped(events, e -> "MFA".equals(e.category())
                        && Set.of("APPROVE", "APPROVED", "ALLOW", "SUCCESS").contains(e.outcome())
                        && hasText(e.account()), Event::account);
        return windows(config, events, e -> "MFA".equals(e.category())
                        && Set.of("DENY", "DENIED", "REJECTED", "FAILURE").contains(e.outcome())
                        && hasText(e.account()), Event::account,
                config.number("min_denials"), config.number("window_seconds"),
                (key, denials) -> {
                    Instant lastDenial = denials.getLast().occurredAt();
                    Instant maxApproval = lastDenial.plusSeconds(config.number("approval_lookahead_seconds"));
                    List<Event> proof = new ArrayList<>(denials);
                    Event approval = approvals.getOrDefault(key, List.of()).stream()
                            .filter(e -> !e.occurredAt().isBefore(lastDenial) && !e.occurredAt().isAfter(maxApproval))
                            .findFirst().orElse(null);
                    if (approval != null) proof.add(approval);
                    String severity = approval == null ? config.severity() : "HIGH";
                    Map<String, Object> metrics = new LinkedHashMap<>();
                    metrics.put("denials", denials.size());
                    metrics.put("approvalAfterBurst", approval != null);
                    metrics.put("windowSeconds", config.number("window_seconds"));
                    metrics.put("approvalLookaheadSeconds", config.number("approval_lookahead_seconds"));
                    return match(config.ruleId(), severity, key, proof,
                            "MFA denial burst" + (approval == null ? "" : " followed by approval") + " for " + key,
                            metrics);
                });
    }

    private static List<Match> inactiveAccounts(Config config, List<Event> events, Map<String, AccountStatus> statuses) {
        List<Match> result = new ArrayList<>();
        for (Event e : events) {
            if (!authentication(e) || !hasText(e.account())) continue;
            AccountStatus context = statuses.get(e.account());
            if (context == null) continue;
            String status = context.status();
            if (!"TERMINATED".equals(status) && !"INACTIVE".equals(status)) continue;
            boolean success = "SUCCESS".equals(e.outcome());
            result.add(match(config.ruleId(), success ? "CRITICAL" : "HIGH", e.account(), List.of(e),
                    "Authentication " + e.outcome() + " for " + status.toLowerCase(Locale.ROOT)
                            + " account " + e.account(), Map.of("accountStatus", status, "contextRevision", context.revision(), "success", success)));
        }
        return result;
    }

    private static List<Match> privilegeChanges(Config config, List<Event> events) {
        Set<String> types = Set.of("PRIVILEGE_ESCALATION", "PRIVILEGED_GROUP_CHANGE",
                "GROUP_MEMBERSHIP_CHANGE", "PRIVILEGED_GROUP_MEMBERSHIP_CHANGE", "ROLE_GRANTED",
                "USER_ADDED_TO_ADMIN_GROUP", "4672", "4728", "4732", "4756");
        List<Match> result = new ArrayList<>();
        for (Event e : events) {
            if (!types.contains(e.type().toUpperCase(Locale.ROOT))) continue;
            String entity = hasText(e.account()) ? e.account() : (hasText(e.host()) ? e.host() : "event:" + e.id());
            result.add(match(config.ruleId(), config.severity(), entity, List.of(e),
                    "Privileged access changed (" + e.type() + ")", Map.of("eventType", e.type())));
        }
        return result;
    }

    private static List<Match> externalScan(Config config, List<Event> events) {
        return distinctWindows(config, events,
                e -> network(e) && e.timed() && hasText(e.srcIp()) && hasText(e.dstIp())
                        && !internal(e.srcIp()) && internal(e.dstIp())
                        && "DENY".equals(e.outcome()) && e.dstPort() != null,
                e -> e.srcIp() + " -> " + e.dstIp(), Event::dstPort,
                config.number("min_denials"), config.number("min_distinct_ports"), config.number("window_seconds"),
                (key, group) -> {
                    long ports = group.stream().map(Event::dstPort).distinct().count();
                    if (ports < config.number("min_distinct_ports")) return null;
                    return match(config, key, group, "External source scanning protected host: " + key,
                            Map.of("denials", group.size(), "distinctPorts", ports,
                                    "windowSeconds", config.number("window_seconds")));
                });
    }

    private static List<Match> outboundPort(Config config, List<Event> events) {
        Set<Integer> approved = config.approvedPorts();
        List<Match> result = new ArrayList<>();
        for (Event e : events) {
            if (!network(e) || !hasText(e.srcIp()) || !hasText(e.dstIp()) || e.dstPort() == null
                    || !internal(e.srcIp()) || internal(e.dstIp()) || approved.contains(e.dstPort())
                    || !Set.of("ALLOW", "SUCCESS").contains(e.outcome())) continue;
            result.add(match(config.ruleId(), config.severity(), e.srcIp(), List.of(e),
                    "Outbound connection to unapproved destination port " + e.dstPort(),
                    Map.of("destinationPort", e.dstPort(), "sourceIp", e.srcIp(), "destinationIp", e.dstIp())));
        }
        return result;
    }

    private static List<Match> dnsBurst(Config config, List<Event> events) {
        return distinctWindows(config, events,
                e -> "DNS".equals(e.category()) && e.timed() && hasText(e.srcIp())
                        && hasText(e.baseDomain()) && hasText(e.domain())
                        && !e.domain().equals(e.baseDomain())
                        && e.domain().endsWith("." + e.baseDomain()),
                e -> e.srcIp() + " @ " + e.baseDomain(), Event::domain,
                config.number("min_distinct_subdomains"), config.number("min_distinct_subdomains"),
                config.number("window_seconds"),
                (key, group) -> {
                    long distinct = group.stream().map(Event::domain).distinct().count();
                    if (distinct < config.number("min_distinct_subdomains")) return null;
                    return match(config, key, group, "Distinct DNS subdomain burst for " + key,
                            Map.of("distinctSubdomains", distinct, "windowSeconds", config.number("window_seconds"),
                                    "examples", group.stream().map(Event::domain).distinct().limit(5).toList()));
                });
    }

    private static List<Match> volumeTrend(Config config, List<Event> events) {
        int seconds = config.number("bucket_seconds");
        int periods = config.number("baseline_periods");
        int minCount = config.number("minimum_current_count");
        double ratio = config.ratio("minimum_ratio");
        Map<String, Map<Long, List<Event>>> groups = new HashMap<>();
        for (Event e : events) {
            if (!e.timed()) continue;
            String entity = e.category() + "/source:" + e.sourceId();
            long bucket = Math.floorDiv(e.occurredAt().getEpochSecond(), seconds) * seconds;
            groups.computeIfAbsent(entity, ignored -> new HashMap<>())
                    .computeIfAbsent(bucket, ignored -> new ArrayList<>()).add(e);
        }
        List<Match> result = new ArrayList<>();
        for (var group : groups.entrySet()) {
            for (var bucketEntry : group.getValue().entrySet()) {
                long start = bucketEntry.getKey();
                List<Event> current = bucketEntry.getValue();
                if (current.size() < minCount) continue;
                long total = 0;
                boolean allPeriodsPresent = true;
                for (int i = 1; i <= periods; i++) {
                    List<Event> previous = group.getValue().get(start - (long) i * seconds);
                    if (previous == null || previous.isEmpty()) { allPeriodsPresent = false; break; }
                    total += previous.size();
                }
                // Fixed a bug here where absent history could be treated as a zero baseline,
                // turning an entirely new source into a fake trend anomaly. bark bark.
                if (!allPeriodsPresent) continue;
                double average = (double) total / periods;
                if (average <= 0 || current.size() < ratio * average) continue;
                current.sort(BY_TIME);
                result.add(new Match(config.ruleId(), config.severity(), group.getKey(),
                        "bucket:" + start, "Event volume exceeds the previous " + periods + " periods",
                        Instant.ofEpochSecond(start), Instant.ofEpochSecond(start + seconds),
                        Map.of("currentCount", current.size(), "baselineAverage", average,
                                "baselinePeriods", periods, "bucketSeconds", seconds, "ratio", ratio),
                        current.stream().map(Event::id).toList()));
            }
        }
        return result;
    }

    private interface WindowMatch { Match create(String key, List<Event> events); }

    // Walk through each time-sorted group with two positions, the window grows until it reaches the time limit, then we check if enough events fit inside. aaaand my cat just threw up, great :(
    private static List<Match> windows(Config config, List<Event> events, Predicate<Event> eligible,
                                       Function<Event, String> keyer, int minimum, int windowSeconds,
                                       WindowMatch factory) {
        Map<String, List<Event>> groups = grouped(events, eligible, keyer);
        List<Match> matches = new ArrayList<>();
        for (var entry : groups.entrySet()) {
            List<Event> sequence = entry.getValue();
            int i = 0;
            int end = 0; // The right boundary only moves forward: linear window scanning.
            while (i < sequence.size()) {
                if (end < i) end = i;
                Instant limit = sequence.get(i).occurredAt().plusSeconds(windowSeconds);
                while (end < sequence.size() && !sequence.get(end).occurredAt().isAfter(limit)) end++;
                if (end - i >= minimum) {
                    Match match = factory.create(entry.getKey(), sequence.subList(i, end));
                    if (match != null) {
                        matches.add(match);
                        // Avoid one new alert per extra event in the same burst.
                        i = end;
                        continue;
                    }
                }
                i++;
            }
        }
        return matches;
    }

    /** Moving distinct counts prevent quadratic work on 10,000 identical DNS lookups. */
    private static <K> List<Match> distinctWindows(Config config, List<Event> events,
            Predicate<Event> eligible, Function<Event, String> keyer,
            Function<Event, K> distinctKey, int minimum, int distinctMinimum,
            int windowSeconds, WindowMatch factory) {
        Map<String, List<Event>> groups = grouped(events, eligible, keyer);
        List<Match> matches = new ArrayList<>();
        for (var entry : groups.entrySet()) {
            List<Event> sequence = entry.getValue();
            Map<K, Integer> counts = new HashMap<>();
            int i = 0, end = 0;
            while (i < sequence.size()) {
                Instant limit = sequence.get(i).occurredAt().plusSeconds(windowSeconds);
                while (end < sequence.size() && !sequence.get(end).occurredAt().isAfter(limit)) {
                    counts.merge(distinctKey.apply(sequence.get(end)), 1, Integer::sum);
                    end++;
                }
                if (end - i >= minimum && counts.size() >= distinctMinimum) {
                    Match match = factory.create(entry.getKey(), sequence.subList(i, end));
                    if (match != null) {
                        matches.add(match);
                        // A later burst starts after the previous alert's evidence window.
                        i = end;
                        counts.clear();
                        continue;
                    }
                }
                // Remove the oldest event from the window. Only remove its value from the map when no other event in the window has that value.
                K leaving = distinctKey.apply(sequence.get(i));
                int left = counts.get(leaving) - 1;
                if (left == 0) counts.remove(leaving);
                else counts.put(leaving, left);
                i++;
            }
        }
        return matches;
    }

    private static Map<String, List<Event>> grouped(List<Event> events, Predicate<Event> predicate,
                                                     Function<Event, String> keyer) {
        return events.stream().filter(Event::timed).filter(predicate)
                .collect(Collectors.groupingBy(keyer, Collectors.collectingAndThen(Collectors.toList(), group -> {
                    group.sort(BY_TIME);
                    return group;
                })));
    }

    private static Match match(Config config, String entity, List<Event> evidence, String reason,
                               Map<String, Object> metrics) {
        return match(config.ruleId(), config.severity(), entity, evidence, reason, metrics);
    }

    private static Match match(String ruleId, String severity, String entity, List<Event> evidence,
                               String reason, Map<String, Object> metrics) {
        // Single-event alerts anchor on the one event; time-window alerts anchor on
        // the first event, so repeated evaluation doesn't keep opening new cases.
        Event first = evidence.getFirst();
        Instant from = evidence.stream().map(Event::occurredAt).filter(java.util.Objects::nonNull)
                .min(Instant::compareTo).orElse(null);
        Instant to = evidence.stream().map(Event::occurredAt).filter(java.util.Objects::nonNull)
                .max(Instant::compareTo).orElse(null);
        return new Match(ruleId, severity, entity, "event:" + first.id(), reason, from, to,
                metrics, evidence.stream().map(Event::id).toList());
    }

    private static boolean network(Event e) {
        return Set.of("FIREWALL", "NETWORK", "WEB_GATEWAY").contains(e.category());
    }
    private static boolean hasText(String v) { return v != null && !v.isBlank(); }

    private static boolean internal(String ip) {
        if (ip == null) return false;
        try {
            // All values here were already validated as numeric literals by ingestion.
            InetAddress address = InetAddress.getByName(ip);
            byte[] bytes = address.getAddress();
            if (bytes.length == 4) {
                int a = bytes[0] & 255, b = bytes[1] & 255;
                return a == 10 || a == 127 || a == 192 && b == 168
                        || a == 172 && b >= 16 && b <= 31 || a == 169 && b == 254;
            }
            if (address instanceof Inet6Address) {
                return (bytes[0] & 0xfe) == 0xfc || address.isLoopbackAddress()
                        || address.isLinkLocalAddress();
            }
        } catch (Exception invalid) {
            return false;
        }
        return false;
    }
}
