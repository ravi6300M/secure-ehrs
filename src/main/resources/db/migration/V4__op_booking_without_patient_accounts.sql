-- Run once on databases that already contain the V3 OP registration table.
-- Legacy patient_id and care_request_id columns remain nullable for safe migration; new OP bookings do not use them.
ALTER TABLE op_registrations
    MODIFY COLUMN patient_id BIGINT NULL,
    MODIFY COLUMN care_request_id BIGINT NULL,
    ADD COLUMN patient_name_encrypted VARCHAR(2048) NULL,
    ADD COLUMN email_encrypted VARCHAR(2048) NULL,
    ADD COLUMN mobile_number_encrypted VARCHAR(2048) NULL,
    ADD COLUMN age INT NULL,
    ADD COLUMN requested_date DATE NULL,
    ADD COLUMN treatment_request_encrypted VARCHAR(4096) NULL,
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN doctor_response_encrypted VARCHAR(4096) NULL,
    ADD COLUMN sms_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    ADD INDEX idx_op_doctor (doctor_id, created_at);
