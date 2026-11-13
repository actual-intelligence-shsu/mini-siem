package edu.shsu.minisiem.administration;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** A few shared checks so the admin services hopfeully don't each invent their own rules.
    Also, if I forgot one more semicolon, im going to lose my mind unfortunately :')
*/
final class AdminChecks {
    private AdminChecks() { }

    static String text(String value, String field, int max) {
        if (value == null || value.isBlank()) bad(field + " is required");
        String clean = value.strip();
        if (clean.length() > max || clean.chars().anyMatch(Character::isISOControl)) {
            bad(field + " is too long or contains control characters");
        }
        return clean;
    }

    static String optionalText(String value, String field, int max) {
        return value == null || value.isBlank() ? null : text(value, field, max);
    }

    static int offset(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            bad("Use page >= 0 and size between 1 and 100");
        }
        return page * size;
    }

    static void bad(String message) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    static ResponseStatusException missing(String name) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, name + " not found");
    }
}
