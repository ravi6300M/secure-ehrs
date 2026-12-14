package edu.ehr.web;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ehr.domain.MedicalRecord;
import edu.ehr.domain.AccessGrant;
import edu.ehr.domain.Role;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.CareRequestRepository;
import edu.ehr.repo.MedicalAttachmentRepository;
import edu.ehr.repo.UserAccountRepository;
import edu.ehr.security.JwtService;
import edu.ehr.service.AccessService;
import edu.ehr.service.EhrService;
import edu.ehr.service.RecordStorage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:sensitive-workflows;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "ehr.jwt.secret=sensitive-workflow-test-signing-secret-with-at-least-32-bytes",
        "ehr.storage.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "ehr.storage.directory=target/sensitive-workflow-records",
        "ehr.bootstrap.admin-email=sensitive-admin@example.test",
        "ehr.bootstrap.admin-password=SensitiveAdmin!Password123"
})
@AutoConfigureMockMvc
class SensitiveWorkflowTest {
    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private JwtService jwt;
    @Autowired private AccessService access;
    @Autowired private EhrService ehr;
    @Autowired private PasswordEncoder passwords;
    @Autowired private RecordStorage storage;
    @Autowired private MedicalAttachmentRepository attachments;
    @Autowired private CareRequestRepository careRequests;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void attachmentPermissionsAndEncryptedStorageAreEnforced() throws Exception {
        UserAccount doctor = account(Role.DOCTOR, "Upload Doctor");
        doctor.setVerified(true);
        users.save(doctor);
        UserAccount patient = account(Role.PATIENT, "Upload Patient");
        users.save(patient);
        UserAccount otherPatient = account(Role.PATIENT, "Other Patient");
        users.save(otherPatient);
        MedicalRecord record = ehr.add(patient.getId(), doctor.getId(), "Blood test",
                "Clinical test record", "Example diagnosis", "Review results");
        String doctorToken = jwt.issue(doctor);
        String patientToken = jwt.issue(patient);
        String otherToken = jwt.issue(otherPatient);
        access.create(patient.getId(), doctor.getEmail(), 24, AccessGrant.Source.ADMINISTRATOR);
        byte[] pdf = "%PDF-1.4\nsample test document".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        MockMultipartFile file = new MockMultipartFile("file", "blood-test.pdf", "application/pdf", pdf);

        MvcResult result = mvc.perform(multipart("/api/patients/{patientId}/records/{recordId}/attachments",
                                patient.getId(), record.getId())
                        .file(file)
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("blood-test.pdf"))
                .andReturn();
        long attachmentId = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asLong();
        var stored = attachments.findById(attachmentId).orElseThrow();
        byte[] encryptedFile = Files.readAllBytes(Path.of("target/sensitive-workflow-records",
                stored.getStorageKey() + ".enc"));
        assertNotEquals(new String(pdf, java.nio.charset.StandardCharsets.US_ASCII),
                new String(encryptedFile, java.nio.charset.StandardCharsets.US_ASCII));

        mvc.perform(get("/api/patients/{patientId}/records/{recordId}/attachments/{attachmentId}",
                                patient.getId(), record.getId(), attachmentId)
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andExpect(resultResponse -> assertArrayEquals(pdf,
                        resultResponse.getResponse().getContentAsByteArray()));
        mvc.perform(get("/api/patients/{patientId}/records/{recordId}/attachments",
                                patient.getId(), record.getId())
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isForbidden());

        MockMultipartFile invalid = new MockMultipartFile("file", "spoof.pdf", "application/pdf",
                "not a pdf".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        mvc.perform(multipart("/api/patients/{patientId}/records/{recordId}/attachments",
                                patient.getId(), record.getId())
                        .file(invalid)
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void passwordAndDoctorProfileChangesRequireAdministratorApproval() throws Exception {
        UserAccount admin = users.findByEmailIgnoreCase("sensitive-admin@example.test").orElseThrow();
        UserAccount patient = account(Role.PATIENT, "Password Patient");
        users.save(patient);
        UserAccount doctor = account(Role.DOCTOR, "Profile Doctor");
        doctor.setVerified(true);
        users.save(doctor);
        String adminToken = jwt.issue(admin);
        String patientToken = jwt.issue(patient);
        String doctorToken = jwt.issue(doctor);

        MvcResult patientRequest = mvc.perform(post("/api/patients/{patientId}/password-requests", patient.getId())
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"password":"NewPatientPassword!123","message":"Please update my password"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long patientRequestId = objectMapper.readTree(patientRequest.getResponse().getContentAsString())
                .get("id").asLong();
        assertTrue(careRequests.findById(patientRequestId).orElseThrow()
                .getRequestedPasswordHash().startsWith("$2"));

        MvcResult profileRequest = mvc.perform(post("/api/doctor/profile-requests")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"profile-doctor@example.test","displayName":"Updated Doctor","age":42,
                                 "mobileNumber":"5551234567","nationalId":"NATIONAL-123456"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long profileRequestId = objectMapper.readTree(profileRequest.getResponse().getContentAsString())
                .get("id").asLong();

        mvc.perform(get("/api/admin/requests").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].requestedPasswordHash").doesNotExist());
        decide(adminToken, patientRequestId);
        decide(adminToken, profileRequestId);

        assertTrue(passwords.matches("NewPatientPassword!123",
                users.findById(patient.getId()).orElseThrow().getPasswordHash()));
        UserAccount updatedDoctor = users.findById(doctor.getId()).orElseThrow();
        assertEquals("profile-doctor@example.test", updatedDoctor.getEmail());
        assertEquals("Updated Doctor", updatedDoctor.getDisplayName());
        assertNotEquals("NATIONAL-123456", updatedDoctor.getNationalIdEncrypted());
        assertEquals("NATIONAL-123456", storage.decryptText(updatedDoctor.getNationalIdEncrypted()));
    }

    private void decide(String adminToken, long requestId) throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/admin/requests/{requestId}/decision", requestId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    private UserAccount account(Role role, String displayName) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@example.test";
        return users.save(new UserAccount(email, passwords.encode("InitialPassword!123"),
                displayName, role));
    }
}
