-- Run once after V4 to add OP appointment time and specialty-based treatment routing.
ALTER TABLE op_registrations
    ADD COLUMN requested_time TIME NULL,
    ADD COLUMN treatment_type VARCHAR(40) NULL;
