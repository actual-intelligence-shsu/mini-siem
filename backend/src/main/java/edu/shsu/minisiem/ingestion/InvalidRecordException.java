package edu.shsu.minisiem.ingestion;

/** A readable reason to reject one input row. */
public class InvalidRecordException extends RuntimeException {
    public InvalidRecordException(String message) {
        super(message);
    }
}
