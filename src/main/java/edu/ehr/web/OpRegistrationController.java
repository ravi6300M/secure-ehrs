package edu.ehr.web;

import edu.ehr.domain.DoctorSpecialty;
import edu.ehr.domain.OpRegistration;
import edu.ehr.domain.Role;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.OpRegistrationRepository;
import edu.ehr.repo.UserAccountRepository;
import edu.ehr.service.AuditService;
import edu.ehr.service.RecordStorage;
import edu.ehr.service.SmsNotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/op")
public class OpRegistrationController {
    public record DoctorChoice(long doctorId, String displayName, String specialty) { }
    public record OpRegistrationRequest(@NotBlank @Size(max = 120) String displayName,
                                        @Email @Size(max = 254) String email,
                                        @NotNull @Min(0) @Max(130) Integer age,
                                        @NotBlank @Pattern(regexp = "^\\+[1-9][0-9]{6,14}$") String mobileNumber,
                                        @NotNull Long doctorId,
                                        @NotNull @FutureOrPresent LocalDate requestedDate,
                                        @NotNull LocalTime requestedTime,
                                        @NotBlank @Size(max = 40) String treatmentType,
                                        @NotBlank @Size(max = 1200) String treatmentRequest) { }
    public record OpRegistrationResponse(String registrationNumber, String doctorName,
                                         String specialty, LocalDate requestedDate, LocalTime requestedTime,
                                         String status, String smsStatus, String message) { }
    public record OpRegistrationView(long id, String registrationNumber, String patientName, String email,
                                     String mobileNumber, Integer age, String doctorName,
                                     String specialty, LocalDate requestedDate, LocalTime requestedTime,
                                     String treatmentType, String treatmentRequest,
                                     String status, String doctorResponse, String smsStatus,
                                     Instant createdAt, Instant updatedAt) { }
    public record DoctorDecision(@NotBlank @Size(max = 1200) String response, boolean accept) { }

    private final UserAccountRepository users;
    private final OpRegistrationRepository registrations;
    private final RecordStorage storage;
    private final AuditService audit;
    private final SmsNotificationService sms;

    public OpRegistrationController(UserAccountRepository users, OpRegistrationRepository registrations,
                                    RecordStorage storage, AuditService audit, SmsNotificationService sms) {
        this.users = users;
        this.registrations = registrations;
        this.storage = storage;
        this.audit = audit;
        this.sms = sms;
    }

