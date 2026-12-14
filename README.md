# Secure EHR: role-controlled access and experimental PPoS

This repository is a runnable **academic demonstrator**, not a clinical system or production blockchain. It uses synthetic data only. The prototype demonstrates patient consent, BCrypt/JWT authentication, AES-256-GCM encrypted off-chain record files, SHA-256 integrity commitments, and a persisted hash-linked ledger.

## What is implemented

- Spring Boot REST API and a role-aware browser workspace at `http://localhost:8080/`.
- Doctor self-registration and doctor-created patient profiles (including age). Doctors must receive administrator approval before signing in. Administrators can create doctors, manage accounts and patient records, and review doctor-submitted record deletion requests. Patients can sign in as soon as a doctor creates their account. The initial administrator is provisioned using environment variables.
- Short-lived signed JWTs; BCrypt password hashes; role and patient/doctor ownership checks.
- Patients can view their own profile and medical record summaries, including diagnosis, medicine, treatment duration, and billing, and request treatment or medicine support from a verified doctor. They can view and revoke doctor-access grants. Patient-facing record responses omit treatment plans, clinical notes, identifiers beyond their account ID, and ledger commitments.
- Verified doctors receive direct seven-day access to patients whose accounts they create. Administrators can grant verified doctors access to other patients for up to seven days. Doctors identify patients by account ID; the server checks an active creator or administrator grant on every operation. No bearer access token is shared. Doctors cannot delete records directly.
- Patient national IDs, mobile numbers, profile-change request data, record text, and PDF/JPEG/PNG test papers are encrypted at rest using AES-256-GCM. Each file is limited to 3 MB; only administrators and doctors with an active patient grant can upload or delete documents, while patients can download documents from their own records.
- Record metadata includes diagnosis, medicine used, encounter type, treatment duration, and billing. Insurance fields are not collected.
- Administrator account and record editors use structured forms. Administrators review doctor deletion requests and patient/doctor password or doctor-profile changes before they take effect.
- Medical content is AES-256-GCM encrypted to local files. The database and ledger retain metadata and a SHA-256 content commitment, not plaintext medical data. Record reads verify the content hash after decryption.
- A persistent, append-only-style hash chain records record-creation commitments; `/api/chain` validates its links and hashes. The administrator ledger view shows each transaction commitment, selected validator, previous-block hash, and block hash; clinical content remains off-chain.
- A small stake-weighted deterministic validator-selection experiment with configurable local validator weights.
- The role-aware blue hospital portal provides patient, doctor, and administrator sign-in entry points, plus doctor profile registration. All roles use the same authenticated login endpoint; the server determines each account's role and permissions. Patient records appear within the patient profile. Patients and doctors do not see the PPoS ledger, and its API is administrator-only. The browser never connects directly to MySQL; database credentials remain server-side.

## Architecture

```text
Browser UI (HTML/CSS/JS)
        | HTTPS in deployment; JSON + JWT + server-side patient grants
        v
Spring Boot API -> Security filter (BCrypt, JWT, role/ownership guards)
        |                 | patient consent + expiry/revocation
        |                 +--> JPA -> MySQL (users, grants, record metadata, blocks)
        +--> AES-GCM file store (encrypted record bytes, outside public ledger)
        +--> PPoS experiment -> SHA-256 hash-linked blocks (hashes/metadata only)
```

In the deployed system, object storage should replace local files and use a managed KMS/HSM. MySQL and storage must be private, backed up, access-controlled, and encrypted at rest. The browser demo retains its JWT in `localStorage`; replace this with a same-site, HttpOnly cookie/session-based design before real deployment.

## PPoS proposal and limitations

For each block candidate, the prototype sorts eligible validators by ID, sums their positive stake units, hashes a seed formed from height and transaction commitment, and maps the digest modulo total stake to one validator's stake interval. Selection is deterministic for reproducibility and selection probability is proportional to configured stake.

This is a **proposed academic toy selection rule**, not an established PPoS protocol and not a privacy-preserving consensus implementation. Validator identities and weights are public configuration; there are no zero-knowledge proofs, committee/threshold signatures, peer-to-peer consensus, Byzantine fault tolerance, slashing, Sybil resistance, finality protocol, validator key authentication, or protection against a malicious database administrator. Hash links detect accidental/tamper changes only if a trusted checkpoint exists; an attacker able to rewrite the database can recompute the chain. Do not describe this prototype as decentralized, production-secure, anonymous, or HIPAA-compliant.

