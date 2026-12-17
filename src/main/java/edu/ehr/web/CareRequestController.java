package edu.ehr.web;

import edu.ehr.domain.CareRequest;
import edu.ehr.domain.MedicalRecord;
import edu.ehr.domain.Role;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.CareRequestRepository;
import edu.ehr.repo.UserAccountRepository;
import edu.ehr.service.AccessService;
import edu.ehr.service.AuditService;
import edu.ehr.service.EhrService;
import edu.ehr.service.RecordStorage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class CareRequestController {
    public record PatientRequestBody(@NotBlank String type, @NotBlank @Size(max = 1200) String message,
                                     @Email String doctorEmail, Long doctorId, Boolean grantDoctorAccess,
                                     @jakarta.validation.constraints.FutureOrPresent LocalDate appointmentDate) { }
    public record PasswordRequestBody(@NotBlank @Size(min = 12, max = 72) String password,
                                      @Size(max = 1200) String message) { }
    public record ProfileRequestBody(@NotBlank @Email String email,
                                     @NotBlank @Size(max = 120) String displayName,
                                     @NotNull @Min(0) @Max(130) Integer age,
                                     @Size(max = 30) String mobileNumber,
                                     @Size(max = 40) String nationalId,
                                     @Size(max = 1200) String message) { }
    public record ProfileRequestData(String email, String displayName, Integer age,
                                     String mobileNumber, String nationalId) { }
    public record DoctorResponseBody(@NotBlank @Size(max = 1200) String response) { }
    public record DecisionBody(boolean approve) { }
    public record RequestView(long id, long patientId, String patientName, Integer patientAge,
                              long doctorId, String doctorName, Long recordId, String type,
                              String message, String response, String status, Instant createdAt) { }
    public record AdminRequestView(long id, long targetAccountId, String targetAccountName,
                                   String targetRole, long requestedById, String requestedByName,
                                   String type, String message, String status, Instant createdAt,
                                   ProfileRequestData requestedProfile) { }

    private final CareRequestRepository requests;
    private final UserAccountRepository users;
    private final AccessService access;
    private final EhrService ehr;
    private final AuditService audit;
    private final PasswordEncoder passwords;
    private final RecordStorage storage;
    private final ObjectMapper objectMapper;

    public CareRequestController(CareRequestRepository requests, UserAccountRepository users,
                                 AccessService access, EhrService ehr, AuditService audit,
                                 PasswordEncoder passwords, RecordStorage storage, ObjectMapper objectMapper) {
        this.requests = requests;
        this.users = users;
        this.access = access;
        this.ehr = ehr;
        this.audit = audit;
        this.passwords = passwords;
        this.storage = storage;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/patients/{patientId}/requests")
    @ResponseStatus(HttpStatus.CREATED)
    @org.springframework.transaction.annotation.Transactional
    public RequestView createPatientRequest(@PathVariable Long patientId,
                                            @Valid @RequestBody PatientRequestBody body,
                                            Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.PATIENT);
        if (!actor.equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Patients may only create their own care requests");
        }
        String type = body.type().trim().toUpperCase(Locale.ROOT);
        if (!java.util.Set.of("TREATMENT", "MEDICINE", "APPOINTMENT", "RECORD_REVIEW", "OTHER").contains(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported care request type");
        }
        UserAccount doctor;
        if (body.doctorId() != null) {
            doctor = users.findById(body.doctorId())
                    .filter(account -> account.getRole() == Role.DOCTOR && account.isVerified())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Verified doctor not found"));
        } else {
            String doctorEmail = body.doctorEmail() == null ? "" : body.doctorEmail().trim();
            if (doctorEmail.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a verified doctor");
            }
            doctor = users.findByEmailIgnoreCase(doctorEmail)
                    .filter(account -> account.getRole() == Role.DOCTOR && account.isVerified())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Verified doctor not found"));
        }
        if (type.equals("APPOINTMENT")) {
            if (!Boolean.TRUE.equals(body.grantDoctorAccess())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Consent to time-limited doctor access is required with an appointment request");
            }
            if (body.appointmentDate() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a preferred OP date");
            }
            access.create(patientId, doctor.getEmail(), 168, edu.ehr.domain.AccessGrant.Source.PATIENT_SELECTION);
        }
        String requestMessage = type.equals("APPOINTMENT")
                ? "Preferred OP date: " + body.appointmentDate() + ". " + body.message().trim()
                : body.message().trim();
        CareRequest request = requests.save(new CareRequest(patientId, doctor.getId(), null, type, requestMessage));
        audit.record(actor, patientId, type + "_REQUEST_CREATED", null);
        return view(request);
    }

    @GetMapping("/patients/{patientId}/requests")
    public List<RequestView> patientRequests(@PathVariable Long patientId, Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.PATIENT);
        if (!actor.equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your care requests");
        }
        audit.record(actor, patientId, "CARE_REQUESTS_LISTED", null);
        return requests.findByPatientIdOrderByCreatedAtDesc(patientId).stream().map(this::view).toList();
    }

    @GetMapping("/doctor/requests")
    public List<RequestView> doctorRequests(Authentication authentication) {
        Long doctorId = actorId(authentication);
        requireVerifiedDoctor(doctorId);
        var items = requests.findByDoctorIdOrderByCreatedAtDesc(doctorId).stream()
                .filter(this::isPatientCareRequest)
                .toList();
        items.stream().map(CareRequest::getPatientId).distinct()
                .forEach(patientId -> audit.record(doctorId, patientId, "DOCTOR_CARE_REQUESTS_LISTED", null));
        return items.stream().map(this::view).toList();
    }

    @PutMapping("/doctor/requests/{requestId}")
    public RequestView respondToPatientRequest(@PathVariable Long requestId,
                                               @Valid @RequestBody DoctorResponseBody body,
                                               Authentication authentication) {
        Long doctorId = actorId(authentication);
        requireVerifiedDoctor(doctorId);
        CareRequest request = requests.findById(requestId)
                .filter(item -> item.getDoctorId().equals(doctorId)
                        && isPatientCareRequest(item))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Care request not found"));
        if (!request.getStatus().equals("PENDING")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request has already been answered");
        }
        request.decide("RESPONDED", body.response().trim());
        CareRequest saved = requests.save(request);
        audit.record(doctorId, request.getPatientId(), request.getRequestType() + "_REQUEST_RESPONDED", null);
        return view(saved);
    }

    @PostMapping("/patients/{patientId}/password-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public RequestView requestPatientPasswordChange(@PathVariable Long patientId,
                                                    @Valid @RequestBody PasswordRequestBody body,
                                                    Authentication authentication) {
        Long patientActorId = actorId(authentication);
        requireRole(patientActorId, Role.PATIENT);
        if (!patientActorId.equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Patients may only request their own password change");
        }
        validatePassword(body.password());
        CareRequest request = new CareRequest(patientId, patientId, null, "PATIENT_PASSWORD_CHANGE",
                nonEmptyMessage(body.message(), "Patient requested a password change"));
        request.setRequestedPasswordHash(passwords.encode(body.password()));
        requests.save(request);
        audit.record(patientActorId, patientId, "PATIENT_PASSWORD_CHANGE_REQUESTED", null);
        return view(request);
    }

    @PostMapping("/doctor/patients/{patientId}/password-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public RequestView requestPatientPasswordReset(@PathVariable Long patientId,
                                                   @Valid @RequestBody PasswordRequestBody body,
                                                   Authentication authentication) {
        Long doctorId = actorId(authentication);
        requireVerifiedDoctor(doctorId);
        access.requireActive(patientId, doctorId);
        requireRole(patientId, Role.PATIENT);
        validatePassword(body.password());
        CareRequest request = new CareRequest(patientId, doctorId, null, "PATIENT_PASSWORD_CHANGE",
                nonEmptyMessage(body.message(), "Doctor requested a patient password change"));
        request.setRequestedPasswordHash(passwords.encode(body.password()));
        requests.save(request);
        audit.record(doctorId, patientId, "PATIENT_PASSWORD_CHANGE_REQUESTED", null);
        return view(request);
    }

    @PostMapping("/doctor/profile-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public RequestView requestDoctorProfileChange(@Valid @RequestBody ProfileRequestBody body,
                                                  Authentication authentication) {
        Long doctorId = actorId(authentication);
        requireVerifiedDoctor(doctorId);
        UserAccount doctor = users.findById(doctorId).orElseThrow();
        if (!body.email().trim().equalsIgnoreCase(doctor.getEmail())
                && users.existsByEmailIgnoreCase(body.email().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        ProfileRequestData data = new ProfileRequestData(body.email().trim(), body.displayName().trim(),
                body.age(), body.mobileNumber(), body.nationalId());
        CareRequest request = new CareRequest(doctorId, doctorId, null, "DOCTOR_PROFILE_CHANGE",
                nonEmptyMessage(body.message(), "Doctor requested a profile change"));
        request.setRequestDataEncrypted(encryptProfileRequest(data));
        requests.save(request);
        audit.record(doctorId, null, "DOCTOR_PROFILE_CHANGE_REQUESTED", null);
        return view(request);
    }

    @PostMapping("/doctor/password-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public RequestView requestDoctorPasswordChange(@Valid @RequestBody PasswordRequestBody body,
                                                   Authentication authentication) {
        Long doctorId = actorId(authentication);
        requireVerifiedDoctor(doctorId);
        validatePassword(body.password());
        CareRequest request = new CareRequest(doctorId, doctorId, null, "DOCTOR_PASSWORD_CHANGE",
                nonEmptyMessage(body.message(), "Doctor requested a password change"));
        request.setRequestedPasswordHash(passwords.encode(body.password()));
        requests.save(request);
        audit.record(doctorId, null, "DOCTOR_PASSWORD_CHANGE_REQUESTED", null);
        return view(request);
    }

    @GetMapping("/admin/requests")
    public List<AdminRequestView> pendingAdminRequests(Authentication authentication) {
        requireRole(actorId(authentication), Role.ADMIN);
        return requests.findByStatusOrderByCreatedAtDesc("PENDING").stream()
                .filter(this::requiresAdministratorReview)
                .map(this::adminView).toList();
    }

    @PostMapping("/admin/requests/{requestId}/decision")
    public AdminRequestView decideAdminRequest(@PathVariable Long requestId,
                                               @Valid @RequestBody DecisionBody body,
                                               Authentication authentication) {
        Long adminId = actorId(authentication);
        requireRole(adminId, Role.ADMIN);
        CareRequest request = requests.findById(requestId)
                .filter(this::requiresAdministratorReview)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Administrator request not found"));
        if (!request.getStatus().equals("PENDING")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request has already been decided");
        }
        if (body.approve()) applyAdminRequest(request);
        request.decide(body.approve() ? "APPROVED" : "REJECTED",
                body.approve() ? "Approved by administrator" : "Rejected by administrator");
        CareRequest saved = requests.save(request);
        audit.record(adminId, request.getPatientId(),
                body.approve() ? "ACCOUNT_CHANGE_APPROVED" : "ACCOUNT_CHANGE_REJECTED", null);
        return adminView(saved);
    }

    @PostMapping("/patients/{patientId}/records/{recordId}/deletion-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public RequestView requestRecordDeletion(@PathVariable Long patientId, @PathVariable Long recordId,
                                             Authentication authentication) {
        Long doctorId = actorId(authentication);
        requireVerifiedDoctor(doctorId);
        access.requireActive(patientId, doctorId);
        MedicalRecord record = ehr.find(recordId, patientId);
        boolean pending = requests.findByDoctorIdOrderByCreatedAtDesc(doctorId).stream()
                .anyMatch(request -> request.getRecordId() != null
                        && request.getRecordId().equals(recordId)
                        && request.getStatus().equals("PENDING"));
        if (pending) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A deletion request is already pending");
        }
        CareRequest request = requests.save(new CareRequest(patientId, doctorId, recordId,
                "RECORD_DELETE", "Doctor requested deletion of record: " + record.getTitle()));
        audit.record(doctorId, patientId, "RECORD_DELETION_REQUESTED", record.getContentHash());
        return view(request);
    }

    @GetMapping("/admin/deletion-requests")
    public List<RequestView> pendingDeletionRequests(Authentication authentication) {
        requireRole(actorId(authentication), Role.ADMIN);
        return requests.findByRequestTypeAndStatusOrderByCreatedAtDesc("RECORD_DELETE", "PENDING")
                .stream().map(this::view).toList();
    }

    @PostMapping("/admin/deletion-requests/{requestId}/decision")
    public RequestView decideDeletionRequest(@PathVariable Long requestId,
                                             @Valid @RequestBody DecisionBody body,
                                             Authentication authentication) {
        Long adminId = actorId(authentication);
        requireRole(adminId, Role.ADMIN);
        CareRequest request = requests.findById(requestId)
                .filter(item -> item.getRequestType().equals("RECORD_DELETE"))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Deletion request not found"));
        if (!request.getStatus().equals("PENDING")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This deletion request has already been decided");
        }
        if (body.approve()) {
            if (request.getRecordId() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Deletion request has no record");
            }
            ehr.delete(request.getRecordId(), request.getPatientId());
        }
        request.decide(body.approve() ? "APPROVED" : "REJECTED",
                body.approve() ? "Approved by administrator" : "Rejected by administrator");
        CareRequest saved = requests.save(request);
        audit.record(adminId, request.getPatientId(),
                body.approve() ? "RECORD_DELETION_APPROVED" : "RECORD_DELETION_REJECTED", null);
        return view(saved);
    }

    private RequestView view(CareRequest request) {
        UserAccount patient = users.findById(request.getPatientId()).orElse(null);
        UserAccount doctor = users.findById(request.getDoctorId()).orElse(null);
        boolean adminReview = requiresAdministratorReview(request);
        return new RequestView(request.getId(), request.getPatientId(),
                patient == null ? "Deleted account" : patient.getDisplayName(),
                patient == null ? null : patient.getAge(),
                request.getDoctorId(), adminReview ? "Administrator review"
                        : doctor == null ? "Deleted account" : doctor.getDisplayName(),
                request.getRecordId(), request.getRequestType(), request.getMessage(),
                request.getResponse(), request.getStatus(), request.getCreatedAt());
    }

    private boolean requiresAdministratorReview(CareRequest request) {
        return request.getRequestType().equals("PATIENT_PASSWORD_CHANGE")
                || request.getRequestType().equals("DOCTOR_PASSWORD_CHANGE")
                || request.getRequestType().equals("DOCTOR_PROFILE_CHANGE");
    }

    private boolean isPatientCareRequest(CareRequest request) {
        return java.util.Set.of("TREATMENT", "MEDICINE", "APPOINTMENT", "RECORD_REVIEW", "OTHER")
                .contains(request.getRequestType());
    }

    private AdminRequestView adminView(CareRequest request) {
        UserAccount target = users.findById(request.getPatientId()).orElse(null);
        UserAccount requester = users.findById(request.getDoctorId()).orElse(null);
        ProfileRequestData profile = request.getRequestType().equals("DOCTOR_PROFILE_CHANGE")
                ? decryptProfileRequest(request.getRequestDataEncrypted()) : null;
        return new AdminRequestView(request.getId(), request.getPatientId(),
                target == null ? "Deleted account" : target.getDisplayName(),
                target == null ? "UNKNOWN" : target.getRole().name(),
                request.getDoctorId(), requester == null ? "Deleted account" : requester.getDisplayName(),
                request.getRequestType(), request.getMessage(), request.getStatus(), request.getCreatedAt(), profile);
    }

    private void applyAdminRequest(CareRequest request) {
        UserAccount target = users.findById(request.getPatientId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Requested account no longer exists"));
        if (request.getRequestType().equals("PATIENT_PASSWORD_CHANGE")) {
            if (target.getRole() != Role.PATIENT || request.getRequestedPasswordHash() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid patient password request");
            }
            target.setPasswordHash(request.getRequestedPasswordHash());
        } else if (request.getRequestType().equals("DOCTOR_PASSWORD_CHANGE")) {
            if (target.getRole() != Role.DOCTOR || request.getRequestedPasswordHash() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid doctor password request");
            }
            target.setPasswordHash(request.getRequestedPasswordHash());
        } else if (request.getRequestType().equals("DOCTOR_PROFILE_CHANGE")) {
            if (target.getRole() != Role.DOCTOR) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Requested account is not a doctor");
            }
            ProfileRequestData profile = decryptProfileRequest(request.getRequestDataEncrypted());
            if (!profile.email().equalsIgnoreCase(target.getEmail())
                    && users.existsByEmailIgnoreCase(profile.email())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Requested email is already in use; reject the request and ask the doctor to resubmit");
            }
            target.setEmail(profile.email().trim().toLowerCase(Locale.ROOT));
            target.setDisplayName(profile.displayName().trim());
            target.setAge(profile.age());
            target.setMobileNumberEncrypted(storage.encryptText(profile.mobileNumber()));
            target.setNationalIdEncrypted(storage.encryptText(profile.nationalId()));
        }
        users.save(target);
    }

    private String encryptProfileRequest(ProfileRequestData data) {
        try {
            return storage.encryptText(objectMapper.writeValueAsString(data));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to store the requested profile change", exception);
        }
    }

    private ProfileRequestData decryptProfileRequest(String encrypted) {
        try {
            return objectMapper.readValue(storage.decryptText(encrypted), ProfileRequestData.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to read the requested profile change", exception);
        }
    }

    private void validatePassword(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password must not exceed BCrypt's 72-byte limit");
        }
    }

    private String nonEmptyMessage(String message, String fallback) {
        return message == null || message.isBlank() ? fallback : message.trim();
    }

    private Long actorId(Authentication authentication) {
        return Long.valueOf(authentication.getName());
    }

    private void requireRole(Long id, Role expected) {
        UserAccount user = users.findById(id).orElseThrow();
        if (user.getRole() != expected) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This operation requires " + expected);
        }
    }

    private void requireVerifiedDoctor(Long id) {
        UserAccount doctor = users.findById(id).orElseThrow();
        if (doctor.getRole() != Role.DOCTOR || !doctor.isVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verified doctor account required");
        }
    }
}