    @GetMapping("/doctors")
    public List<DoctorChoice> doctors() {
        return users.findAll().stream().filter(user -> user.getRole() == Role.DOCTOR && user.isVerified())
                .map(doctor -> new DoctorChoice(doctor.getId(), doctor.getDisplayName(), specialty(doctor))).toList();
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public OpRegistrationResponse register(@Valid @RequestBody OpRegistrationRequest body,
                                           Authentication authentication) {
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getName())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "OP registration is for booking only. Use patient appointment requests when signed in.");
        }
        DoctorSpecialty selectedSpecialty;
        try { selectedSpecialty = DoctorSpecialty.valueOf(body.treatmentType()); }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid treatment type");
        }
        UserAccount doctor = users.findById(body.doctorId())
                .filter(user -> user.getRole() == Role.DOCTOR && user.isVerified())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Verified doctor not found"));
        if (!selectedSpecialty.name().equals(specialty(doctor))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selected doctor does not match the treatment type");
        }
        String email = body.email() == null || body.email().isBlank() ? null : body.email().trim().toLowerCase(Locale.ROOT);
        OpRegistration registration = registrations.saveAndFlush(new OpRegistration(doctor,
                storage.encryptText(body.displayName().trim()), storage.encryptText(email),
                storage.encryptText(body.mobileNumber()), body.age(), body.requestedDate(), body.requestedTime(),
                selectedSpecialty.name(),
                storage.encryptText(body.treatmentRequest().trim())));
        SmsNotificationService.DeliveryStatus delivery = sms.sendOpRegistration(body.mobileNumber(), registration.getRegistrationNumber());
        registration.setSmsStatus(delivery.name());
        audit.recordRequest(null, null, "OP_REGISTRATION_CREATED", registration.getRegistrationNumber());
        audit.recordRequest(null, null, "OP_REGISTRATION_SMS", delivery.name());
        return new OpRegistrationResponse(registration.getRegistrationNumber(), doctor.getDisplayName(),
                specialty(doctor), body.requestedDate(), body.requestedTime(), registration.getStatus(), delivery.name(), deliveryMessage(delivery));
    }

    @GetMapping("/registrations")
    @Transactional(readOnly = true)
    public List<OpRegistrationView> registrations(Authentication authentication) {
        requireAdmin(authentication);
        return registrations.findAllByOrderByCreatedAtDesc().stream().map(this::view).toList();
    }

    @GetMapping("/doctor/registrations")
    @Transactional(readOnly = true)
    public List<OpRegistrationView> doctorRegistrations(Authentication authentication) {
        UserAccount doctor = requireDoctor(authentication);
        return registrations.findByDoctorIdOrderByCreatedAtDesc(doctor.getId()).stream().map(this::view).toList();
    }

    @PutMapping("/doctor/registrations/{id}")
    @Transactional
    public OpRegistrationView respond(@PathVariable Long id, @Valid @RequestBody DoctorDecision decision,
                                      Authentication authentication) {
        UserAccount doctor = requireDoctor(authentication);
        OpRegistration registration = registrations.findById(id)
                .filter(item -> item.getDoctor().getId().equals(doctor.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "OP request not found"));
        if (!"PENDING".equals(registration.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This OP request has already been answered");
        }
        registration.respond(decision.accept() ? "CONFIRMED" : "DECLINED", storage.encryptText(decision.response().trim()));
        audit.recordRequest(doctor.getId(), null, "OP_REQUEST_" + registration.getStatus(), registration.getRegistrationNumber());
        return view(registration);
    }

    private OpRegistrationView view(OpRegistration registration) {
        UserAccount doctor = registration.getDoctor();
        return new OpRegistrationView(registration.getId(), registration.getRegistrationNumber(),
                storage.decryptText(registration.getPatientNameEncrypted()),
                storage.decryptText(registration.getEmailEncrypted()),
                storage.decryptText(registration.getMobileNumberEncrypted()), registration.getAge(),
                doctor.getDisplayName(), specialty(doctor), registration.getRequestedDate(), registration.getRequestedTime(),
                registration.getTreatmentType(),
                storage.decryptText(registration.getTreatmentRequestEncrypted()), registration.getStatus(),
                storage.decryptText(registration.getDoctorResponseEncrypted()), registration.getSmsStatus(),
                registration.getCreatedAt(), registration.getUpdatedAt());
    }

    private UserAccount requireDoctor(Authentication authentication) {
        UserAccount user = authenticatedUser(authentication);
        if (user.getRole() != Role.DOCTOR || !user.isVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verified doctor access required");
        }
        return user;
    }

    private void requireAdmin(Authentication authentication) {
        UserAccount user = authenticatedUser(authentication);
        if (user.getRole() != Role.ADMIN || !user.isVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access required");
        }
    }

    private UserAccount authenticatedUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || "anonymousUser".equals(authentication.getName())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sign in required");
        }
        try {
            return users.findById(Long.valueOf(authentication.getName()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Account not found"));
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sign in required");
        }
    }

    private String specialty(UserAccount doctor) {
        String value = doctor.getSpecialty();
        if (value == null || value.isBlank()) return DoctorSpecialty.GENERAL_PRACTICE.name();
        String normalized = value.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        try { return DoctorSpecialty.valueOf(normalized).name(); }
        catch (IllegalArgumentException ignored) {
            return java.util.Arrays.stream(DoctorSpecialty.values())
                    .filter(item -> item.label().equalsIgnoreCase(value.trim()))
                    .map(Enum::name).findFirst().orElse(DoctorSpecialty.GENERAL_PRACTICE.name());
        }
    }

    private String deliveryMessage(SmsNotificationService.DeliveryStatus status) {
        return switch (status) {
            case SENT -> "OP ID sent to the registered mobile number.";
            case NOT_CONFIGURED -> "OP ID created. SMS delivery is not configured; download this confirmation.";
            case FAILED -> "OP ID created, but SMS delivery failed. Download this confirmation.";
        };
    }
}
