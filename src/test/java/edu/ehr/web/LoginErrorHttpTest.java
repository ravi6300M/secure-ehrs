package edu.ehr.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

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
        ResponseEntity<JsonNode> invalidCredentials = http.postForEntity("/api/auth/login",
                Map.of("email", "missing-account@example.test", "password", "WrongPassword123"),
                JsonNode.class);
        assertEquals(HttpStatus.UNAUTHORIZED, invalidCredentials.getStatusCode());
        assertEquals("Invalid credentials", invalidCredentials.getBody().path("message").asText());

        ResponseEntity<JsonNode> registration = http.postForEntity("/api/auth/register",
                Map.of("email", "pending-doctor@example.test",
                        "password", "PendingDoctor!Password123",
                        "displayName", "Pending Doctor",
                        "role", "DOCTOR"),
                JsonNode.class);
        assertEquals(HttpStatus.CREATED, registration.getStatusCode());

        ResponseEntity<JsonNode> unverifiedDoctor = http.postForEntity("/api/auth/login",
                Map.of("email", "pending-doctor@example.test",
                        "password", "PendingDoctor!Password123"),
                JsonNode.class);
        assertEquals(HttpStatus.FORBIDDEN, unverifiedDoctor.getStatusCode());
        assertEquals("Healthcare provider account is not verified",
                unverifiedDoctor.getBody().path("message").asText());
    }

    @Test
    void configuredBootstrapAdministratorCanSignIn() {
        ResponseEntity<JsonNode> administrator = http.postForEntity("/api/auth/login",
                Map.of("email", "login-error-admin@example.test",
                        "password", "LoginErrorAdmin!Password123"),
                JsonNode.class);

        assertEquals(HttpStatus.OK, administrator.getStatusCode());
        assertEquals("ADMIN", administrator.getBody().path("role").asText());
        assertFalse(administrator.getBody().path("accessToken").asText().isBlank());
    }
}
