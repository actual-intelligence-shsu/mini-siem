package edu.shsu.minisiem.access;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitingTests {
    @Test
    void twentyFirstLoginAttemptFromSameAddressIsRateLimited() throws Exception {
        RateLimiting filter = new RateLimiting();
        for (int attempt = 1; attempt <= 21; attempt++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/session/login");
            request.setRemoteAddr("192.0.2.45");
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            if (attempt <= 20) {
                assertEquals(200, response.getStatus());
            } else {
                assertEquals(429, response.getStatus());
                assertNotNull(response.getHeader("Retry-After"));
            }
        }
    }
}
