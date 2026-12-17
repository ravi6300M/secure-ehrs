-- Run once against existing MySQL databases before starting the updated app.
ALTER TABLE medical_records
    ADD COLUMN record_type VARCHAR(32) NOT NULL DEFAULT 'GENERAL' AFTER title;
