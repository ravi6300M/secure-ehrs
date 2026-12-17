package edu.ehr.web;

import edu.ehr.domain.Role;
import edu.ehr.domain.AccessGrant;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.UserAccountRepository;
import edu.ehr.service.AuditService;
import edu.ehr.service.AccessService;
import edu.ehr.service.RecordStorage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/doctor")
public class DoctorController {
    public record CreatePatientRequest(@Email @NotBlank String email,
                                       @NotBlank @Size(min = 12, max = 72) String password,
                                       @NotBlank @Size(max = 120) String displayName,
                                       @NotNull @jakarta.validation.constraints.Min(0)
                                       @jakarta.validation.constraints.Max(130) Integer age,
                                       @Size(max = 30) @Pattern(regexp = "^(?:\\+?[0-9][0-9 .()\\-]{6,24})?$") String mobileNumber,
                                       @Size(max = 40) String nationalId) { }
    public record UpdatePatientRequest(@NotBlank @Size(max = 120) String displayName,
                                       @NotNull @jakarta.validation.constraints.Min(0)
                                       @jakarta.validation.constraints.Max(130) Integer age,
                                       @Size(max = 30) String mobileNumber,
                                       @Size(max = 40) String nationalId) { }
    public record PatientAccount(long userId, String email, String displayName, Integer age,
                                 String mobileNumber, String nationalId,
                                 String role, boolean verified) { }

    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final AuditService audit;
    private final AccessService access;
    private final RecordStorage storage;

    public DoctorController(UserAccountRepository users, PasswordEncoder passwords, AuditService audit,
                            AccessService access, RecordStorage storage) {
        this.users = users;
        this.passwords = passwords;
        this.audit = audit;
        this.access = access;
        this.storage = storage;
    }

    @PostMapping("/patients")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public PatientAccount createPatient(@Valid @RequestBody CreatePatientRequest request,
                                        Authentication authentication) {
        Long actorId = Long.valueOf(authentication.getName());
        UserAccount doctor = users.findById(actorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Verified doctor account required"));
        if (doctor.getRole() != Role.DOCTOR || !doctor.isVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verified doctor account required");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password must not exceed BCrypt's 72-byte limit");
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        UserAccount patient = users.save(new UserAccount(email, passwords.encode(request.password()),
                request.displayName().trim(), Role.PATIENT));
        patient.setAge(request.age());
        patient.setMobileNumberEncrypted(storage.encryptText(request.mobileNumber()));
        patient.setNationalIdEncrypted(storage.encryptText(request.nationalId()));
        users.save(patient);
        access.create(patient.getId(), doctor.getEmail(), 168, AccessGrant.Source.CREATOR_DOCTOR);
        audit.record(actorId, patient.getId(), "PATIENT_ACCOUNT_CREATED", null);
        return new PatientAccount(patient.getId(), patient.getEmail(), patient.getDisplayName(), patient.getAge(),
                storage.decryptText(patient.getMobileNumberEncrypted()),
                storage.decryptText(patient.getNationalIdEncrypted()),
                patient.getRole().name(), patient.isVerified());
    }

    @GetMapping("/patients/{patientId}")
    public PatientAccount getPatient(@PathVariable Long patientId,
                                     Authentication authentication) {
        Long doctorId = Long.valueOf(authentication.getName());
        users.findById(doctorId)
                .filter(account -> account.getRole() == Role.DOCTOR && account.isVerified())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Verified doctor account required"));
        access.requireActive(patientId, doctorId);
        UserAccount patient = users.findById(patientId)
                .filter(account -> account.getRole() == Role.PATIENT)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found"));
        audit.record(doctorId, patientId, "PATIENT_PROFILE_READ", null);
        return new PatientAccount(patient.getId(), patient.getEmail(), patient.getDisplayName(), patient.getAge(),
                storage.decryptText(patient.getMobileNumberEncrypted()),
                storage.decryptText(patient.getNationalIdEncrypted()),
                patient.getRole().name(), patient.isVerified());
    }

    @PutMapping("/patients/{patientId}")
    public PatientAccount updatePatient(@PathVariable Long patientId,
                                        @Valid @RequestBody UpdatePatientRequest request,
                                        Authentication authentication) {
        Long doctorId = Long.valueOf(authentication.getName());
        UserAccount doctor = users.findById(doctorId)
                .filter(account -> account.getRole() == Role.DOCTOR && account.isVerified())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Verified doctor account required"));
        access.requireActive(patientId, doctor.getId());
        UserAccount patient = users.findById(patientId)
                .filter(account -> account.getRole() == Role.PATIENT)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found"));
        patient.setDisplayName(request.displayName().trim());
        patient.setAge(request.age());
        patient.setMobileNumberEncrypted(storage.encryptText(request.mobileNumber()));
        patient.setNationalIdEncrypted(storage.encryptText(request.nationalId()));
        users.save(patient);
        audit.record(doctorId, patientId, "PATIENT_PROFILE_UPDATED", null);
        return new PatientAccount(patient.getId(), patient.getEmail(), patient.getDisplayName(), patient.getAge(),
                request.mobileNumber(), request.nationalId(), patient.getRole().name(),
                patient.isVerified());
    }
}
