package edu.ehr.domain;

public enum DoctorSpecialty {
    GENERAL_PRACTICE("General practice"),
    FAMILY_MEDICINE("Family medicine"),
    INTERNAL_MEDICINE("Internal medicine"),
    EMERGENCY_MEDICINE("Emergency medicine"),
    ORTHOPEDICS("Orthopedics"),
    CARDIOLOGY("Cardiology"),
    PEDIATRICS("Pediatrics"),
    DERMATOLOGY("Dermatology"),
    GYNECOLOGY("Gynecology"),
    NEUROLOGY("Neurology"),
    ENT("Ear, nose and throat (ENT)"),
    OPHTHALMOLOGY("Ophthalmology"),
    PSYCHIATRY("Psychiatry"),
    DENTISTRY("Dentistry"),
    UROLOGY("Urology"),
    ONCOLOGY("Oncology"),
    RADIOLOGY("Radiology"),
    INFECTIOUS_DISEASE("Infectious disease"),
    HEMATOLOGY("Hematology"),
    RHEUMATOLOGY("Rheumatology"),
    ENDOCRINOLOGY("Endocrinology"),
    GASTROENTEROLOGY("Gastroenterology"),
    PULMONOLOGY("Pulmonology"),
    NEPHROLOGY("Nephrology"),
    SURGERY("General surgery"),
    PLASTIC_SURGERY("Plastic surgery"),
    VASCULAR_SURGERY("Vascular surgery"),
    SPORTS_MEDICINE("Sports medicine"),
    CRITICAL_CARE("Critical care"),
    GERIATRICS("Geriatrics"),
    PALLIATIVE_CARE("Palliative care"),
    SLEEP_MEDICINE("Sleep medicine"),
    ANESTHESIOLOGY("Anesthesiology"),
    PHYSIOTHERAPY("Physiotherapy"),
    OTHER("Other specialty");

    private final String label;

    DoctorSpecialty(String label) { this.label = label; }

    public String label() { return label; }
}
