package com.clinic.cms.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Throttles credential-guessing and token-refresh traffic per client IP, before any password is hashed.
 * Uses the TCP peer address. Behind a reverse proxy, configure the proxy to pass the real client
 * address through the servlet container (never trust a raw X-Forwarded-For header here).
 */
public class AuthRateLimitFilter extends OncePerRequestFilter {

    static final String LOGIN_PATH = "/api/v1/auth/login";
    static final String REFRESH_PATH = "/api/v1/auth/refresh";

    private final RateLimiter loginLimiter;
    private final RateLimiter refreshLimiter;

    public AuthRateLimitFilter(AuthProperties props) {
        this.loginLimiter = new RateLimiter(props.loginRatePerMinute());
        this.refreshLimiter = new RateLimiter(props.refreshRatePerMinute());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        return !LOGIN_PATH.equals(path) && !REFRESH_PATH.equals(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean login = LOGIN_PATH.equals(request.getRequestURI());
        RateLimiter limiter = login ? loginLimiter : refreshLimiter;
        long waitSeconds = limiter.tryAcquire(request.getRequestURI() + "|" + request.getRemoteAddr());

        if (waitSeconds == 0) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(waitSeconds));
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"status\":429,\"code\":\"RATE_LIMITED\","
                + "\"message\":\"Too many requests, please try again later\",\"path\":\""
                + request.getRequestURI() + "\"}");
    }
}
