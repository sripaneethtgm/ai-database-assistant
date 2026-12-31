package com.sripaneeth.aidatabaseassistant.service;

import com.sripaneeth.aidatabaseassistant.dto.QueryPlan;
import com.sripaneeth.aidatabaseassistant.dto.RelationshipDTO;
import com.sripaneeth.aidatabaseassistant.dto.SchemaDefinition;
import com.sripaneeth.aidatabaseassistant.dto.ValidationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class QueryPlanValidatorTest {

    private QueryPlanValidator validator;
    private SchemaDefinition sampleSchema;

    @BeforeEach
    void setUp() {
        validator = new QueryPlanValidator();

        Map<String, Set<String>> tables = new HashMap<>();
        tables.put("patients", Set.of("id", "name", "age", "doctor_id"));
        tables.put("doctors", Set.of("id", "name", "specialty", "mentor_id"));
        tables.put("appointments", Set.of("id", "patient_id", "doctor_id", "appointment_date"));
        tables.put("bills", Set.of("id", "patient_id", "amount"));
        tables.put("inventory", Set.of("id", "item_name", "quantity"));

        Set<RelationshipDTO> fks = new HashSet<>();
        fks.add(new RelationshipDTO("patients", "doctor_id", "doctors", "id"));
        fks.add(new RelationshipDTO("doctors", "mentor_id", "doctors", "id")); // Self-join FK
        fks.add(new RelationshipDTO("appointments", "patient_id", "patients", "id"));
        fks.add(new RelationshipDTO("appointments", "doctor_id", "doctors", "id"));
        fks.add(new RelationshipDTO("bills", "patient_id", "patients", "id"));

        sampleSchema = new SchemaDefinition(tables, fks, "");
    }

    @Test
    void testSingleTableWithoutRelationships_Valid() {
        QueryPlan plan = new QueryPlan(Set.of("patients"), Set.of());
        ValidationResult result = validator.validate(plan, sampleSchema);
        assertTrue(result.isValid());
    }

    @Test
    void testSingleTableWithSelfJoin_Valid() {
        QueryPlan plan = new QueryPlan(
                Set.of("doctors"),
                Set.of(new RelationshipDTO("doctors", "mentor_id", "doctors", "id"))
        );
        ValidationResult result = validator.validate(plan, sampleSchema);
        assertTrue(result.isValid());
    }

    @Test
    void testMultiTableConnected_Valid() {
        QueryPlan plan = new QueryPlan(
                Set.of("patients", "appointments", "doctors"),
                Set.of(
                        new RelationshipDTO("appointments", "patient_id", "patients", "id"),
                        new RelationshipDTO("appointments", "doctor_id", "doctors", "id")
                )
        );
        ValidationResult result = validator.validate(plan, sampleSchema);
        assertTrue(result.isValid());
    }

    @Test
    void testCaseInsensitiveMatching_Valid() {
        QueryPlan plan = new QueryPlan(
                Set.of("PATIENTS", "DOCTORS"),
                Set.of(new RelationshipDTO("PATIENTS", "DOCTOR_ID", "DOCTORS", "ID"))
        );
        ValidationResult result = validator.validate(plan, sampleSchema);
        assertTrue(result.isValid(), result.getMessage());
    }

    @Test
    void testNonExistentTable_Invalid() {
        QueryPlan plan = new QueryPlan(Set.of("non_existent_table"), Set.of());
        ValidationResult result = validator.validate(plan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("does not exist in schema"));
    }

    @Test
    void testNonExistentColumnInRelationship_Invalid() {
        QueryPlan plan = new QueryPlan(
                Set.of("patients", "doctors"),
                Set.of(new RelationshipDTO("patients", "fake_col", "doctors", "id"))
        );
        ValidationResult result = validator.validate(plan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Column 'fake_col' does not exist"));
    }

    @Test
    void testNonExistentRelationshipInFkMetadata_Invalid() {
        // Patients and inventory have no FK relationship
        QueryPlan plan = new QueryPlan(
                Set.of("patients", "inventory"),
                Set.of(new RelationshipDTO("patients", "id", "inventory", "id"))
        );
        ValidationResult result = validator.validate(plan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("does not exist in schema foreign key metadata"));
    }

    @Test
    void testDisconnectedMultiTable_OrphanTable_Invalid() {
        // Patients, Appointments, and Inventory are selected, but Inventory is disconnected
        QueryPlan plan = new QueryPlan(
                Set.of("patients", "appointments", "inventory"),
                Set.of(new RelationshipDTO("appointments", "patient_id", "patients", "id"))
        );
        ValidationResult result = validator.validate(plan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("disconnected or orphan tables"));
    }

    @Test
    void testRelationshipWithUnincludedTable_Invalid() {
        QueryPlan plan = new QueryPlan(
                Set.of("patients"),
                Set.of(new RelationshipDTO("appointments", "patient_id", "patients", "id"))
        );
        ValidationResult result = validator.validate(plan, sampleSchema);
        assertFalse(result.isValid());
        assertTrue(result.getMessage().contains("Relationship references table not in QueryPlan"));
    }

    @Test
    void testNullOrEmptyPlan_Invalid() {
        ValidationResult res1 = validator.validate(null, sampleSchema);
        assertFalse(res1.isValid());

        ValidationResult res2 = validator.validate(new QueryPlan(Set.of(), Set.of()), sampleSchema);
        assertFalse(res2.isValid());
    }

    @Test
    void testNullSchema_Invalid() {
        QueryPlan plan = new QueryPlan(Set.of("patients"), Set.of());
        ValidationResult res = validator.validate(plan, null);
        assertFalse(res.isValid());
        assertTrue(res.getMessage().contains("schema is null"));
    }
}