package edu.ehr.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class OpRegistrationRateLimitFilter extends OncePerRequestFilter {
    private static final int MAX_REQUESTS = 8;
    private static final long WINDOW_SECONDS = 600;
    private final ConcurrentHashMap<String, Bucket> requests = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        if (!"POST".equalsIgnoreCase(request.getMethod()) || !"/api/op/register".equals(request.getServletPath())) {
            chain.doFilter(request, response);
            return;
        }
        long now = Instant.now().getEpochSecond();
        String address = request.getRemoteAddr();
        Bucket bucket = requests.compute(address, (key, current) ->
                current == null || now - current.startedAt() >= WINDOW_SECONDS
                        ? new Bucket(now, 1) : new Bucket(current.startedAt(), current.count() + 1));
        if (requests.size() > 2048) {
            requests.entrySet().removeIf(entry -> now - entry.getValue().startedAt() >= WINDOW_SECONDS);
        }
        if (bucket.count() > MAX_REQUESTS) {
            response.setStatus(429);
            response.setContentType("application/json");
            response.getWriter().write("{\"message\":\"Too many OP registrations. Try again in a few minutes.\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private record Bucket(long startedAt, int count) { }
}
