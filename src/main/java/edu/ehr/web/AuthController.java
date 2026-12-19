package edu.ehr.web;

import edu.ehr.domain.Role;
import edu.ehr.domain.DoctorSpecialty;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.UserAccountRepository;
import edu.ehr.security.JwtService;
import edu.ehr.service.RecordStorage;
import edu.ehr.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.core.Authentication;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseCookie;
import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    public record RegisterRequest(@Email @NotBlank String email,
                                  @NotBlank @Size(min = 12, max = 72) String password,
                                  @NotBlank @Size(max = 120) String displayName,
                                  @Size(max = 30) @Pattern(regexp = "^(?:\\+?[0-9][0-9 .()\\-]{6,24})?$") String mobileNumber,
                                  @NotNull Role role, DoctorSpecialty specialty,
                                  @Min(0) @Max(130) Integer age,
                                  @Size(max = 40) String nationalId) { }
    public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) { }
    public record AuthResponse(long userId, String role, String displayName) { }
    public record ProfileResponse(long userId, String email, String displayName, Integer age,
                                  String mobileNumber, String nationalId,
                                  String role, boolean verified, String specialty) { }

    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final JwtService jwt;
    private final RecordStorage storage;
    private final AuditService audit;

    public AuthController(UserAccountRepository users, PasswordEncoder passwords, JwtService jwt,
                          RecordStorage storage, AuditService audit) {
        this.users = users;
        this.passwords = passwords;
        this.jwt = jwt;
        this.storage = storage;
        this.audit = audit;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password must not exceed BCrypt's 72-byte limit");
        }
        if (request.role() != Role.DOCTOR && request.role() != Role.PATIENT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only patient and doctor accounts can self-register");
        }
        if (request.role() == Role.PATIENT && request.age() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Age is required for patient accounts");
        }
        String email = request.email().trim().toLowerCase(java.util.Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        UserAccount user = users.save(new UserAccount(email, passwords.encode(request.password()),
                request.displayName().trim(), request.role()));
        user.setMobileNumberEncrypted(storage.encryptText(request.mobileNumber()));
        if (request.role() == Role.PATIENT) {
            user.setAge(request.age());
            user.setNationalIdEncrypted(storage.encryptText(request.nationalId()));
        } else {
            user.setSpecialty((request.specialty() == null ? DoctorSpecialty.GENERAL_PRACTICE : request.specialty()).name());
        }
        user = users.save(user);
        audit.record(user.getId(), request.role() == Role.PATIENT ? user.getId() : null,
                request.role() == Role.PATIENT ? "PATIENT_ACCOUNT_SELF_REGISTERED" : "DOCTOR_ACCOUNT_SELF_REGISTERED", null);
        return response(user);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request,
                              HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        UserAccount user = users.findByEmailIgnoreCase(request.email().trim()).orElse(null);
        if (user == null || !passwords.matches(request.password(), user.getPasswordHash())) {
            audit.recordRequest(user == null ? null : user.getId(),
                    user != null && user.getRole() == Role.PATIENT ? user.getId() : null,
                    "LOGIN_FAILURE", "FAILURE");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        if (!user.isVerified()) {
            audit.recordRequest(user.getId(), user.getRole() == Role.PATIENT ? user.getId() : null,
                    "LOGIN_FAILURE_UNVERIFIED", "FAILURE");
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Healthcare provider account is not verified");
        }
        audit.recordRequest(user.getId(), user.getRole() == Role.PATIENT ? user.getId() : null,
                "LOGIN_SUCCESS", "SUCCESS");
        setAuthCookie(user, servletRequest, servletResponse);
        return response(user);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        response.addHeader("Set-Cookie", authCookie("", request.isSecure(), 0).toString());
        response.addHeader("Set-Cookie", ResponseCookie.from("XSRF-TOKEN", "")
                .path("/").secure(request.isSecure()).sameSite("Strict").maxAge(Duration.ZERO).build().toString());
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(org.springframework.security.web.csrf.CsrfToken token) {
        return Map.of("token", token.getToken());
    }

    @GetMapping("/profile")
    public ProfileResponse profile(Authentication authentication) {
        UserAccount user = users.findById(Long.valueOf(authentication.getName()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        audit.recordRequest(user.getId(), user.getRole() == Role.PATIENT ? user.getId() : null,
                "PROFILE_READ", "SUCCESS");
        return new ProfileResponse(user.getId(), user.getEmail(), user.getDisplayName(),
                user.getAge(), storage.decryptText(user.getMobileNumberEncrypted()),
                storage.decryptText(user.getNationalIdEncrypted()), user.getRole().name(),
                user.isVerified(), user.getSpecialty());
    }

    private AuthResponse response(UserAccount user) {
        return new AuthResponse(user.getId(), user.getRole().name(), user.getDisplayName());
    }

    private void setAuthCookie(UserAccount user, HttpServletRequest request, HttpServletResponse response) {
        response.addHeader("Set-Cookie", authCookie(jwt.issue(user), request.isSecure(), jwt.ttlSeconds()).toString());
    }

    private ResponseCookie authCookie(String value, boolean secure, long maxAgeSeconds) {
        return ResponseCookie.from("EHR_AUTH", value)
                .httpOnly(true).secure(secure).sameSite("Strict").path("/")
                .maxAge(Duration.ofSeconds(maxAgeSeconds)).build();
    }
}
