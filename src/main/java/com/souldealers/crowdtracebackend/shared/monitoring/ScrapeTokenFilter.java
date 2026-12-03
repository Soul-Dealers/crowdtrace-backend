package com.souldealers.crowdtracebackend.shared.monitoring;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;

/**
 * Authenticates Prometheus: a request carrying Basic {@code prometheus:<token>} gets the {@link #AUTHORITY} that
 * Spring Security requires for {@code /actuator/prometheus}. It only grants; Security decides which requests reach
 * the endpoint, so encoded or otherwise unusual spellings of the path cannot skip the check. With no token
 * configured nothing is ever granted, and the grant applies only to that endpoint: the token is not a login. Added to the security chain, not registered as a servlet filter.
 */
public class ScrapeTokenFilter extends OncePerRequestFilter {
    public static final String AUTHORITY = "SCRAPE_METRICS";
    public static final String PATH = "/actuator/prometheus";
    /** Security's own matcher for the endpoint, so the grant is scoped exactly as the authorization rule is. */
    private static final RequestMatcher ENDPOINT = PathPatternRequestMatcher.withDefaults().matcher(PATH);
    private final byte[] expected;

    public ScrapeTokenFilter(String token) {
        this.expected = token == null || token.isBlank() ? null : header(token).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String given = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (expected != null && given != null && ENDPOINT.matches(request) && MessageDigest.isEqual(expected, given.getBytes(StandardCharsets.UTF_8))) {
            SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    "prometheus", null, List.of(new SimpleGrantedAuthority(AUTHORITY))));
        }
        chain.doFilter(request, response);
    }

    private static String header(String token) {
        return "Basic " + Base64.getEncoder().encodeToString(("prometheus:" + token).getBytes(StandardCharsets.UTF_8));
    }
}
