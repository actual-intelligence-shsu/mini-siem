package edu.shsu.minisiem.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;


import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.security.web.csrf.CsrfLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;


import java.util.List;

@Service
public class SessionService{

    private final SecurityContextRepository securityContextRepository;
    private final CsrfTokenRepository csrfTokenRepository;

    public SessionService(SecurityContextRepository securityContextRepository, CsrfTokenRepository csrfTokenRepository) {

        this.securityContextRepository = securityContextRepository;
        this.csrfTokenRepository = csrfTokenRepository;

    }

    public void createSession(UserPrincipal user, HttpServletRequest request, HttpServletResponse response){

        if(user == null || !user.active()) {
            throw new IllegalArgumentException("Invalid user");
        }

        String authority;

        if(user.role().equals("ADMIN")){
            authority = "ROLE_ADMIN";
        }else if(user.role().equals("ANALYST")){
            authority = "ROLE_ANALYST";
        }else{
            throw new IllegalArgumentException("Invalid role");
        }


        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
            user,
            null,
            List.of(new SimpleGrantedAuthority(authority))
        );


        // we change the session ID after login so an old ID cannot be reused to take over the new signed-in session
        request.getSession(true);
        request.changeSessionId();


        new CsrfAuthenticationStrategy(csrfTokenRepository)
            .onAuthentication(authentication, request, response);

        SecurityContext context = SecurityContextHolder.createEmptyContext();

        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);


        // Save the auth explicitly so later requests stay signed in
        securityContextRepository.saveContext(context, request, response);

        refreshCsrfToken(request, response);
    }

    public void invalidateSession(HttpServletRequest request, HttpServletResponse response){

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        new CsrfLogoutHandler(csrfTokenRepository)
            .logout(request, response, authentication);

        SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

        logoutHandler.setSecurityContextRepository(securityContextRepository);

        logoutHandler.logout(request, response, authentication);

        new CookieClearingLogoutHandler("JSESSIONID")
            .logout(request,response,authentication);
        refreshCsrfToken(request,response);
    }
    // give the browser a fresh CSRF token after login or logout.
    private void refreshCsrfToken(HttpServletRequest request, HttpServletResponse response){

        CsrfToken token = csrfTokenRepository.generateToken(request);

        csrfTokenRepository.saveToken(token, request, response);

    }

}
