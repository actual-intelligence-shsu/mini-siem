package edu.shsu.minisiem.ingestion;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.ArrayList;
import edu.shsu.minisiem.detection.DetectionEngine;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Imports one bounded JSONL file. Invalid rows are recorded with a readable reason. */
@Service
public class IngestService {
    public static final int MAX_ROWS = 20_000;
    public static final int MAX_LINE_LENGTH = 65_536;

    private final JdbcTemplate jdbc;
    private final EventNormalizer normalizer;
    private final JsonMapper json;
    private final DetectionEngine detectionEngine;

    public IngestService(JdbcTemplate jdbc, EventNormalizer normalizer, JsonMapper json, DetectionEngine detectionEngine) {
        this.jdbc = jdbc;
        this.normalizer = normalizer;
        this.json = json;
        this.detectionEngine = detectionEngine;
    }

    @Transactional(rollbackFor = Exception.class)
    public IngestSummary ingest(long sourceId, String username, InputStream input) throws IOException {
        List<Long> actors = jdbc.query(
                "SELECT user_id FROM app_user WHERE username=? AND role='ADMIN' AND active=true",
                (rs, row) -> rs.getLong(1), username);
        if (actors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "An active administrator account is required");
        }
        List<String> categories = jdbc.query("SELECT category FROM source WHERE source_id=? AND enabled=true",
                (rs, row) -> rs.getString(1), sourceId);
        if (categories.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Source not found or disabled");
        }
        String category = categories.getFirst();
        if (!normalizer.supports(category)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported source category: " + category);
        }

        // Strict UTF-8 decoding catches broken input instead of silently changing it.
        var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, decoder))) {
            String line = reader.readLine();
            // Some Windows editors add a UTF-8 byte-order mark at the start of a file.
            if (line != null && line.startsWith("\uFEFF")) line = line.substring(1);
            if (line == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty");
            }
            long batchId = jdbc.queryForObject(
                    "INSERT INTO import_batch(source_id, uploaded_by, status) VALUES (?,?, 'PROCESSING') RETURNING batch_id",
                    Long.class, sourceId, actors.getFirst());

            int accepted = 0;
            int rejected = 0;
            int duplicates = 0;
            int rowNumber = 0;
            List<IngestSummary.RejectedRow> rejectedRows = new ArrayList<>();
            while (line != null) {
                rowNumber++;
                if (rowNumber > MAX_ROWS) {
                    throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                            "File has too many rows (maximum " + MAX_ROWS + ")");
                }
                try {
                    if (line.length() > MAX_LINE_LENGTH) {
                        throw new InvalidRecordException("Row exceeds " + MAX_LINE_LENGTH + " characters");
                    }
                    if (line.isBlank()) {
                        throw new InvalidRecordException("Empty row");
                    }
                    NormalizedEvent event = normalizer.normalize(line, category, sourceId);
                    if (saveEvent(batchId, sourceId, event) == 1) accepted++;
                    else duplicates++;
                // A bad individual row is saved as a rejection, keep reading so the valid rows in the file can still be imported!
                } catch (InvalidRecordException error) {
                    rejected++;
                    rejectedRows.add(new IngestSummary.RejectedRow(rowNumber, error.getMessage()));
                    jdbc.update("INSERT INTO rejected_record(batch_id, row_number, reason, raw_payload) VALUES (?,?,?,?)",
                            batchId, rowNumber, error.getMessage(),
                            line.length() > 1000 ? line.substring(0, 1000) : line);
                }
                line = reader.readLine();
            }
            // Ingestion and detection share a transaction: an alert never points at
            // a half-written batch. My fourth coffee rn imbues me with power.
            int alerts = detectionEngine.runBatch(batchId);
            String counts = json.writeValueAsString(java.util.Map.of(
                    "accepted", accepted, "rejected", rejected, "duplicates", duplicates,
                    "alerts", alerts, "detection_status", "COMPLETED"));
            jdbc.update("""
                    UPDATE import_batch SET counts=CAST(? AS jsonb), status='COMPLETED',
                           finished_at=CURRENT_TIMESTAMP WHERE batch_id=?
                    """, counts, batchId);
            return new IngestSummary(batchId, accepted, rejected, duplicates, alerts, "COMPLETED", rejectedRows);
        }
    }

    // The insert returns 0 when the source already has this fingerprint and thats counted as a duplicate rather than an accepted event
    private int saveEvent(long batchId, long sourceId, NormalizedEvent event) {
        AccountLink link = lookupAccount(event.accountKey(), event.occurredAt());
        return jdbc.update("""
                INSERT INTO event(batch_id, source_id, account_id, context_revision_id, account_key,
                                  occurred_at, time_quality, category, event_type, outcome, host,
                                  src_ip, dst_ip, dst_port, domain, base_domain, raw_json, fingerprint)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS inet), CAST(? AS inet),
                        ?, ?, ?, CAST(? AS jsonb), ?)
                ON CONFLICT (source_id, fingerprint) DO NOTHING
                """, batchId, sourceId, link.accountId(), link.revisionId(), event.accountKey(),
                event.occurredAt() == null ? null : Timestamp.from(event.occurredAt()), event.timeQuality(),
                event.category(), event.eventType(), event.outcome(), event.host(), event.srcIp(),
                event.dstIp(), event.dstPort(), event.domain(), event.baseDomain(),
                event.rawJson(), event.fingerprint());
    }

    // Link to the account details that were in effect when the event happened
    // If the event time is unknown, use the latest stored revision instead
    //Missing account details do NOT stop the event from being saved
    private AccountLink lookupAccount(String accountKey, Instant occurredAt) {
        if (accountKey == null) return new AccountLink(null, null);
        Timestamp time = occurredAt == null ? null : Timestamp.from(occurredAt);
        List<AccountLink> matches = jdbc.query("""
                SELECT a.account_id,
                       (SELECT r.revision_id FROM account_context_revision r
                        WHERE r.account_id = a.account_id
                          AND (CAST(? AS timestamptz) IS NULL OR r.effective_at <= CAST(? AS timestamptz))
                        ORDER BY r.effective_at DESC, r.revision_no DESC LIMIT 1) AS revision_id
                FROM account a WHERE a.account_key=?
                """, (rs, row) -> new AccountLink(rs.getLong("account_id"),
                        rs.getObject("revision_id") == null ? null : rs.getLong("revision_id")),
                time, time, accountKey);
        return matches.isEmpty() ? new AccountLink(null, null) : matches.getFirst();
    }

    private record AccountLink(Long accountId, Long revisionId) { }
}
