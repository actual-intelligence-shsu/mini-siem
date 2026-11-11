package edu.shsu.minisiem.access;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

class AuthServiceTests {
    private final AppUserStorage users = mock(AppUserStorage.class);
    private final UserCredentialStorage credentials = mock(UserCredentialStorage.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final AuthService service = new AuthService(users, credentials, passwords);

    @Test
    void validCredentialsReturnTheUserIdentity() {
        AppUser admin = user("alice", "ADMIN", true);
        when(users.findByUsername("alice")).thenReturn(admin);
        UserCredential credential = mock(UserCredential.class);
        when(credential.getHash()).thenReturn("stored-hash");
        when(credentials.findById(7L)).thenReturn(java.util.Optional.of(credential));
        when(passwords.matches("correct", "stored-hash")).thenReturn(true);

        UserPrincipal principal = service.authenticate("alice", "correct");
        assertEquals(7L, principal.userId().longValue());
        assertEquals("alice", principal.getName());
        assertEquals("ADMIN", principal.role());
        assertTrue(principal.active());
    }

    @Test
    void unknownUserAndWrongPasswordAreRejected() {
        assertUnauthorized(() -> service.authenticate("missing", "any-password"));

        AppUser analyst = user("bob", "ANALYST", true);
        when(users.findByUsername("bob")).thenReturn(analyst);
        UserCredential credential = mock(UserCredential.class);
        when(credential.getHash()).thenReturn("stored-hash");
        when(credentials.findById(7L)).thenReturn(java.util.Optional.of(credential));
        when(passwords.matches("wrong", "stored-hash")).thenReturn(false);
        assertUnauthorized(() -> service.authenticate("bob", "wrong"));
    }

    @Test
    void inactiveUserIsRejectedBeforePasswordCheck() {
        AppUser inactive = user("inactive", "ANALYST", false);
        when(users.findByUsername("inactive")).thenReturn(inactive);
        assertUnauthorized(() -> service.authenticate("inactive", "password"));
        verifyNoInteractions(credentials, passwords);
    }

    @Test
    void blankCredentialsAreRejected() {
        assertUnauthorized(() -> service.authenticate("", "password"));
        assertUnauthorized(() -> service.authenticate("alice", ""));
        assertUnauthorized(() -> service.authenticate(null, null));
        verifyNoInteractions(users, credentials, passwords);
    }

    private static AppUser user(String username, String role, boolean active) {
        AppUser user = mock(AppUser.class);
        when(user.getUserId()).thenReturn(7L);
        when(user.getUsername()).thenReturn(username);
        when(user.getRole()).thenReturn(role);
        when(user.isActive()).thenReturn(active);
        return user;
    }

    private static void assertUnauthorized(org.junit.jupiter.api.function.Executable action) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class, action);
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
    }
}
