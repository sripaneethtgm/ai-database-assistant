package com.sripaneeth.aidatabaseassistant.integration;

import com.sripaneeth.aidatabaseassistant.dto.QueryResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Real LLM End-to-End Complex Query Integration Tests")
public class ComplexQueryIntegrationTest extends BaseRealLlmIntegrationTest {

    // =========================================================================
    // CATEGORY 1: MULTI-HOP RELATIONSHIP PATHS
    // =========================================================================

    @Test
    @DisplayName("Category 1.1: Total billing amount for departments where patients were prescribed medications costing > 50")
    void testTotalBillingAmountForDepartmentWithMedicationsCostingMoreThan50() {
        String query = "Show the total billing amount for each department where patients were prescribed medications costing more than 50 per unit.";

        QueryResponse response = executeRealPipeline("Category 1.1 - Multi-Hop Billing & Prescriptions > 50", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData(), "Result data should not be null");
        assertFalse(response.getData().isEmpty(), "Result data should not be empty");

        // Ground Truth:
        // Cardiology (Lipitor cost 60, Plavix cost 120) -> Billing: 1500.00
        // Neurology (Neurocalm cost 75) -> Billing: 2200.00
        // Orthopedics (Advil cost 20 <= 50) -> Excluded
        // Pediatrics (Tylenol cost 15 <= 50) -> Excluded
        assertBillingTotals(response.getData(), Map.of(
                "Cardiology", 1500, "Neurology", 2200));
    }

    @Test
    @DisplayName("Category 1.2: Departments and distinct patient count with appointments associated with prescriptions")
    void testDepartmentAndPatientCountWithAppointmentsHavingPrescriptions() {
        String query = "Show each department and the number of patients who have appointments associated with prescriptions.";

        QueryResponse response = executeRealPipeline("Category 1.2 - Department and Patient Count with Prescriptions", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData());

        // Ground Truth: Cardiology: 1, Neurology: 1, Orthopedics: 1, Pediatrics: 1
        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Cardiology", "patient_count", 1));
        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Neurology", "patient_count", 1));
    }

    @Test
    @DisplayName("Category 1.3: Departments that have patients admitted to their rooms and received medication costing > 100")
    void testDepartmentsWithAdmittedPatientsReceivingMedicationCostingMoreThan100() {
        String query = "Find departments that have patients admitted to their rooms and who received medication costing more than 100 per unit.";

        QueryResponse response = executeRealPipeline("Category 1.3 - Departments with Meds > 100", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData());

        // Ground Truth: Cardiology (Plavix cost 120 > 100)
        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Cardiology"));
    }

    @Test
    @DisplayName("Category 1.4: Total billing amount for departments connected to appointments with prescriptions")
    void testTotalBillingAmountForDepartmentsConnectedToAppointmentsWithPrescriptions() {
        String query = "Show the total billing amount for departments connected to appointments where at least one prescription exists.";

        QueryResponse response = executeRealPipeline("Category 1.4 - Department Billing with Prescriptions", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData());

        // Ground Truth: Cardiology: 1500.00, Neurology: 2200.00, Orthopedics: 800.00, Pediatrics: 500.00
        assertBillingTotals(response.getData(), Map.of(
                "Cardiology", 1500, "Neurology", 2200,
                "Orthopedics", 800, "Pediatrics", 500));
    }

    // =========================================================================
    // CATEGORY 2: AGGREGATION AND ROW MULTIPLICATION
    // =========================================================================

    @Test
    @DisplayName("Category 2.1: Total billing amount without duplicate row multiplication for qualifying prescriptions")
    void testTotalBillingAmountForPatientsWithAtLeastOneMedicationOver50() {
        String query = "For each department, show the total billing amount for patients who received at least one medication costing more than 50 per unit.";

        QueryResponse response = executeRealPipeline("Category 2.1 - Aggregation without Row Inflation", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData());

        // Cardiology has 2 prescriptions on bill 1 ($1500.00). Must NOT multiply to $3000.00!
        assertBillingTotals(response.getData(), Map.of(
                "Cardiology", 1500, "Neurology", 2200));
    }

    @Test
    @DisplayName("Category 2.2: Number of distinct patients in each department with at least one prescription")
    void testDistinctPatientsInEachDepartmentWithPrescription() {
        String query = "Show the number of distinct patients in each department who have at least one prescription.";

        QueryResponse response = executeRealPipeline("Category 2.2 - Distinct Patients per Department", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData());

        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Cardiology", "patient_count", 1));
        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Neurology", "patient_count", 1));
    }