## Windows 10 setup and run

Prerequisites: JDK 21+, Maven 3.9+, and optionally MySQL 8.0+. The project compiles for Java 21. Verify with:

```powershell
java -version
mvn -version
```

For VS Code debugging, install the Extension Pack for Java (including Debugger for Java), open **Run and Debug**, and select **Launch Secure EHR**. The workspace launch configuration starts `edu.ehr.SecureEhrApplication`.

The default `dev` profile uses a local H2 file database so you can run without MySQL. The application requires two explicit secrets; generate fresh local values and configure the bootstrap administrator from the project root:

```powershell
if (-not [Environment]::GetEnvironmentVariable("EHR_JWT_SECRET", "User") -or
    -not [Environment]::GetEnvironmentVariable("EHR_STORAGE_KEY", "User")) {
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    $jwtBytes = New-Object byte[] 48
    $storageBytes = New-Object byte[] 32
    $rng.GetBytes($jwtBytes)
    $rng.GetBytes($storageBytes)
    [Environment]::SetEnvironmentVariable("EHR_JWT_SECRET", [Convert]::ToBase64String($jwtBytes), "User")
    [Environment]::SetEnvironmentVariable("EHR_STORAGE_KEY", [Convert]::ToBase64String($storageBytes), "User")
}
$env:EHR_JWT_SECRET = [Environment]::GetEnvironmentVariable("EHR_JWT_SECRET", "User")
$env:EHR_STORAGE_KEY = [Environment]::GetEnvironmentVariable("EHR_STORAGE_KEY", "User")
$env:EHR_BOOTSTRAP_ADMIN_EMAIL = "admin@example.test"
$secureAdminPassword = Read-Host "Initial admin password (at least 16 characters)" -AsSecureString
$env:EHR_BOOTSTRAP_ADMIN_PASSWORD = (New-Object System.Net.NetworkCredential("", $secureAdminPassword)).Password
mvn spring-boot:run
```

Keep both secrets stable between restarts if you need to read existing records or validate existing JWTs. Protect them like passwords. Do not use the development defaults in deployment.

To provision the initial administrator, set `EHR_BOOTSTRAP_ADMIN_EMAIL` and `EHR_BOOTSTRAP_ADMIN_PASSWORD` (at least 16 characters) before starting. The bootstrap process creates this user once; it does not reset an existing admin password. Sign in through the browser UI with these credentials to open the Administrator space. Administrators can create and verify doctor accounts, manage accounts and patient records, and review record deletion requests. Verified doctors create patient profiles; patients and doctors cannot access the administrator-only ledger.

### Use MySQL

stop1. Install MySQL 8 and create a dedicated database account with privileges only on `secure_ehr`.
2. Run `src/main/resources/schema-mysql.sql` in MySQL Workbench or:

   ```powershell
   mysql -u root -p < src\main\resources\schema-mysql.sql
   ```

3. Configure credentials and TLS, then start with the MySQL profile:

   ```powershell
   $env:SPRING_PROFILES_ACTIVE = "mysql"
   $env:EHR_DB_URL = "jdbc:mysql://localhost:3306/secure_ehr?serverTimezone=UTC"
   $env:EHR_DB_USERNAME = Read-Host "MySQL username"
   $secureDbPassword = Read-Host "MySQL password" -AsSecureString
   $env:EHR_DB_PASSWORD = (New-Object System.Net.NetworkCredential("", $secureDbPassword)).Password
   $env:EHR_JWT_SECRET = [Environment]::GetEnvironmentVariable("EHR_JWT_SECRET", "User")
   $env:EHR_STORAGE_KEY = [Environment]::GetEnvironmentVariable("EHR_STORAGE_KEY", "User")
   $env:EHR_BOOTSTRAP_ADMIN_EMAIL = "admin@example.test"
   $secureAdminPassword = Read-Host "Initial admin password (at least 16 characters)" -AsSecureString
   $env:EHR_BOOTSTRAP_ADMIN_PASSWORD = (New-Object System.Net.NetworkCredential("", $secureAdminPassword)).Password
   mvn spring-boot:run
   ```

The JPA `update` setting is for this demonstrator only. Use reviewed versioned migrations for deployed environments. The SQL schema also documents provider, validator stake, and audit-log tables for later phases; only the users, records, grants, and block tables are currently used by the runnable slice.

## Test with PowerShell

Run tests:

