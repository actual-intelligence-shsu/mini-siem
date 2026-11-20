package edu.shsu.minisiem.investigation;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Shared keyword rules for the alert, event, and incident searches. */
public final class SearchKeyword {
    private static final int MAX_LENGTH = 100;

    private SearchKeyword() { }

    /** Returns a substring pattern for LIKE or ILIKE with ESCAPE '!'. */
    // Validate the search term and escape SQL wildcard characters
    public static String containsPattern(String query) {
        if (query == null || query.isBlank()) return null;
        String keyword = query.strip();
        if (keyword.length() > MAX_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Search is limited to " + MAX_LENGTH + " characters");
        }
        if (keyword.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search contains invalid characters");
        }
        // Treat user-entered % and _ as ordinary characters, not search wildcards!
        // The two outside % signs let us find text anywhere in a field!
        return "%" + keyword.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}
