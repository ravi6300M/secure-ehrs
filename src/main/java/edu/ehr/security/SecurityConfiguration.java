package edu.ehr.security;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.http.HttpMethod;
import edu.ehr.service.AuditService;
import org.springframework.boot.web.servlet.FilterRegistrationBean;

@Configuration
public class SecurityConfiguration {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtFilter,
                                            AuditTrailFilter auditFilter,
                                            OpRegistrationRateLimitFilter opRateLimitFilter)
            throws Exception {
        CookieCsrfTokenRepository csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokens.setCookiePath("/");
        RequestMatcher csrfRequired = request -> {
            if (HttpMethod.GET.matches(request.getMethod()) || HttpMethod.HEAD.matches(request.getMethod())
                    || HttpMethod.OPTIONS.matches(request.getMethod()) || HttpMethod.TRACE.matches(request.getMethod())) {
                return false;
            }
            // Authorization headers are not attached by browsers automatically, so bearer API clients
            // do not need CSRF tokens. Cookie-authenticated browser requests always do.
            if (request.getHeader("Authorization") != null) return false;
            return true;
        };
        return http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokens)
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        .requireCsrfProtectionMatcher(csrfRequired))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/api/auth/profile").authenticated()
                        .requestMatchers("/api/auth/**", "/", "/index.html", "/app.js", "/styles.css").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/op/doctors").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/op/register").permitAll()
                        .requestMatchers("/api/op/registrations").hasRole("ADMIN")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/doctor/**").hasRole("DOCTOR")
                        .anyRequest().authenticated())
                .headers(headers -> headers
                        .cacheControl(cache -> { })
                        .contentTypeOptions(options -> { })
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(policy -> policy.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'")))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(opRateLimitFilter, JwtAuthenticationFilter.class)
                .addFilterAfter(auditFilter, JwtAuthenticationFilter.class)
                .build();
    }

    @Bean
    AuditTrailFilter auditTrailFilter(AuditService audit) { return new AuditTrailFilter(audit); }

    @Bean
    FilterRegistrationBean<AuditTrailFilter> auditTrailFilterRegistration(AuditTrailFilter filter) {
        FilterRegistrationBean<AuditTrailFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    FilterRegistrationBean<OpRegistrationRateLimitFilter> opRegistrationRateLimitFilterRegistration(
            OpRegistrationRateLimitFilter filter) {
        FilterRegistrationBean<OpRegistrationRateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration(JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
