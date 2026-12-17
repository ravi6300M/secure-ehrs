package edu.ehr.security;

import edu.ehr.service.AuditService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Records a metadata-only success/failure event for every API request. */
public class AuditTrailFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(AuditTrailFilter.class);
    private static final Pattern PATIENT_PATH = Pattern.compile("/(?:admin/)?patients/(\\d+)(?:/|$)");
    private final AuditService audit;

    public AuditTrailFilter(AuditService audit) { this.audit = audit; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        if (!request.getRequestURI().startsWith("/api/")) {
            chain.doFilter(request, response);
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            try {
                Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
                Long actorId = null;
                if (authentication != null && authentication.isAuthenticated()) {
                    try { actorId = Long.valueOf(authentication.getName()); }
                    catch (NumberFormatException ignored) { }
                }
                Long patientId = null;
                Matcher matcher = PATIENT_PATH.matcher(request.getRequestURI());
                if (matcher.find()) patientId = Long.valueOf(matcher.group(1));
                String path = request.getRequestURI();
                String action = ("HTTP_" + request.getMethod() + "_" + path);
                if (action.length() > 80) action = action.substring(0, 80);
                String outcome = response.getStatus() < 400 ? "SUCCESS" : "FAILURE";
                audit.recordRequest(actorId, patientId, action, outcome);
            } catch (RuntimeException exception) {
                log.error("Unable to persist API audit event for {} {}", request.getMethod(), request.getRequestURI(), exception);
            }
        }
    }
}
