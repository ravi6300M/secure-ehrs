package edu.ehr.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.hamcrest.Matchers.nullValue;
import jakarta.servlet.http.Cookie;

import edu.ehr.repo.UserAccountRepository;
import edu.ehr.repo.MedicalRecordRepository;
import edu.ehr.repo.AccessGrantRepository;
import edu.ehr.repo.AccessLogRepository;
import edu.ehr.repo.CareRequestRepository;
import edu.ehr.security.JwtService;
import edu.ehr.domain.UserAccount;
import edu.ehr.domain.AccessGrant;
import edu.ehr.domain.Role;
import edu.ehr.service.RecordStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:admin-workflow;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "ehr.jwt.secret=admin-workflow-test-signing-secret-with-at-least-32-bytes",
        "ehr.storage.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "ehr.storage.directory=target/admin-workflow-test-records",
        "ehr.bootstrap.admin-email=admin-workflow@example.test",
        "ehr.bootstrap.admin-password=AdminWorkflow!Password123"
})
@AutoConfigureMockMvc
class AdminControllerTest {
    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserAccountRepository users;

    @Autowired
    private JwtService jwt;

    @Autowired
    private AccessGrantRepository grants;

    @Autowired
    private AccessLogRepository accessLogs;

    @Autowired
    private CareRequestRepository careRequests;

    @Autowired
    private MedicalRecordRepository records;

    @Autowired
    private RecordStorage storage;

    private String adminToken;

    @BeforeEach
    void setUp() {
        adminToken = jwt.issue(users.findByEmailIgnoreCase("admin-workflow@example.test").orElseThrow());
    }

