package edu.shsu.minisiem.ingestion;

import java.util.List;

/** Counts and readable row errors from one uploaded JSONL file. */
public record IngestSummary(long batchId, int accepted, int rejected, int duplicates,
                            int alerts, String detectionStatus, List<RejectedRow> rejectedRows) {
    public record RejectedRow(int rowNumber, String reason) { }
}
