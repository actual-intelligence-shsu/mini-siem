package edu.shsu.minisiem.access;


import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.core.Authentication;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;



@Configuration
@EnableWebSecurity

public class Config{

    @Bean
    // Keep the signed-in user in a server-side session between requests
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    // react can read the CSRF token and send it back when changing data
    public CsrfTokenRepository csrfTokenRepository(){
        return CookieCsrfTokenRepository.withHttpOnlyFalse();
    }


    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository securityContextRepository, CsrfTokenRepository csrfTokenRepository, AccessPolicy accessPolicy) throws Exception{
        http

            .csrf(csrf -> csrf
                .csrfTokenRepository(csrfTokenRepository)
                // JSON API: the unmasked token from GET /session/csrf is sent as a header.
                .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
            )

            .securityContext(context -> context
                .securityContextRepository(securityContextRepository)
                .requireExplicitSave(true)

            )

            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
            )

            .formLogin(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)

            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(
                    new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)
                )
            )


            // rules are checked in order, Admin-only URLs must come before the broader API rule that also allows analysts!
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/api/v1/session/login").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/session/csrf").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/session/me").authenticated()

                .requestMatchers(
                    HttpMethod.POST,
                    "/api/v1/session/logout"
                ).authenticated()

                .requestMatchers("/api/v1/admin/**")
                    .access((authentication, context) -> {
                        Authentication current = authentication.get();

                        boolean allowed = current != null && current.getPrincipal() instanceof UserPrincipal user && accessPolicy.isActiveAdmin(user);

                        return new AuthorizationDecision(allowed);
                    })

                .requestMatchers("/api/v1/**")
                    .access((authentication, context) -> {
                        Authentication current = authentication.get();

                        boolean allowed = current != null && current.getPrincipal() instanceof UserPrincipal user && accessPolicy.isActiveAnalystOrAdmin(user);

                        return new AuthorizationDecision(allowed);
                    })

                .requestMatchers(
                    "/",
                    "/index.html",
                    "/assets/**",
                    "/favicon.ico",
                    "/error").permitAll()

                .anyRequest().denyAll()


            );
        http.addFilterBefore(new RateLimiting(), CsrfFilter.class);

        return http.build();

    }

}
