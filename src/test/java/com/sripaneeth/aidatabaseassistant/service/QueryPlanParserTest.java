package com.sripaneeth.aidatabaseassistant.service;

import com.sripaneeth.aidatabaseassistant.dto.QueryPlan;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class QueryPlanParserTest {

    private QueryPlanParser parser;

    @BeforeEach
    void setUp() {
        parser = new QueryPlanParser();
    }

    @Test
    void testParseValidPlanStandard() {
        String rawPlan = """
                TABLES:
                patients
                doctors
                RELATIONSHIPS:
                patients.doctor_id -> doctors.id
                """;
        QueryPlan plan = parser.parse(rawPlan);
        assertNotNull(plan);
        assertEquals(2, plan.getTables().size());
        assertTrue(plan.getTables().contains("patients"));
        assertTrue(plan.getTables().contains("doctors"));
        assertEquals(1, plan.getRelationships().size());
    }

    @Test
    void testParseValidPlanSingleTable() {
        String rawPlan = """
                TABLES:
                patients
                RELATIONSHIPS:
                """;
        QueryPlan plan = parser.parse(rawPlan);
        assertNotNull(plan);
        assertEquals(1, plan.getTables().size());
        assertTrue(plan.getTables().contains("patients"));
        assertTrue(plan.getRelationships().isEmpty());
    }

    @Test
    void testParseWithMarkdownCodeBlocksAndBulletPoints() {
        String rawPlan = """
                ```
                TABLES:
                - patients
                * doctors
                RELATIONSHIPS:
                - patients.doctor_id -> doctors.id
                ```
                """;
        QueryPlan plan = parser.parse(rawPlan);
        assertNotNull(plan);
        assertTrue(plan.getTables().contains("patients"));
        assertTrue(plan.getTables().contains("doctors"));
        assertEquals(1, plan.getRelationships().size());
    }

    @Test
    void testRejectMissingTablesSection() {
        String rawPlan = """
                RELATIONSHIPS:
                patients.doctor_id -> doctors.id
                """;
        assertThrows(IllegalArgumentException.class, () -> parser.parse(rawPlan));
    }

    @Test
    void testRejectMissingRelationshipsSection() {
        String rawPlan = """
                TABLES:
                patients
                """;
        assertThrows(IllegalArgumentException.class, () -> parser.parse(rawPlan));
    }

    @Test
    void testRejectMalformedRelationshipArrow() {
        String rawPlan = """
                TABLES:
                patients
                doctors
                RELATIONSHIPS:
                patients.doctor_id - doctors.id
                """;
        assertThrows(IllegalArgumentException.class, () -> parser.parse(rawPlan));
    }

    @Test
    void testRejectMalformedRelationshipComponents() {
        String rawPlan = """
                TABLES:
                patients
                doctors
                RELATIONSHIPS:
                patients -> doctors.id
                """;
        assertThrows(IllegalArgumentException.class, () -> parser.parse(rawPlan));
    }

    @Test
    void testRejectEmptyTablesSection() {
        String rawPlan = """
                TABLES:

                RELATIONSHIPS:
                """;
        assertThrows(IllegalArgumentException.class, () -> parser.parse(rawPlan));
    }

    @Test
    void testRejectNullOrBlankPlan() {
        assertThrows(IllegalArgumentException.class, () -> parser.parse(null));
        assertThrows(IllegalArgumentException.class, () -> parser.parse("   "));
    }
}