    @Test
    @DisplayName("Category 2.3: Department with the highest total billing amount considering qualifying prescriptions")
    void testDepartmentWithHighestTotalBillingForQualifyingPrescriptions() {
        String query = "Find the department with the highest total billing amount, considering only patients with prescriptions costing more than 50.";

        QueryResponse response = executeRealPipeline("Category 2.3 - Highest Billing Department", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData());
        assertFalse(response.getData().isEmpty());

        assertEquals(1, response.getData().size(), "Expected only the highest billing department");
        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Neurology"));
    }

    // =========================================================================
    // CATEGORY 3: NEGATIVE CONDITIONS
    // =========================================================================

    @Test
    @DisplayName("Category 3.1: Patients with appointments who were never prescribed any medication")
    void testPatientsWithAppointmentsNeverPrescribedAnyMedication() {
        String query = "Find patients who have appointments but were never prescribed any medication.";

        QueryResponse response = executeRealPipeline("Category 3.1 - Negative Condition: No Prescriptions", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData());

        // Ground Truth: Patient 5 (Michael Brown) has Appointment 5 and zero prescriptions
        TestResultComparator.assertContainsRow(response.getData(), Map.of("first_name", "Michael", "last_name", "Brown"));
    }

    @Test
    @DisplayName("Category 3.2: Departments with billing where no appointment has medication costing > 50")
    void testDepartmentsWithNoPrescriptionOver50() {
        String query = "Show departments with billing records where no associated appointment has a prescription for medication costing more than 50.";

        QueryResponse response = executeRealPipeline("Category 3.2 - Negative Condition: No Meds > 50", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData());

        // Ground Truth: Orthopedics (Advil = $20 <= $50) and Pediatrics (Tylenol = $15 <= $50)
        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Orthopedics"));
        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Pediatrics"));
    }

    // =========================================================================
    // CATEGORY 4: TEMPORAL CONDITIONS
    // =========================================================================

    @Test
    @DisplayName("Category 4.1: Departments where patients had appointments after their admission date")
    void testAppointmentsAfterAdmissionDate() {
        String query = "Show departments where patients had appointments after their admission date.";

        QueryResponse response = executeRealPipeline("Category 4.1 - Temporal Comparison: Appt after Admission", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData());

        // Ground Truth: All 4 departments have appointment_date after admission_date
        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Cardiology"));
        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Neurology"));
    }

    // =========================================================================
    // CATEGORY 5: MULTIPLE RELATED CONDITIONS
    // =========================================================================

    @Test
    @DisplayName("Category 5.1: Departments where medication > 50 and total billing exceeded 2000")
    void testDepartmentsWithMedicationsOver50AndBillingExceedingThreshold() {
        String query = "Show departments where patients were prescribed medications costing more than 50 per unit and the total billing amount exceeded 2000.";

        QueryResponse response = executeRealPipeline("Category 5.1 - Multiple Conditions: Meds > 50 & Billing > 2000", query);

        assertTrue(response.isValid(), "Pipeline should succeed: " + response.getMessage());
        assertNotNull(response.getData());

        // Ground Truth: Neurology (Billing 2200.00 > 2000 and Neurocalm 75 > 50)
        TestResultComparator.assertContainsRow(response.getData(), Map.of("dept_name", "Neurology"));
    }

    // Only these billing queries accept alternative labels for the aggregate.
    static void assertBillingTotals(List<? extends Map<String, ?>> rows, Map<String, Integer> expected) {
        assertEquals(expected.size(), rows.size(), "Unexpected department count");
        Set<String> seen = new HashSet<>();
        for (Map<String, ?> row : rows) {
            assertEquals(2, row.size(), "Expected only department and billing total");
            Object name = row.get("dept_name");
            assertTrue(name instanceof String && expected.containsKey(name), "Unexpected department: " + name);
            String department = (String) name;
            assertTrue(seen.add(department), "Duplicate department: " + department);

            // The result contract is one named department and one numeric measure.
            // Check the measure by value, regardless of the generated SQL label.
            Object amount = row.entrySet().stream()
                    .filter(entry -> !"dept_name".equals(entry.getKey()))
                    .findFirst().orElseThrow().getValue();
            assertTrue(amount instanceof Number, "Expected a numeric billing total for " + department);
            BigDecimal actual = new BigDecimal(amount.toString());
            BigDecimal target = BigDecimal.valueOf(expected.get(department));
            assertEquals(0, target.compareTo(actual),
                    department + " expected " + target + " but received " + actual);
        }
    }
}
