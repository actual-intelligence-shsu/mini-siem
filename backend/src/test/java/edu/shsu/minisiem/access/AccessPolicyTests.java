package edu.shsu.minisiem.access;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class AccessPolicyTests {
    private final AppUserStorage users = mock(AppUserStorage.class);
    private final AccessPolicy policy = new AccessPolicy(users);

    @Test
    void activeAdminMayUseAdminAndAnalystFeatures() {
        AppUser admin = user("ADMIN", true);
        when(users.findById(1L)).thenReturn(java.util.Optional.of(admin));
        UserPrincipal principal = new UserPrincipal(1L, "admin", "ADMIN", true);
        assertDoesNotThrow(() -> policy.requireAdmin(principal));
        assertDoesNotThrow(() -> policy.requireAnalyst(principal));
        assertTrue(policy.isActiveAdmin(principal));
    }

    @Test
    void analystCannotUseAdminFeatures() {
        AppUser analyst = user("ANALYST", true);
        when(users.findById(1L)).thenReturn(java.util.Optional.of(analyst));
        UserPrincipal principal = new UserPrincipal(1L, "analyst", "ANALYST", true);
        assertDoesNotThrow(() -> policy.requireAnalyst(principal));
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> policy.requireAdmin(principal));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        assertFalse(policy.isActiveAdmin(principal));
    }

    @Test
    void inactiveAccountCannotContinueUsingItsOldSession() {
        AppUser inactiveAdmin = user("ADMIN", false);
        when(users.findById(1L)).thenReturn(java.util.Optional.of(inactiveAdmin));
        UserPrincipal oldSession = new UserPrincipal(1L, "admin", "ADMIN", true);
        assertFalse(policy.isActiveAdmin(oldSession));
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> policy.requireAdmin(oldSession));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test
    void missingSessionIsUnauthorized() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> policy.requireAdmin(null));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
    }

    private static AppUser user(String role, boolean active) {
        AppUser value = mock(AppUser.class);
        when(value.getRole()).thenReturn(role);
        when(value.isActive()).thenReturn(active);
        return value;
    }
}
