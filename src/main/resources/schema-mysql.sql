CREATE DATABASE IF NOT EXISTS secure_ehr CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE secure_ehr;

CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    specialty VARCHAR(40) NULL,
    role VARCHAR(20) NOT NULL,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    age INT NULL,
    mobile_number_encrypted VARCHAR(256) NULL,
    national_id_encrypted VARCHAR(512) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CHECK (role IN ('PATIENT', 'DOCTOR', 'HOSPITAL', 'ADMIN'))
);

CREATE TABLE IF NOT EXISTS hospitals (
    user_id BIGINT NOT NULL PRIMARY KEY,
    legal_name VARCHAR(180) NOT NULL,
    registration_number VARCHAR(100) NOT NULL UNIQUE,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_hospital_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS administrators (
    user_id BIGINT NOT NULL PRIMARY KEY,
    privilege_level VARCHAR(30) NOT NULL DEFAULT 'SYSTEM_ADMIN',
    CONSTRAINT fk_admin_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS medical_records (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    patient_id BIGINT NOT NULL,
    created_by BIGINT NOT NULL,
    storage_key VARCHAR(80) NOT NULL UNIQUE,
    content_hash CHAR(64) NOT NULL,
    title VARCHAR(120) NOT NULL,
    record_type VARCHAR(32) NOT NULL DEFAULT 'GENERAL',
    disease VARCHAR(160) NULL,
    treatment_plan VARCHAR(1000) NULL,
    medicine_used_encrypted VARCHAR(4096) NULL,
    encounter_type VARCHAR(2) NULL,
    treatment_days INT NULL,
    bill_number VARCHAR(80) NULL,
    bill_amount DECIMAL(12,2) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_records_patient FOREIGN KEY (patient_id) REFERENCES users(id),
    CONSTRAINT fk_records_author FOREIGN KEY (created_by) REFERENCES users(id),
    INDEX idx_records_patient (patient_id, created_at)
);

CREATE TABLE IF NOT EXISTS op_registrations (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    doctor_id BIGINT NOT NULL,
    patient_name_encrypted VARCHAR(2048) NOT NULL,
    email_encrypted VARCHAR(2048) NULL,
    mobile_number_encrypted VARCHAR(2048) NOT NULL,
    age INT NOT NULL,
    requested_date DATE NOT NULL,
    requested_time TIME NOT NULL,
    treatment_type VARCHAR(40) NOT NULL,
    treatment_request_encrypted VARCHAR(4096) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    doctor_response_encrypted VARCHAR(4096) NULL,
    sms_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_op_doctor FOREIGN KEY (doctor_id) REFERENCES users(id),
    INDEX idx_op_created (created_at),
    INDEX idx_op_doctor (doctor_id, created_at)
);

CREATE TABLE IF NOT EXISTS medical_attachments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    record_id BIGINT NOT NULL,
    created_by BIGINT NOT NULL,
    storage_key VARCHAR(80) NOT NULL UNIQUE,
    original_name VARCHAR(180) NOT NULL,
    content_type VARCHAR(80) NOT NULL,
    size_bytes BIGINT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_attachment_record FOREIGN KEY (record_id) REFERENCES medical_records(id),
    CONSTRAINT fk_attachment_author FOREIGN KEY (created_by) REFERENCES users(id),
    INDEX idx_attachments_record (record_id, created_at)
);

CREATE TABLE IF NOT EXISTS care_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    record_id BIGINT NULL,
    request_type VARCHAR(30) NOT NULL,
    message VARCHAR(1200) NOT NULL,
    response VARCHAR(1200) NULL,
    request_data_encrypted VARCHAR(4096) NULL,
    requested_password_hash VARCHAR(100) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_care_requests_patient (patient_id, created_at),
    INDEX idx_care_requests_doctor (doctor_id, created_at),
    INDEX idx_care_requests_status (status, created_at)
);

CREATE TABLE IF NOT EXISTS access_grants (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    token_hash CHAR(64) NOT NULL UNIQUE,
    grant_source VARCHAR(24) NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    revoked_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_grants_patient FOREIGN KEY (patient_id) REFERENCES users(id),
    CONSTRAINT fk_grants_doctor FOREIGN KEY (doctor_id) REFERENCES users(id),
    INDEX idx_grants_patient (patient_id, created_at),
    INDEX idx_grants_token (token_hash)
);

CREATE TABLE IF NOT EXISTS blockchain_blocks (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    height BIGINT NOT NULL UNIQUE,
    previous_hash CHAR(64) NOT NULL,
    transaction_hash CHAR(64) NOT NULL,
    block_hash CHAR(64) NOT NULL UNIQUE,
    validator_id VARCHAR(80) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    INDEX idx_blocks_height (height)
);

CREATE TABLE IF NOT EXISTS blockchain_transactions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    block_height BIGINT NOT NULL,
    transaction_type VARCHAR(40) NOT NULL,
    metadata_hash CHAR(64) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_transaction_block FOREIGN KEY (block_height) REFERENCES blockchain_blocks(height),
    INDEX idx_transaction_block (block_height)
);

CREATE TABLE IF NOT EXISTS validators (
    validator_id VARCHAR(80) NOT NULL PRIMARY KEY,
    user_id BIGINT NULL,
    public_key VARCHAR(256) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_validator_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS validator_stakes (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    validator_id VARCHAR(80) NOT NULL UNIQUE,
    stake_units BIGINT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    public_key VARCHAR(256) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_stake_validator FOREIGN KEY (validator_id) REFERENCES validators(validator_id),
    CHECK (stake_units >= 0)
);

CREATE TABLE IF NOT EXISTS access_logs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    actor_id BIGINT NULL,
    patient_id BIGINT NULL,
    action VARCHAR(80) NOT NULL,
    outcome VARCHAR(20) NOT NULL,
    event_hash CHAR(64) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_audit_actor FOREIGN KEY (actor_id) REFERENCES users(id),
    CONSTRAINT fk_audit_patient FOREIGN KEY (patient_id) REFERENCES users(id),
    INDEX idx_access_logs_actor (actor_id, created_at),
    INDEX idx_access_logs_patient (patient_id, created_at)
);

-- Insert synthetic non-clinical demo accounts only after choosing local passwords.
-- Account registration through /api/auth/register uses BCrypt and is preferred.