```powershell
mvn test
```

Register a doctor (password must be at least 12 characters), approve the account as the bootstrap administrator, and have the verified doctor create the patient profile:

```powershell
$doctorBody = @{ email = "doctor.demo@example.test"; password = "DemoDoctor!234"; displayName = "Demo Doctor"; role = "DOCTOR" } | ConvertTo-Json
$doctor = Invoke-RestMethod -Method Post http://localhost:8080/api/auth/register `
  -ContentType "application/json" -Body $doctorBody
$admin = Invoke-RestMethod -Method Post http://localhost:8080/api/auth/login `
  -ContentType "application/json" -Body (@{ email = $env:EHR_BOOTSTRAP_ADMIN_EMAIL; password = $env:EHR_BOOTSTRAP_ADMIN_PASSWORD } | ConvertTo-Json)
$adminHeaders = @{ Authorization = "Bearer $($admin.accessToken)" }
Invoke-RestMethod -Method Post "http://localhost:8080/api/admin/doctors/$($doctor.userId)/verify" -Headers $adminHeaders
$doctor = Invoke-RestMethod -Method Post http://localhost:8080/api/auth/login -ContentType "application/json" -Body $doctorBody
$doctorHeaders = @{ Authorization = "Bearer $($doctor.accessToken)" }
$patient = Invoke-RestMethod -Method Post http://localhost:8080/api/doctor/patients `
  -Headers $doctorHeaders -ContentType "application/json" `
  -Body '{"email":"patient.demo@example.test","password":"PatientDemo!234","displayName":"Demo Patient","age":35}'
```

Doctor registration does not issue a sign-in token until an administrator approves the account. Replace the example account values with fresh values for local testing.

The doctor who creates a patient account receives automatic access to that patient's records for seven days. To authorize a different doctor, an administrator opens **Administration → Patient Records**, enters or selects the patient's account ID, loads their records, then enters the verified doctor's registered email and grant duration (1-168 hours). Grants are scoped to that patient and doctor; they expire automatically and can be revoked by the patient or administrator. Legacy patient-issued grants without recorded grant provenance are not accepted; an administrator must reauthorize those doctors.

After authorization, the doctor signs in and opens **Doctor → Patient records**, enters the same patient account ID, and selects **Load authorized records**. The API checks the active grant on each protected operation; a patient ID by itself does not confer access. If access has expired or been revoked, an administrator must issue a new grant. No bearer access token is shared:

```powershell
# The creating doctor has an automatic seven-day grant.
# For a different doctor, an administrator signs in and grants access:
$grant = Invoke-RestMethod -Method Post "http://localhost:8080/api/admin/patients/$($patient.userId)/grants" `
  -Headers $adminHeaders -ContentType "application/json" `
  -Body '{"doctorEmail":"doctor.demo@example.test","durationHours":168}'
Invoke-RestMethod -Method Post "http://localhost:8080/api/patients/$($patient.userId)/records" `
  -Headers $doctorHeaders -ContentType "application/json" `
  -Body '{"title":"Consultation","content":"Record details","disease":"Example condition","treatmentPlan":"Follow-up"}'
```

Only administrators can inspect the ledger. Patients see their own profile, diagnosis, medicine, treatment duration, costs, and downloadable documents. A patient ID alone is not authorization: doctors need their verified account and an active creator- or administrator-issued server-side grant.

## Project structure

```text
src/main/java/edu/ehr/
  SecureEhrApplication.java       Spring Boot entry point
  domain/                         JPA entities and role enum
  repo/                           Spring Data repositories
  security/                       JWT parsing, BCrypt, stateless security filter
  service/                        AES-GCM storage, grants, ledger, PPoS, hashing
  web/                            Authentication and EHR REST controllers
src/main/resources/
  application*.properties         H2/MySQL profiles and configuration
  schema-mysql.sql                MySQL relationships and additional phase tables
  static/                         Minimal Bootstrap-free browser demo
src/test/java/                    Focused encryption and PPoS tests
```

