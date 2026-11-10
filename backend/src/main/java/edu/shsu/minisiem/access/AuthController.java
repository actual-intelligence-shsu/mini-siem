package edu.shsu.minisiem.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;


@RestController
@RequestMapping("/api/v1/session")
public class AuthController{

    private final AuthService authService;
    private final SessionService sessionService;
    private final AccessPolicy accessPolicy;

    public AuthController(AuthService authService, SessionService sessionService, AccessPolicy accessPolicy){

        this.authService = authService;
        this.sessionService = sessionService;
        this.accessPolicy = accessPolicy;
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


        UserPrincipal user = authService.authenticate(username, password);

        sessionService.createSession(user, request, response);

        return ResponseEntity.ok(
            new LoginResponse(
                user.userId(),
                user.username(),
                user.role()
            )
        );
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

        return ResponseEntity.noContent().build();
    }

    public record LoginRequest(String username, String password) {}

    public record LoginResponse(Long userId, String username, String role) {}



}
