package edu.shsu.minisiem.access;

import jakarta.servlet.FilterChain;
import org.springframework.security.core.context.SecurityContextHolder;
import jakarta.servlet.ServletException;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import java.util.ArrayList;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

public class RateLimiting extends OncePerRequestFilter {
    //holds IP's and users.
    private static class IP {
        String key;
        long start;
        int count;

        IP(String key, long start, int count) {
            this.key = key;
            this.start = start;
            this.count = count;
        }

    }

    private final ArrayList<IP> requests = new ArrayList<>();
    public static final long time = 60000;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request){
        String path = request.getRequestURI();

        return !path.startsWith("/api/v1/");
    }


    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,FilterChain chain) throws ServletException, IOException{
        String path = request.getRequestURI();
        String method = request.getMethod();
        int limit = getLimit(path, method);
        long now = System.currentTimeMillis();

        // count requests by address, HTTP method, and path. Signed-in users also have their own counter for that method and path too
        String ipKey = "ip:" + request.getRemoteAddr() + ":" + method + ":" + path;

        if(!checkLimit(ipKey,limit,now,response)) {
            return;
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if(auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof UserPrincipal user) {

            String userKey = "user:" + user.userId() + ":" + method + ":" + path;

            if(!checkLimit(userKey, limit, now, response)){
                return;
            }
        }
        chain.doFilter(request, response);
    }

    // only one thread can change these counters at a time, even when several requests arrive together.
    private synchronized boolean checkLimit(
        String key, int limit, long now, HttpServletResponse response) throws IOException{
        // Keep the in-memory list bounded as old rate-limit windows expire.
        requests.removeIf(entry -> now - entry.start >= time);
        IP ip= null;

        for (IP ip1 : requests) {
            if (ip1.key.equals(key)) {
                ip = ip1;
                break;
            }
        }

        if (ip == null) {
            ip = new IP(key, now, 1);
            requests.add(ip);
        } else {
            ip.count++;
        }


        if (ip.count > limit) {
            // Tell the client how many seconds remain in this counting period
            long remaining = time - (now -ip.start);
            long retry = Math.max(1, (remaining + 999)/1000);

            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retry));
            response.setContentType("application/json");

            response.getWriter().write(
                "{\"error\":\"Too Many Requests\"}"
            );
            return false;


        }
        return true;

    }

    //add limits here
    private int getLimit(String endpoint, String method){
        if(method.equals("POST") && endpoint.equals("/api/v1/session/login")){
            return 20;
        }
        if(method.equals("POST") && endpoint.equals("/api/v1/session/logout")){
            return 20;
        }
           return 45;

    }

}
