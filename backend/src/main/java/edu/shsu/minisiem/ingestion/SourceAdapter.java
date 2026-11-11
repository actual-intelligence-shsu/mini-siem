package edu.shsu.minisiem.ingestion;

/** A source-specific check on an otherwise normalized event. */
public interface SourceAdapter {
    boolean supports(String sourceCategory);
    void validate(NormalizedEvent event);
}