    @Test
    void administratorCanCreateAndVerifyAccountsButCannotGrantAdminRole() throws Exception {
        mvc.perform(post("/api/auth/register")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .header("X-XSRF-TOKEN", "test-csrf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"self-registered-doctor@example.test",
                                 "password":"SelfRegistered!Doctor123","displayName":"Self Registered Doctor",
                                 "role":"DOCTOR"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
        mvc.perform(post("/api/auth/login")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .header("X-XSRF-TOKEN", "test-csrf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"self-registered-doctor@example.test",
                                 "password":"SelfRegistered!Doctor123"}
                                """))
                .andExpect(status().isForbidden());
        UserAccount selfRegisteredDoctor = users.findByEmailIgnoreCase("self-registered-doctor@example.test")
                .orElseThrow();
        selfRegisteredDoctor.setVerified(true);
        users.save(selfRegisteredDoctor);
        mvc.perform(post("/api/auth/login")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .header("X-XSRF-TOKEN", "test-csrf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"self-registered-doctor@example.test",
                                 "password":"SelfRegistered!Doctor123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Set-Cookie", org.hamcrest.Matchers.containsString("HttpOnly")));

        mvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"managed-patient@example.test","password":"PatientPassword!123",
                                 "displayName":"Managed Patient","role":"PATIENT"}
                                """))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();

        mvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"managed-doctor@example.test","password":"DoctorPassword!123",
                                 "displayName":"Managed Doctor","role":"DOCTOR"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("DOCTOR"))
                .andExpect(jsonPath("$.verified").value(false));

        Long doctorId = users.findByEmailIgnoreCase("managed-doctor@example.test").orElseThrow().getId();
        mvc.perform(post("/api/admin/doctors/{doctorId}/verify", doctorId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        UserAccount doctor = users.findById(doctorId).orElseThrow();
        assertTrue(users.findById(doctorId).orElseThrow().isVerified());

        mvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"another-admin@example.test","password":"AdminPassword!123",
                                 "displayName":"Not Allowed","role":"ADMIN"}
                                """))
                .andExpect(status().isBadRequest());

        String doctorToken = jwt.issue(users.findById(doctorId).orElseThrow());
        mvc.perform(post("/api/doctor/patients")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"managed-patient@example.test","password":"PatientPassword!123",
                                 "displayName":"Managed Patient","age":35,"mobileNumber":"5551234567",
                                 "nationalId":"NATIONAL-123456"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("PATIENT"))
                .andExpect(jsonPath("$.age").value(35))
                .andExpect(jsonPath("$.mobileNumber").value("5551234567"))
                .andExpect(jsonPath("$.nationalId").value("NATIONAL-123456"))
                .andExpect(jsonPath("$.verified").value(true));

        Long patientId = users.findByEmailIgnoreCase("managed-patient@example.test").orElseThrow().getId();
        AccessGrant creatorGrant = grants.findByPatient_IdAndDoctor_IdAndRevokedAtIsNullAndExpiresAtAfter(
                        patientId, doctorId, java.time.Instant.now()).stream()
                .filter(grant -> grant.getSource() == AccessGrant.Source.CREATOR_DOCTOR)
                .findFirst().orElseThrow();
        assertTrue(creatorGrant.getExpiresAt().isAfter(java.time.Instant.now().plus(java.time.Duration.ofDays(6))));
        assertTrue(creatorGrant.getExpiresAt().isBefore(java.time.Instant.now().plus(java.time.Duration.ofDays(8))));
        assertTrue(!users.findById(patientId).orElseThrow().getNationalIdEncrypted().contains("NATIONAL-123456"));
        mvc.perform(get("/api/admin/users/{userId}", patientId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(patientId))
                .andExpect(jsonPath("$.age").value(35));
        mvc.perform(post("/api/auth/login")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .header("X-XSRF-TOKEN", "test-csrf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"managed-patient@example.test","password":"PatientPassword!123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
        String patientToken = jwt.issue(users.findById(patientId).orElseThrow());
        mvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/chain").header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/patients/{patientId}/requests", patientId)
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"MEDICINE","doctorEmail":"managed-doctor@example.test",
                                 "message":"I would like to discuss my medicine needs."}
                                """))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/doctor/requests").header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].patientAge").value(35))
                .andExpect(jsonPath("$[0].type").value("MEDICINE"));

        UserAccount ungrantedDoctor = users.save(new edu.ehr.domain.UserAccount(
                "ungranted-doctor@example.test", "unused-hash", "Unapproved Doctor",
                edu.ehr.domain.Role.DOCTOR));
        ungrantedDoctor.setVerified(true);
        users.save(ungrantedDoctor);
        mvc.perform(get("/api/patients/{patientId}/records", patientId)
                        .header("Authorization", "Bearer " + jwt.issue(ungrantedDoctor)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/patients/{patientId}/grants", patientId)
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"doctorEmail":"ungranted-doctor@example.test","durationHours":24}
                                """))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/patients/{patientId}/grants", patientId)
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"doctorEmail":"managed-doctor@example.test","durationHours":24}
                                """))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/patients/{patientId}/grants", patientId)
                        .header("Authorization", "Bearer " + jwt.issue(ungrantedDoctor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"doctorEmail":"managed-doctor@example.test","durationHours":24}
                                """))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/patients/{patientId}/grants", patientId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"doctorEmail":"ungranted-doctor@example.test","durationHours":24}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.patientId").value(patientId))
                .andExpect(jsonPath("$.doctorEmail").value("ungranted-doctor@example.test"))
                .andExpect(jsonPath("$.source").value("ADMINISTRATOR"))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
        mvc.perform(get("/api/admin/patients/{patientId}/grants", patientId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].doctorEmail").value("ungranted-doctor@example.test"));
        long grantId = grants.findByPatientIdOrderByCreatedAtDesc(patientId).get(0).getId();
        mvc.perform(get("/api/patients/{patientId}/records", patientId)
                        .header("Authorization", "Bearer " + jwt.issue(ungrantedDoctor)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/patients/{patientId}/records", patientId)
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Consultation","content":"Patient clinical details",
                                 "disease":"Example condition","treatmentPlan":"Follow-up",
                                 "medicineUsed":"Medicine A",
                                 "encounterType":"IP","treatmentDays":4,"billNumber":"BILL-44",
                                 "billAmount":125.50}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.patientId").value(patientId))
                .andExpect(jsonPath("$.encounterType").value("IP"))
                .andExpect(jsonPath("$.billAmount").value(125.50))
                .andExpect(jsonPath("$.medicineUsed").value("Medicine A"));
        Long recordId = records.findByPatientIdOrderByCreatedAtDesc(patientId).get(0).getId();
        var storedRecord = records.findById(recordId).orElseThrow();
        assertTrue(!storedRecord.getMedicineUsedEncrypted().contains("Medicine A"));
        org.junit.jupiter.api.Assertions.assertEquals("Medicine A",
                storage.decryptText(storedRecord.getMedicineUsedEncrypted()));
        mvc.perform(get("/api/patients/{patientId}/records", patientId)
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].medicineUsed").value("Medicine A"));
        mvc.perform(put("/api/patients/{patientId}/records/{recordId}", patientId, recordId)
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Updated Consultation","content":"Updated clinical details",
                                 "disease":"Updated condition","treatmentPlan":"Revised plan",
                                 "medicineUsed":"Medicine B","encounterType":"OP","treatmentDays":2,
                                 "billNumber":"BILL-45","billAmount":130.00}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Updated Consultation"))
                .andExpect(jsonPath("$.disease").value("Updated condition"));
        mvc.perform(put("/api/doctor/patients/{patientId}", patientId)
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"displayName":"Managed Patient Updated","age":36,
                                 "mobileNumber":"5559876543","nationalId":"NATIONAL-654321"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Managed Patient Updated"))
                .andExpect(jsonPath("$.nationalId").value("NATIONAL-654321"));
        mvc.perform(get("/api/patients/{patientId}/records/{recordId}", patientId, recordId)
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientName").value("Managed Patient Updated"))
                .andExpect(jsonPath("$.patientAge").value(36))
                .andExpect(jsonPath("$.disease").value("Updated condition"))
                .andExpect(jsonPath("$.content").value(nullValue()))
                .andExpect(jsonPath("$.contentHash").value(nullValue()))
                .andExpect(jsonPath("$.treatmentPlan").value(nullValue()))
                .andExpect(jsonPath("$.billAmount").value(130.00))
                .andExpect(jsonPath("$.medicineUsed").value("Medicine B"))
                .andExpect(jsonPath("$.patientNationalId").value(nullValue()));
        mvc.perform(put("/api/patients/{patientId}/records/{recordId}", patientId, recordId)
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Not allowed","content":"Patient cannot edit",
                                 "disease":"Example condition"}
                                """))
                .andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/patients/{patientId}/records/{recordId}", patientId, recordId)
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isForbidden());
        String requestResponse = mvc.perform(post(
                        "/api/patients/{patientId}/records/{recordId}/deletion-requests", patientId, recordId)
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long deletionRequestId = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(requestResponse).get("id").asLong();
        mvc.perform(post("/api/admin/deletion-requests/{requestId}/decision", deletionRequestId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        mvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isNotEmpty());
        mvc.perform(get("/api/chain").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.blocks").isNotEmpty())
                .andExpect(jsonPath("$.blocks[0].transactionHash").isNotEmpty())
                .andExpect(jsonPath("$.blocks[0].validatorId").isNotEmpty())
                .andExpect(jsonPath("$.blocks[0].blockHash").isNotEmpty());
        mvc.perform(get("/api/chain").header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/chain").header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/admin/patients/{patientId}/grants/{grantId}", patientId, grantId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/patients/{patientId}/records", patientId)
                        .header("Authorization", "Bearer " + jwt.issue(ungrantedDoctor)))
                .andExpect(status().isForbidden());
    }

    @Test
    void browserAuthenticationUsesHttpOnlyCookieAndCookieWritesRequireCsrf() throws Exception {
        var login = mvc.perform(post("/api/auth/login")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .header("X-XSRF-TOKEN", "test-csrf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin-workflow@example.test\",\"password\":\"AdminWorkflow!Password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Set-Cookie", org.hamcrest.Matchers.allOf(
                                org.hamcrest.Matchers.containsString("HttpOnly"),
                                org.hamcrest.Matchers.containsString("SameSite=Strict"))))
                .andReturn();
        String cookieValue = login.getResponse().getHeader("Set-Cookie").split(";", 2)[0].split("=", 2)[1];
        Cookie authCookie = new Cookie("EHR_AUTH", cookieValue);
        mvc.perform(get("/api/auth/profile").cookie(authCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
        mvc.perform(post("/api/admin/users").cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/users").cookie(authCookie)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .header("X-XSRF-TOKEN", "test-csrf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deletingPatientAfterTheySendRequestCleansAuditLogsTransactionally() throws Exception {
        UserAccount patient = users.save(new UserAccount("delete-after-request@example.test",
                "unused-hash", "Delete After Request", Role.PATIENT));
        UserAccount doctor = users.save(new UserAccount("request-doctor@example.test",
                "unused-hash", "Request Doctor", Role.DOCTOR));
        doctor.setVerified(true);
        users.save(doctor);
        String patientToken = jwt.issue(patient);
        mvc.perform(post("/api/patients/{patientId}/requests", patient.getId())
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"MEDICINE","doctorEmail":"request-doctor@example.test",
                                 "message":"Please review my medicine needs."}
                                """))
                .andExpect(status().isCreated());

        assertTrue(!accessLogs.findTop100ByPatientIdOrderByCreatedAtDesc(patient.getId()).isEmpty());
        assertTrue(!careRequests.findByPatientIdOrDoctorId(patient.getId(), patient.getId()).isEmpty());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/admin/users/{userId}", patient.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        assertTrue(!users.existsById(patient.getId()));
        assertTrue(accessLogs.findTop100ByPatientIdOrderByCreatedAtDesc(patient.getId()).isEmpty());
        assertTrue(careRequests.findByPatientIdOrDoctorId(patient.getId(), patient.getId()).isEmpty());
    }

}
