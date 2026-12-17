package edu.ehr.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:login-error-http;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "ehr.jwt.secret=login-error-http-test-signing-secret-with-at-least-32-bytes",
                "ehr.storage.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                "ehr.storage.directory=target/login-error-http-test-records",
                "ehr.bootstrap.admin-email=login-error-admin@example.test",
                "ehr.bootstrap.admin-password=LoginErrorAdmin!Password123"
        })
class LoginErrorHttpTest {
    @Autowired
    private TestRestTemplate http;

    @Test
    void loginErrorsReachTheClientWithTheirOriginalStatusAndMessage() {
        ResponseEntity<JsonNode> invalidCredentials = postWithCsrf("/api/auth/login",
                Map.of("email", "missing-account@example.test", "password", "WrongPassword123"));
        assertEquals(HttpStatus.UNAUTHORIZED, invalidCredentials.getStatusCode());
        assertTrue(invalidCredentials.getBody().path("message").isMissingNode()
                || invalidCredentials.getBody().path("message").asText().isBlank());

        ResponseEntity<JsonNode> registration = postWithCsrf("/api/auth/register",
                Map.of("email", "pending-doctor@example.test",
                        "password", "PendingDoctor!Password123",
                        "displayName", "Pending Doctor",
                        "role", "DOCTOR"));
        assertEquals(HttpStatus.CREATED, registration.getStatusCode());

        ResponseEntity<JsonNode> unverifiedDoctor = postWithCsrf("/api/auth/login",
                Map.of("email", "pending-doctor@example.test", "password", "PendingDoctor!Password123"));
        assertEquals(HttpStatus.FORBIDDEN, unverifiedDoctor.getStatusCode());
        assertTrue(unverifiedDoctor.getBody().path("message").isMissingNode()
                || unverifiedDoctor.getBody().path("message").asText().isBlank());
    }

    @Test
    void configuredBootstrapAdministratorCanSignIn() {
        ResponseEntity<JsonNode> administrator = postWithCsrf("/api/auth/login",
                Map.of("email", "login-error-admin@example.test", "password", "LoginErrorAdmin!Password123"));

        assertEquals(HttpStatus.OK, administrator.getStatusCode());
        assertEquals("ADMIN", administrator.getBody().path("role").asText());
        assertTrue(administrator.getHeaders().getFirst(HttpHeaders.SET_COOKIE).contains("HttpOnly"));
        assertTrue(administrator.getHeaders().getFirst(HttpHeaders.SET_COOKIE).contains("SameSite=Strict"));
        assertTrue(administrator.getBody().path("accessToken").isMissingNode());
    }

    private ResponseEntity<JsonNode> postWithCsrf(String path, Map<String, String> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.CONTENT_TYPE, "application/json");
        headers.add(HttpHeaders.COOKIE, "XSRF-TOKEN=test-csrf");
        headers.set("X-XSRF-TOKEN", "test-csrf");
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
    }
}
