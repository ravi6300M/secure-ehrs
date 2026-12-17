package edu.ehr.web;

import edu.ehr.domain.Role;
import edu.ehr.domain.DoctorSpecialty;
import edu.ehr.domain.AccessGrant;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.UserAccountRepository;
import edu.ehr.repo.MedicalRecordRepository;
import edu.ehr.repo.AccessGrantRepository;
import edu.ehr.repo.AccessLogRepository;
import edu.ehr.repo.CareRequestRepository;
import edu.ehr.service.AuditService;
import edu.ehr.service.AccessService;
import edu.ehr.service.EhrService;
import edu.ehr.service.RecordStorage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    public record CreateAccountRequest(@Email @NotBlank String email,
                                       @NotBlank @Size(min = 12, max = 72) String password,
                                       @NotBlank @Size(max = 120) String displayName,
                                       @Size(max = 30) @Pattern(regexp = "^(?:\\+?[0-9][0-9 .()\\-]{6,24})?$") String mobileNumber,
                                       Role role, DoctorSpecialty specialty) { }
    public record AdminAccount(long userId, String email, String displayName, String role,
                               boolean verified, Instant createdAt, Integer age,
                               String mobileNumber, String nationalId, String specialty) { }
    public record UpdateAccountRequest(@Email @NotBlank String email,
                                       @NotBlank @Size(max = 120) String displayName,
                                       @Size(min = 12, max = 72) String password,
                                       Role role, Integer age, @Size(max = 30) String mobileNumber,
                                       @Size(max = 40) String nationalId, DoctorSpecialty specialty) { }
    public record DoctorAccessRequest(@Email @NotBlank String doctorEmail,
                                      @Min(1) @Max(168) long durationHours) { }
    public record DoctorAccessGrant(long grantId, long patientId, String doctorEmail, String source,
                                    Instant createdAt, Instant expiresAt, Instant revokedAt) { }

    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final AuditService audit;
    private final AccessService access;
    private final MedicalRecordRepository records;
    private final AccessGrantRepository grants;
    private final AccessLogRepository accessLogs;
    private final EhrService ehr;
    private final CareRequestRepository careRequests;
    private final RecordStorage storage;

    public AdminController(UserAccountRepository users, PasswordEncoder passwords, AuditService audit,
                           AccessService access, MedicalRecordRepository records, AccessGrantRepository grants,
                           AccessLogRepository accessLogs, EhrService ehr,
                           CareRequestRepository careRequests, RecordStorage storage) {
        this.users = users;
        this.passwords = passwords;
        this.audit = audit;
        this.access = access;
        this.records = records;
        this.grants = grants;
        this.accessLogs = accessLogs;
        this.ehr = ehr;
        this.careRequests = careRequests;
        this.storage = storage;
    }

    @PostMapping("/patients/{patientId}/grants")
    @ResponseStatus(HttpStatus.CREATED)
    public DoctorAccessGrant grantDoctorAccess(@PathVariable Long patientId,
                                               @Valid @RequestBody DoctorAccessRequest request,
                                               Authentication authentication) {
        UserAccount admin = requireAdmin(authentication);
        requirePatient(patientId);
        AccessGrant grant = access.create(patientId, request.doctorEmail(), request.durationHours(),
                AccessGrant.Source.ADMINISTRATOR);
        audit.record(admin.getId(), patientId, "ADMIN_DOCTOR_ACCESS_GRANTED", null);
        return grantResponse(grant);
    }

    @GetMapping("/patients/{patientId}/grants")
    public List<DoctorAccessGrant> listDoctorAccess(@PathVariable Long patientId,
                                                    Authentication authentication) {
        requireAdmin(authentication);
        requirePatient(patientId);
        return access.list(patientId).stream().map(this::grantResponse).toList();
    }

    @DeleteMapping("/patients/{patientId}/grants/{grantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeDoctorAccess(@PathVariable Long patientId, @PathVariable Long grantId,
                                   Authentication authentication) {
        UserAccount admin = requireAdmin(authentication);
        requirePatient(patientId);
        access.revoke(patientId, grantId);
        audit.record(admin.getId(), patientId, "ADMIN_DOCTOR_ACCESS_REVOKED", null);
    }

    @GetMapping("/users")
    public List<AdminAccount> listUsers(Authentication authentication) {
        requireAdmin(authentication);
        return users.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(this::account).toList();
    }

    @GetMapping("/users/{userId}")
    public AdminAccount getUser(@PathVariable Long userId, Authentication authentication) {
        requireAdmin(authentication);
        UserAccount user = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        if (user.getRole() != Role.PATIENT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This view is for patient accounts");
        }
        return account(user);
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminAccount createUser(@Valid @RequestBody CreateAccountRequest request,
                                   Authentication authentication) {
        UserAccount admin = requireAdmin(authentication);
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password must not exceed BCrypt's 72-byte limit");
        }
        if (request.role() != Role.DOCTOR) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only doctors may create patient accounts; administrators may create doctor accounts only");
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }

        UserAccount user = users.save(new UserAccount(email, passwords.encode(request.password()),
                request.displayName().trim(), request.role()));
        // An administrator-provisioned doctor is trusted by the clinic administrator and may receive OP bookings.
        user.setVerified(true);
        user.setMobileNumberEncrypted(storage.encryptText(request.mobileNumber()));
        user.setSpecialty((request.specialty() == null ? DoctorSpecialty.GENERAL_PRACTICE : request.specialty()).name());
        user = users.save(user);
        audit.record(admin.getId(), null, "ACCOUNT_CREATED_" + request.role().name(), null);
        return account(user);
    }

    @PutMapping("/users/{userId}")
    public AdminAccount updateUser(@PathVariable Long userId, @Valid @RequestBody UpdateAccountRequest request,
                                   Authentication authentication) {
        UserAccount admin = requireAdmin(authentication);
        UserAccount user = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        if (user.getRole() == Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Administrator accounts cannot be edited here");
        }
        if (request.role() != user.getRole()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Account type cannot be changed here");
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (!email.equalsIgnoreCase(user.getEmail()) && users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        if (request.password() != null && !request.password().isBlank()) {
            if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Password must not exceed BCrypt's 72-byte limit");
            }
            user.setPasswordHash(passwords.encode(request.password()));
        }
        user.setEmail(email);
        user.setDisplayName(request.displayName().trim());
        if (request.age() != null) {
            if (request.age() < 0 || request.age() > 130) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Age must be from 0 to 130");
            }
            user.setAge(request.age());
        }
        if (request.mobileNumber() != null) {
            user.setMobileNumberEncrypted(storage.encryptText(request.mobileNumber()));
        }
        if (request.nationalId() != null) {
            user.setNationalIdEncrypted(storage.encryptText(request.nationalId()));
        }
        if (user.getRole() == Role.DOCTOR) {
            user.setSpecialty((request.specialty() == null
                    ? DoctorSpecialty.GENERAL_PRACTICE : request.specialty()).name());
        }
        user.setRole(request.role());
        UserAccount saved = users.save(user);
        audit.record(admin.getId(), null, "ACCOUNT_UPDATED_" + saved.getRole().name(), null);
        return account(saved);
    }

    @DeleteMapping("/users/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUser(@PathVariable Long userId, Authentication authentication) {
        UserAccount admin = requireAdmin(authentication);
        UserAccount user = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        if (user.getRole() == Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Administrator accounts cannot be deleted");
        }

        for (edu.ehr.domain.MedicalRecord record : records.findByPatientIdOrderByCreatedAtDesc(userId)) {
            ehr.delete(record.getId(), userId);
        }
        for (edu.ehr.domain.AccessGrant grant : grants.findByPatientIdOrderByCreatedAtDesc(userId)) {
            grants.delete(grant);
        }
        for (edu.ehr.domain.AccessGrant grant : grants.findByDoctorId(userId)) {
            grants.delete(grant);
        }
        accessLogs.deleteByPatientId(userId);
        accessLogs.deleteByActorId(userId);
        careRequests.deleteAll(careRequests.findByPatientIdOrDoctorId(userId, userId));
        users.delete(user);
        audit.record(admin.getId(), null, "ACCOUNT_DELETED_" + user.getRole().name(), null);
    }

    private UserAccount requireAdmin(Authentication authentication) {
        Long actorId = Long.valueOf(authentication.getName());
        UserAccount admin = users.findById(actorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator account required"));
        if (admin.getRole() != Role.ADMIN || !admin.isVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator account required");
        }
        return admin;
    }

    private AdminAccount account(UserAccount user) {
        return new AdminAccount(user.getId(), user.getEmail(), user.getDisplayName(),
                user.getRole().name(), user.isVerified(), user.getCreatedAt(), user.getAge(),
                storage.decryptText(user.getMobileNumberEncrypted()),
                storage.decryptText(user.getNationalIdEncrypted()), specialtyCode(user.getSpecialty()));
    }

    private String specialtyCode(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        try { return DoctorSpecialty.valueOf(normalized).name(); }
        catch (IllegalArgumentException ignored) {
            return java.util.Arrays.stream(DoctorSpecialty.values())
                    .filter(item -> item.label().equalsIgnoreCase(value.trim()))
                    .map(Enum::name).findFirst().orElse(null);
        }
    }

    private UserAccount requirePatient(Long patientId) {
        return users.findById(patientId)
                .filter(user -> user.getRole() == Role.PATIENT)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found"));
    }

    private DoctorAccessGrant grantResponse(AccessGrant grant) {
        return new DoctorAccessGrant(grant.getId(), grant.getPatient().getId(),
                grant.getDoctor().getEmail(),
                grant.getSource() == null ? "LEGACY" : grant.getSource().name(),
                grant.getCreatedAt(), grant.getExpiresAt(), grant.getRevokedAt());
    }
}
