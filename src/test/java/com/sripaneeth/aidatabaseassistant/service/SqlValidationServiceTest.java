package com.sripaneeth.aidatabaseassistant.service;

import com.sripaneeth.aidatabaseassistant.dto.QueryPlan;
import com.sripaneeth.aidatabaseassistant.dto.RelationshipDTO;
import com.sripaneeth.aidatabaseassistant.dto.SchemaDefinition;
import com.sripaneeth.aidatabaseassistant.dto.ValidationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class SqlValidationServiceTest {

    private SqlValidationService sqlValidationService;
    private SchemaDefinition sampleSchema;
    private QueryPlan sampleQueryPlan;

    @BeforeEach
    void setUp() {
        sqlValidationService = new SqlValidationService();

        Map<String, Set<String>> tables = new HashMap<>();
        tables.put("patients", Set.of("id", "name", "age", "doctor_id", "status"));
        tables.put("doctors", Set.of("id", "name", "specialty", "mentor_id"));
        tables.put("appointments", Set.of("id", "patient_id", "doctor_id", "appointment_date", "cost"));
        tables.put("bills", Set.of("id", "patient_id", "amount"));
        tables.put("inventory", Set.of("id", "item_name", "quantity"));

        Set<RelationshipDTO> fks = new HashSet<>();
        fks.add(new RelationshipDTO("patients", "doctor_id", "doctors", "id"));
        fks.add(new RelationshipDTO("doctors", "mentor_id", "doctors", "id"));
        fks.add(new RelationshipDTO("appointments", "patient_id", "patients", "id"));
        fks.add(new RelationshipDTO("appointments", "doctor_id", "doctors", "id"));
        fks.add(new RelationshipDTO("bills", "patient_id", "patients", "id"));

        sampleSchema = new SchemaDefinition(tables, fks, "");

        sampleQueryPlan = new QueryPlan(
                Set.of("patients", "appointments", "doctors"),
                Set.of(
                        new RelationshipDTO("appointments", "patient_id", "patients", "id"),
                        new RelationshipDTO("appointments", "doctor_id", "doctors", "id")
                )
        );
    }

    @Test
    void testValidSelectSingleTable() {
        String sql = "SELECT id, name, age FROM patients WHERE age > 30 ORDER BY name ASC";
        QueryPlan singlePlan = new QueryPlan(Set.of("patients"), Set.of());
        ValidationResult result = sqlValidationService.validate(sql, singlePlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testValidSelectMultiTableJoinMatchingPlan() {
        String sql = "SELECT p.name, d.name, a.appointment_date " +
                "FROM appointments a " +
                "JOIN patients p ON a.patient_id = p.id " +
                "JOIN doctors d ON a.doctor_id = d.id " +
                "WHERE a.appointment_date >= '2026-01-01'";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testValidSelectUsingSubsetOfQueryPlanTables() {
        String sql = "SELECT p.id, p.name FROM patients p WHERE p.age > 20";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testValidSelectWithWildcardAsterisk() {
        String sql = "SELECT * FROM patients WHERE age > 20";
        QueryPlan singlePlan = new QueryPlan(Set.of("patients"), Set.of());
        ValidationResult result = sqlValidationService.validate(sql, singlePlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testValidSelectWithTableWildcard() {
        String sql = "SELECT p.* FROM patients p WHERE p.age > 20";
        QueryPlan singlePlan = new QueryPlan(Set.of("patients"), Set.of());
        ValidationResult result = sqlValidationService.validate(sql, singlePlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testRejectSelectWithUnknownTableWildcard() {
        String sql = "SELECT unknown_alias.* FROM patients p";
        QueryPlan singlePlan = new QueryPlan(Set.of("patients"), Set.of());
        ValidationResult result = sqlValidationService.validate(sql, singlePlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Unknown table/alias prefix"));
    }

    @Test
    void testValidSelectWithAggregateFunctions() {
        String sql = "SELECT COUNT(*), AVG(p.age), MAX(p.age), MIN(p.age) FROM patients p";
        QueryPlan singlePlan = new QueryPlan(Set.of("patients"), Set.of());
        ValidationResult result = sqlValidationService.validate(sql, singlePlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testValidSelectWithGroupByAndHaving() {
        String sql = "SELECT p.doctor_id, COUNT(p.id) FROM patients p GROUP BY p.doctor_id HAVING COUNT(p.id) > 5";
        QueryPlan singlePlan = new QueryPlan(Set.of("patients"), Set.of());
        ValidationResult result = sqlValidationService.validate(sql, singlePlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testValidSelectSelfJoin() {
        String sql = "SELECT d1.name, d2.name FROM doctors d1 JOIN doctors d2 ON d1.mentor_id = d2.id";
        QueryPlan selfJoinPlan = new QueryPlan(
                Set.of("doctors"),
                Set.of(new RelationshipDTO("doctors", "mentor_id", "doctors", "id"))
        );
        ValidationResult result = sqlValidationService.validate(sql, selfJoinPlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testValidSelectWithAdditionalAndPredicateInJoin() {
        String sql = "SELECT p.name, a.appointment_date FROM appointments a JOIN patients p ON a.patient_id = p.id AND p.status = 'ACTIVE'";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testValidSelectWithSemicolonInsideStringLiteral() {
        String sql = "SELECT p.id, p.name FROM patients p WHERE p.status = 'ACTIVE;PENDING'";
        QueryPlan singlePlan = new QueryPlan(Set.of("patients"), Set.of());
        ValidationResult result = sqlValidationService.validate(sql, singlePlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testValidSelectWithInSubquery() {
        String sql = "SELECT p.name FROM patients p WHERE p.id IN (SELECT a.patient_id FROM appointments a WHERE a.cost > 100)";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testValidSelectWithExistsSubquery() {
        String sql = "SELECT p.name FROM patients p WHERE EXISTS (SELECT 1 FROM appointments a WHERE a.patient_id = p.id)";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testRejectSubqueryWithTableOutsideQueryPlan() {
        // inventory is outside sampleQueryPlan
        String sql = "SELECT p.name FROM patients p WHERE p.id IN (SELECT i.id FROM inventory i)";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("not in the approved QueryPlan"));
    }

    @Test
    void testRejectSubqueryWithNonExistentColumn() {
        String sql = "SELECT p.name FROM patients p WHERE p.id IN (SELECT a.fake_col FROM appointments a)";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("does not exist in table 'appointments'"));
    }

    @Test
    void testRejectNonSelect_Delete() {
        String sql = "DELETE FROM patients WHERE id = 5";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Only SELECT statements are permitted"));
    }

    @Test
    void testRejectNonSelect_Insert() {
        String sql = "INSERT INTO patients (name, age) VALUES ('John', 25)";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Only SELECT statements are permitted"));
    }

    @Test
    void testRejectNonSelect_Drop() {
        String sql = "DROP TABLE patients";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Only SELECT statements are permitted"));
    }

    @Test
    void testRejectMultipleStatements() {
        String sql = "SELECT * FROM patients; DROP TABLE patients;";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Multiple SQL statements are not permitted"));
    }

    @Test
    void testRejectTableOutsideQueryPlan() {
        String sql = "SELECT p.name, i.item_name FROM patients p JOIN inventory i ON p.id = i.id";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("not in the approved QueryPlan"));
    }

    @Test
    void testRejectNonExistentColumnQualified() {
        String sql = "SELECT p.non_existent_column FROM patients p";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Column 'non_existent_column' does not exist in table 'patients'"));
    }

    @Test
    void testAcceptUnqualifiedColumnWhenUnique() {
        String sql = "SELECT age FROM patients p JOIN appointments a ON a.patient_id = p.id";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testRejectUnqualifiedColumnWhenAmbiguous() {
        String sql = "SELECT name FROM patients p JOIN doctors d ON p.doctor_id = d.id";
        QueryPlan patientDoctorPlan = new QueryPlan(
                Set.of("patients", "doctors"),
                Set.of(new RelationshipDTO("patients", "doctor_id", "doctors", "id"))
        );
        ValidationResult result = sqlValidationService.validate(sql, patientDoctorPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Ambiguous column 'name'"));
    }

    @Test
    void testRejectUnqualifiedColumnWhenNonExistent() {
        String sql = "SELECT fake_col FROM patients";
        QueryPlan singlePlan = new QueryPlan(Set.of("patients"), Set.of());
        ValidationResult result = sqlValidationService.validate(sql, singlePlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("does not exist in any tables used"));
    }

    @Test
    void testRejectInvalidJoinConditionDirect() {
        String sql = "SELECT p.name FROM patients p JOIN doctors d ON p.id = d.id";
        QueryPlan patientDoctorPlan = new QueryPlan(
                Set.of("patients", "doctors"),
                Set.of(new RelationshipDTO("patients", "doctor_id", "doctors", "id"))
        );
        ValidationResult result = sqlValidationService.validate(sql, patientDoctorPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("does not match any approved QueryPlan relationship"));
    }

    @Test
    void testRejectCartesianJoinOnTrueOrOneEqualsOne() {
        String sql = "SELECT p.name FROM patients p JOIN doctors d ON 1 = 1";
        QueryPlan patientDoctorPlan = new QueryPlan(
                Set.of("patients", "doctors"),
                Set.of(new RelationshipDTO("patients", "doctor_id", "doctors", "id"))
        );
        ValidationResult result = sqlValidationService.validate(sql, patientDoctorPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("must specify at least one approved relationship equality"));
    }

    @Test
    void testRejectJoinWithoutOnCondition() {
        String sql = "SELECT p.name FROM patients p JOIN doctors d";
        QueryPlan patientDoctorPlan = new QueryPlan(
                Set.of("patients", "doctors"),
                Set.of(new RelationshipDTO("patients", "doctor_id", "doctors", "id"))
        );
        ValidationResult result = sqlValidationService.validate(sql, patientDoctorPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("JOIN must have an ON condition"));
    }

    @Test
    void testRejectCrossJoin() {
        String sql = "SELECT p.name FROM patients p CROSS JOIN doctors d";
        QueryPlan patientDoctorPlan = new QueryPlan(
                Set.of("patients", "doctors"),
                Set.of(new RelationshipDTO("patients", "doctor_id", "doctors", "id"))
        );
        ValidationResult result = sqlValidationService.validate(sql, patientDoctorPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("CROSS JOIN is not permitted"));
    }

    @Test
    void testRejectInvalidRelationshipHiddenInsideAnd() {
        String sql = "SELECT p.name FROM appointments a JOIN patients p ON a.patient_id = p.id AND a.doctor_id = p.id";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("does not match any approved QueryPlan relationship"));
    }

    @Test
    void testRejectUnsupportedUnion() {
        String sql = "SELECT name FROM patients UNION SELECT name FROM doctors";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Complex set/UNION operations are not supported"));
    }

    @Test
    void testRejectComplexOrInJoinOn() {
        String sql = "SELECT p.name FROM appointments a JOIN patients p ON (a.patient_id = p.id OR a.doctor_id = p.id)";
        ValidationResult result = sqlValidationService.validate(sql, sampleQueryPlan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Complex OR expressions in JOIN ON are not supported"));
    }

    @Test
    void testRejectHallucinatedRelationshipInSubqueryJoin() {
        Map<String, Set<String>> tables = new HashMap<>();
        tables.put("departments", Set.of("dept_id", "dept_name"));
        tables.put("rooms", Set.of("room_id", "dept_id"));
        tables.put("admissions", Set.of("admission_id", "room_id", "patient_id"));
        tables.put("billing", Set.of("bill_id", "admission_id", "appointment_id", "total_amount"));
        tables.put("appointments", Set.of("appointment_id", "patient_id"));
        tables.put("prescriptions", Set.of("prescription_id", "appointment_id", "medication_id"));
        tables.put("medications", Set.of("medication_id", "unit_cost"));

        Set<RelationshipDTO> fks = new HashSet<>();
        fks.add(new RelationshipDTO("departments", "dept_id", "rooms", "dept_id"));
        fks.add(new RelationshipDTO("rooms", "room_id", "admissions", "room_id"));
        fks.add(new RelationshipDTO("admissions", "admission_id", "billing", "admission_id"));
        fks.add(new RelationshipDTO("billing", "appointment_id", "appointments", "appointment_id"));
        fks.add(new RelationshipDTO("appointments", "appointment_id", "prescriptions", "appointment_id"));
        fks.add(new RelationshipDTO("prescriptions", "medication_id", "medications", "medication_id"));

        SchemaDefinition fullSchema = new SchemaDefinition(tables, fks, "");

        QueryPlan approvedPlan = new QueryPlan(
                Set.of("departments", "rooms", "admissions", "billing", "appointments", "prescriptions", "medications"),
                Set.of(
                        new RelationshipDTO("departments", "dept_id", "rooms", "dept_id"),
                        new RelationshipDTO("rooms", "room_id", "admissions", "room_id"),
                        new RelationshipDTO("admissions", "admission_id", "billing", "admission_id"),
                        new RelationshipDTO("billing", "appointment_id", "appointments", "appointment_id"),
                        new RelationshipDTO("appointments", "appointment_id", "prescriptions", "appointment_id"),
                        new RelationshipDTO("prescriptions", "medication_id", "medications", "medication_id")
                )
        );

        String invalidSql = "SELECT T1.dept_name, SUM(T4.total_amount) AS total_billing_amount " +
                "FROM departments AS T1 " +
                "INNER JOIN rooms AS T2 ON T1.dept_id = T2.dept_id " +
                "INNER JOIN admissions AS T3 ON T2.room_id = T3.room_id " +
                "INNER JOIN billing AS T4 ON T3.admission_id = T4.admission_id " +
                "WHERE T3.admission_id IN (" +
                "    SELECT T6.admission_id " +
                "    FROM appointments AS T5 " +
                "    JOIN admissions AS T6 ON T5.patient_id = T6.patient_id " +
                "    JOIN prescriptions AS T7 ON T5.appointment_id = T7.appointment_id " +
                "    JOIN medications AS T8 ON T7.medication_id = T8.medication_id " +
                "    WHERE T8.unit_cost > 50 " +
                ") " +
                "GROUP BY T1.dept_name";

        ValidationResult result = sqlValidationService.validate(invalidSql, approvedPlan, fullSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("does not match any approved QueryPlan relationship"));

        String validSql = "SELECT T1.dept_name, SUM(T4.total_amount) AS total_billing_amount " +
                "FROM departments AS T1 " +
                "INNER JOIN rooms AS T2 ON T1.dept_id = T2.dept_id " +
                "INNER JOIN admissions AS T3 ON T2.room_id = T3.room_id " +
                "INNER JOIN billing AS T4 ON T3.admission_id = T4.admission_id " +
                "INNER JOIN appointments AS T5 ON T4.appointment_id = T5.appointment_id " +
                "INNER JOIN prescriptions AS T7 ON T5.appointment_id = T7.appointment_id " +
                "INNER JOIN medications AS T8 ON T7.medication_id = T8.medication_id " +
                "WHERE T8.unit_cost > 50 " +
                "GROUP BY T1.dept_name";

        ValidationResult validResult = sqlValidationService.validate(validSql, approvedPlan, fullSchema);
        assertTrue(validResult.isValid(), validResult.getMessage());
    }
}