## API outline

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/auth/register` | Register an unverified doctor |
| POST | `/api/auth/login` | Authenticate verified account |
| GET | `/api/auth/profile` | Read the signed-in user's profile |
| POST | `/api/doctor/patients` | Verified doctor creates a patient profile |
| GET/PUT | `/api/doctor/patients/{id}` | View/update an authorized patient profile (JWT + active server-side grant) |
| POST | `/api/patients/{id}/records` | Verified doctor adds a record with an active patient grant |
| PUT | `/api/patients/{id}/records/{recordId}` | Doctor with grant or administrator updates record metadata |
| GET/POST | `/api/patients/{id}/records/{recordId}/attachments` | List or upload record attachments |
| GET/DELETE | `/api/patients/{id}/records/{recordId}/attachments/{attachmentId}` | Download an attachment or remove it as an authorized doctor/admin |
| GET | `/api/patients/{id}/records` | Patient views own summaries; doctor needs JWT + active server-side grant |
| GET | `/api/patients/{id}/records/{recordId}` | Read patient summary or authorized clinical details |
| POST | `/api/patients/{id}/requests` | Patient sends treatment or medicine support request |
| GET | `/api/doctor/requests` | Doctor views assigned patient care requests |
| PUT | `/api/doctor/requests/{requestId}` | Doctor responds to a patient request |
| POST | `/api/patients/{id}/records/{recordId}/deletion-requests` | Doctor requests record deletion |
| POST | `/api/patients/{id}/password-requests` | Patient requests an administrator-approved password change |
| POST | `/api/doctor/patients/{id}/password-requests` | Doctor requests an approved password change for an authorized patient |
| POST | `/api/doctor/profile-requests` | Doctor requests administrator approval for profile changes |
| POST | `/api/doctor/password-requests` | Doctor requests an administrator-approved password change |
| GET/POST | `/api/admin/requests` and `/api/admin/requests/{id}/decision` | Administrator reviews and decides password/profile requests |
| GET | `/api/admin/deletion-requests` | Administrator reviews pending deletion requests |
| POST | `/api/admin/deletion-requests/{requestId}/decision` | Administrator approves or rejects deletion |
| POST | `/api/patients/{id}/grants` | Patient grant creation is disabled; only the creating doctor receives automatic access |
| GET | `/api/patients/{id}/grants` | Patient reviews grants |
| DELETE | `/api/patients/{id}/grants/{grantId}` | Patient revokes grant |
| POST/GET/DELETE | `/api/admin/patients/{id}/grants` | Administrator creates, lists, and revokes patient-specific doctor grants |
| GET | `/api/patients/{id}/access-history` | Patient reviews recent successful access events |
| POST | `/api/admin/doctors/{doctorId}/verify` | Administrator verifies a provider |
| GET | `/api/admin/users` | Administrator lists user accounts |
| POST | `/api/admin/users` | Administrator creates a doctor account |
| GET/POST | `/api/admin/patients/{id}/records` | Administrator views or adds patient records |
| GET | `/api/chain` | Administrator validates and inspects the hash-linked ledger |

## Phases / next work

1. Install JDK/Maven/MySQL and configure secrets as above.
2. Create the Maven Spring Boot project represented by this repository.
3. Use H2 for local evaluation or initialize MySQL using the provided schema.
4. Auth supports patient and doctor accounts; hospital/admin lifecycle and secure admin verification remain deployment work.
5. The single-page demo includes patient, doctor, and administrator workspaces for the available API workflows; it remains an academic interface, not a production EHR dashboard.
6. Patient record text and uploaded PDF/JPEG/PNG documents are encrypted off-chain. Uploads are restricted by file extension, declared MIME type, and file signature; malware scanning and external object storage remain deployment work.
7. Patient-controlled doctor grants support expiry and revocation.
8. A custom SHA-256 linked ledger persists record commitments.
9. A deterministic stake-weighted PPoS selection experiment is implemented and explicitly not a privacy protocol.
10. Record creation writes a content commitment into the ledger.
11. BCrypt, HMAC-signed JWT, AES-GCM, access-control checks, and focused unit tests are included; add threat modeling, dependency scanning, penetration testing, key rotation, backups, and access/audit event completeness before deployment.
12. Run via Maven and the browser UI; use synthetic data only.

## Important safety and deployment notes

- Never put actual record contents or direct identifiers on a public blockchain. Even hashes can leak information when inputs have low entropy; this demo includes a database record ID in an event commitment and is suitable only for synthetic examples.
- Configure strong independent secrets, TLS, secure secret storage, least-privilege DB accounts, rate limits, lockouts, CSRF-appropriate browser authentication, security headers, audit retention, and monitoring before any real use.
- Patient authorization is server-side, time-limited, and revocable. A patient ID alone never grants clinical access.
- This is not medical advice software, not a certified EHR, and not suitable for real patient data.
