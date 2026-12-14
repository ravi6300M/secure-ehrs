package edu.ehr.web;

import edu.ehr.domain.Role;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.UserAccountRepository;
import edu.ehr.security.JwtService;
import edu.ehr.service.RecordStorage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.core.Authentication;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    public record RegisterRequest(@Email @NotBlank String email,
                                  @NotBlank @Size(min = 12, max = 72) String password,
                                  @NotBlank @Size(max = 120) String displayName,
                                  Role role) { }
    public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) { }
    public record AuthResponse(String accessToken, long userId, String role, String displayName) { }
    public record ProfileResponse(long userId, String email, String displayName, Integer age,
                                  String mobileNumber, String nationalId,
                                  String role, boolean verified) { }

    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final JwtService jwt;
    private final RecordStorage storage;

    public AuthController(UserAccountRepository users, PasswordEncoder passwords, JwtService jwt,
                          RecordStorage storage) {
        this.users = users;
        this.passwords = passwords;
        this.jwt = jwt;
        this.storage = storage;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password must not exceed BCrypt's 72-byte limit");
        }
        if (request.role() != Role.DOCTOR) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only doctor accounts can self-register; patient accounts must be created by a doctor");
        }
        String email = request.email().trim().toLowerCase(java.util.Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        UserAccount user = users.save(new UserAccount(email, passwords.encode(request.password()),
                request.displayName().trim(), request.role()));
        return response(user, false);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        UserAccount user = users.findByEmailIgnoreCase(request.email().trim())
                .filter(account -> passwords.matches(request.password(), account.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));
        if (!user.isVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Healthcare provider account is not verified");
        }
        return response(user, true);
    }

    @GetMapping("/profile")
    public ProfileResponse profile(Authentication authentication) {
        UserAccount user = users.findById(Long.valueOf(authentication.getName()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        return new ProfileResponse(user.getId(), user.getEmail(), user.getDisplayName(),
                user.getAge(), storage.decryptText(user.getMobileNumberEncrypted()),
                storage.decryptText(user.getNationalIdEncrypted()), user.getRole().name(),
                user.isVerified());
    }

    private AuthResponse response(UserAccount user, boolean issueToken) {
        return new AuthResponse(issueToken ? jwt.issue(user) : null, user.getId(),
                user.getRole().name(), user.getDisplayName());
    }
}
