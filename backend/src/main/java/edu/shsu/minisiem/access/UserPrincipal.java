package edu.shsu.minisiem.access;

import java.security.Principal;

/** The signed-in user's identity, stored in the HTTP session. */
public record UserPrincipal(Long userId, String username, String role, boolean active)
        implements Principal {

    // Spring Security uses this name for request.getUserPrincipal().getName().
    // Ingestion uses that username to look up the uploading administrator.
    @Override
    public String getName() {
        return username;
    }
}
