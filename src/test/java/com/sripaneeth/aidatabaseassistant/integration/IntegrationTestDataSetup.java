package com.sripaneeth.aidatabaseassistant.integration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class IntegrationTestDataSetup {

    private final JdbcTemplate jdbcTemplate;

    public IntegrationTestDataSetup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    
    public void cleanAndSeedDatabase() {
        String databaseName = jdbcTemplate.queryForObject(
            "SELECT DATABASE()",
            String.class
        );
        
        if (!"healthcare_test_db".equals(databaseName)) {
            throw new IllegalStateException(
                "Database cleanup is restricted to healthcare_test_db"
            );
        }
        
        // Disable foreign key checks for clean truncation/deletion
        jdbcTemplate.execute("SET FOREIGN_KEY_CHECKS = 0;");

        jdbcTemplate.execute("DELETE FROM prescriptions;");
        jdbcTemplate.execute("DELETE FROM billing;");
        jdbcTemplate.execute("DELETE FROM admissions;");
        jdbcTemplate.execute("DELETE FROM appointments;");
        jdbcTemplate.execute("DELETE FROM rooms;");
        jdbcTemplate.execute("DELETE FROM doctors;");
        jdbcTemplate.execute("DELETE FROM departments;");
        jdbcTemplate.execute("DELETE FROM medications;");
        jdbcTemplate.execute("DELETE FROM insurance_providers;");
        jdbcTemplate.execute("DELETE FROM patients;");

        // 1. Departments
        jdbcTemplate.execute("""
            INSERT INTO departments (dept_id, dept_name, head_doctor_id, floor_number) VALUES
            (1, 'Cardiology', NULL, 2),
            (2, 'Neurology', NULL, 3),
            (3, 'Orthopedics', NULL, 1),
            (4, 'Pediatrics', NULL, 4),
            (5, 'Oncology', NULL, 5);
        """);

        // 2. Rooms
        jdbcTemplate.execute("""
            INSERT INTO rooms (room_id, room_number, room_type, daily_rate, dept_id) VALUES
            (1, 'C-101', 'ICU', 250.00, 1),
            (2, 'C-102', 'GENERAL', 150.00, 1),
            (3, 'N-201', 'PRIVATE', 300.00, 2),
            (4, 'O-301', 'SEMI-PRIVATE', 180.00, 3),
            (5, 'P-401', 'GENERAL', 120.00, 4);
        """);

        // 3. Doctors
        jdbcTemplate.execute("""
            INSERT INTO doctors (doctor_id, first_name, last_name, specialization, dept_id, hire_date, salary) VALUES
            (1, 'Alice', 'Heart', 'Cardiologist', 1, '2020-01-15', 150000.00),
            (2, 'Bob', 'Brain', 'Neurologist', 2, '2019-06-01', 160000.00),
            (3, 'Charlie', 'Bone', 'Orthopedist', 3, '2021-03-10', 140000.00),
            (4, 'Diana', 'Child', 'Pediatrician', 4, '2022-08-20', 130000.00);
        """);

        // Update head doctor references
        jdbcTemplate.execute("UPDATE departments SET head_doctor_id = 1 WHERE dept_id = 1;");
        jdbcTemplate.execute("UPDATE departments SET head_doctor_id = 2 WHERE dept_id = 2;");
        jdbcTemplate.execute("UPDATE departments SET head_doctor_id = 3 WHERE dept_id = 3;");
        jdbcTemplate.execute("UPDATE departments SET head_doctor_id = 4 WHERE dept_id = 4;");

        // 4. Patients
        jdbcTemplate.execute("""
            INSERT INTO patients (patient_id, first_name, last_name, dob, gender, blood_type, contact_phone) VALUES
            (1, 'John', 'Doe', '1980-05-15', 'M', 'O+', '555-0101'),
            (2, 'Jane', 'Smith', '1990-08-20', 'F', 'A+', '555-0102'),
            (3, 'Robert', 'Johnson', '1975-12-10', 'M', 'B+', '555-0103'),
            (4, 'Emily', 'Davis', '2000-03-25', 'F', 'AB-', '555-0104'),
            (5, 'Michael', 'Brown', '1965-07-04', 'M', 'O-', '555-0105');
        """);

        // 5. Insurance Providers
        jdbcTemplate.execute("""
            INSERT INTO insurance_providers (provider_id, provider_name, policy_type, coverage_pct) VALUES
            (1, 'BlueCross', 'PREMIUM', 80.00),
            (2, 'Aetna', 'STANDARD', 70.00);
        """);

        // 6. Medications
        // Lipitor (60 > 50), Plavix (120 > 100), Advil (20 <= 50), Tylenol (15 <= 50), Neurocalm (75 > 50)
        jdbcTemplate.execute("""
            INSERT INTO medications (medication_id, brand_name, generic_name, unit_cost, stock_level) VALUES
            (1, 'Lipitor', 'Atorvastatin', 60.00, 500),
            (2, 'Plavix', 'Clopidogrel', 120.00, 300),
            (3, 'Advil', 'Ibuprofen', 20.00, 1000),
            (4, 'Tylenol', 'Acetaminophen', 15.00, 1200),
            (5, 'Neurocalm', 'Gabapentin', 75.00, 400);
        """);

        // 7. Admissions
        jdbcTemplate.execute("""
            INSERT INTO admissions (admission_id, patient_id, room_id, attending_doctor_id, admission_date, discharge_date) VALUES
            (1, 1, 1, 1, '2026-01-10 09:00:00', '2026-01-15 12:00:00'),
            (2, 2, 3, 2, '2026-02-01 08:00:00', '2026-02-05 14:00:00'),
            (3, 3, 4, 3, '2026-03-01 10:00:00', '2026-03-04 11:00:00'),
            (4, 4, 5, 4, '2026-04-01 09:00:00', '2026-04-03 10:00:00');
        """);

        // 8. Appointments
        jdbcTemplate.execute("""
            INSERT INTO appointments (appointment_id, patient_id, doctor_id, appointment_date, reason, status) VALUES
            (1, 1, 1, '2026-01-12 10:00:00', 'Chest Pain', 'COMPLETED'),
            (2, 2, 2, '2026-02-02 11:00:00', 'Severe Migraine', 'COMPLETED'),
            (3, 3, 3, '2026-03-02 14:00:00', 'Knee Pain', 'COMPLETED'),
            (4, 4, 4, '2026-04-02 09:30:00', 'Fever and Cough', 'COMPLETED'),
            (5, 5, 1, '2026-05-01 10:00:00', 'Routine Health Checkup', 'COMPLETED');
        """);

        // 9. Billing
        jdbcTemplate.execute("""
            INSERT INTO billing (bill_id, patient_id, appointment_id, admission_id, total_amount, payment_status, bill_date, provider_id) VALUES
            (1, 1, 1, 1, 1500.00, 'PAID', '2026-01-15', 1),
            (2, 2, 2, 2, 2200.00, 'PENDING_INSURANCE', '2026-02-05', 2),
            (3, 3, 3, 3, 800.00, 'PAID', '2026-03-04', 1),
            (4, 4, 4, 4, 500.00, 'PAID', '2026-04-03', 2);
        """);

        // 10. Prescriptions
        // Appt 1 (Cardiology) has Lipitor (60) & Plavix (120) -> Both > 50, Plavix > 100
        // Appt 2 (Neurology) has Neurocalm (75) -> > 50
        // Appt 3 (Orthopedics) has Advil (20) -> <= 50
        // Appt 4 (Pediatrics) has Tylenol (15) -> <= 50
        // Appt 5 (Michael Brown) has NO prescriptions
        jdbcTemplate.execute("""
            INSERT INTO prescriptions (prescription_id, appointment_id, medication_id, dosage, duration_days) VALUES
            (1, 1, 1, '20mg once daily', 30),
            (2, 1, 2, '75mg once daily', 14),
            (3, 2, 5, '300mg twice daily', 10),
            (4, 3, 3, '400mg as needed', 5),
            (5, 4, 4, '100mg twice daily', 3);
        """);

        jdbcTemplate.execute("SET FOREIGN_KEY_CHECKS = 1;");
    }
}