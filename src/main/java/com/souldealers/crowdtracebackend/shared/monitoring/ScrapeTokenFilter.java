package com.souldealers.crowdtracebackend.shared.monitoring;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Guards the Prometheus endpoint, which Spring Security leaves open: only Basic {@code prometheus:<token>} reads it,
 * and with no token configured it does not exist. The public health probes are untouched.
 */
@Component
class ScrapeTokenFilter extends OncePerRequestFilter {
    static final String PATH = "/actuator/prometheus";
    private final byte[] expected;

    ScrapeTokenFilter(@Value("${crowdtrace.monitoring.scrape-token:}") String token) {
        this.expected = token.isBlank() ? null : header(token).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !PATH.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (expected == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String given = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (given == null || !MessageDigest.isEqual(expected, given.getBytes(StandardCharsets.UTF_8))) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"metrics\"");
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        chain.doFilter(request, response);
    }

    private static String header(String token) {
        return "Basic " + Base64.getEncoder().encodeToString(("prometheus:" + token).getBytes(StandardCharsets.UTF_8));
    }
}
