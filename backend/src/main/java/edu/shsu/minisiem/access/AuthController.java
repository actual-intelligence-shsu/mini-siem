package edu.shsu.minisiem.access;

import edu.shsu.minisiem.administration.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;

import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;


@RestController
@RequestMapping("/api/v1/session")
public class AuthController{

    private final AuthService authService;
    private final SessionService sessionService;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    public AuthController(AuthService authService, SessionService sessionService, AccessPolicy accessPolicy, AuditService auditService){

        this.authService = authService;
        this.sessionService = sessionService;
        this.accessPolicy = accessPolicy;
        this.auditService = auditService;
    }



    // Call this before login and again after login to get a current CSRF token.
    // The browser must send it as the X-XSRF-TOKEN header on POST requests.
    @GetMapping("/csrf")
    public CsrfResponse csrf(HttpServletRequest request) {
        CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (token == null) {
            throw new IllegalStateException("CSRF protection is unavailable");
        }
        return new CsrfResponse(token.getHeaderName(), token.getToken());
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
        @RequestBody(required = false) LoginRequest loginRequest,
        HttpServletRequest request,
        HttpServletResponse response) {

        String username = null;
        String password = null;

        if (loginRequest != null) {
            username = loginRequest.username();
            password = loginRequest.password();
        }


        UserPrincipal user;
        try {
            user = authService.authenticate(username, password);
        } catch (ResponseStatusException rejected) {
            // No password, credential hash, or session cookie goes in the audit trail.
            // An unknown/bad username has no trusted user ID to reference.
            auditService.logAction(null, username, "LOGIN", "SESSION", "login", null, "FAILURE", null);
            throw rejected;
        }

        sessionService.createSession(user, request, response);
        auditService.logAction(user.userId(), user.username(), "LOGIN", "SESSION", "login", null, "SUCCESS", null);

        return ResponseEntity.ok(
            new LoginResponse(
                user.userId(),
                user.username(),
                user.role()
            )
        );
    }


    // Lets React recover the current user after refreshing the page.
    @GetMapping("/me")
    public LoginResponse me(@AuthenticationPrincipal UserPrincipal user) {
        AppUser currentUser = accessPolicy.currentUser(user);
        return new LoginResponse(currentUser.getUserId(), currentUser.getUsername(), currentUser.getRole());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
        @AuthenticationPrincipal UserPrincipal user,
        HttpServletRequest request,
        HttpServletResponse response) {


        accessPolicy.requireSession(user);

        sessionService.invalidateSession(
            request,
            response
        );
        auditService.logAction(user.userId(), user.username(), "LOGOUT", "SESSION", "logout", null, "SUCCESS", null);

        return ResponseEntity.noContent().build();
    }

    public record CsrfResponse(String headerName, String token) {}

    public record LoginRequest(String username, String password) {}

    public record LoginResponse(Long userId, String username, String role) {}



}
