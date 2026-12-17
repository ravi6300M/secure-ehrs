-- Run once against MySQL databases initialized before specialty and OP registration support.
ALTER TABLE users
    ADD COLUMN specialty VARCHAR(40) NULL AFTER display_name;

CREATE TABLE op_registrations (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    care_request_id BIGINT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_op_patient FOREIGN KEY (patient_id) REFERENCES users(id),
    CONSTRAINT fk_op_doctor FOREIGN KEY (doctor_id) REFERENCES users(id),
    INDEX idx_op_created (created_at)
);
