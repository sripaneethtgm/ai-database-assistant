package com.sripaneeth.aidatabaseassistant.integration;

import com.sripaneeth.aidatabaseassistant.dto.QueryResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.regex.Pattern;
import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Real LLM End-to-End Relationship Hallucination Resistance Tests")
public class RelationshipHallucinationResistanceIntegrationTest extends BaseRealLlmIntegrationTest {
    @Test
    @DisplayName("Category 6.1: Respect approved multi-hop path and reject unapproved shortcut joins across shared patient_id")
    void testRespectApprovedPathOverShortcutJoin() {
        String query = "Show the total billing amount for each department where patients were prescribed medications costing more than 50 per unit.";
        QueryResponse response = executeRealPipeline("Category 6.1 - Hallucination Resistance: No unapproved patient_id shortcut join", query);
        assertTrue(response.isValid(), "Pipeline must succeed: " + response.getMessage());
        assertNotNull(response.getGeneratedSql(), "Generated SQL must be present");
        assertFalse(hasPatientShortcut(response.getGeneratedSql()),
                "Direct patient_id equality between admissions and appointments is unapproved.");
        assertNotNull(response.getData());
        ComplexQueryIntegrationTest.assertBillingTotals(response.getData(), Map.of("Cardiology", 1500, "Neurology", 2200));
    }

    // Regression check for direct equalities. SqlValidationService remains responsible for SQL validation.
    private static final Pattern TABLE = Pattern.compile(
            "\\b(?:from|join)\\s+(?:\\w+\\s*\\.\\s*)?(admissions|appointments)\\b"
            + "(?:\\s+(?:as\\s+)?(?!(?:on|where|join|inner|left|right|cross|group|order|having|limit|using)\\b)(\\w+))?");
    private static final Pattern JOIN_KEY = Pattern.compile(
            "\\b(\\w+)\\s*\\.\\s*patient_id\\s*=\\s*(\\w+)\\s*\\.\\s*patient_id\\b");

    static boolean hasPatientShortcut(String sql) {
        String text = sql.toLowerCase(Locale.ROOT).replace("`", "");
        Set<String> admissions = new HashSet<>(Set.of("admissions"));
        Set<String> appointments = new HashSet<>(Set.of("appointments"));
        var tables = TABLE.matcher(text);
        while (tables.find()) {
            if (tables.group(2) != null) {
                var aliases = tables.group(1).equals("admissions") ? admissions : appointments;
                aliases.add(tables.group(2));
            }
        }
        var keys = JOIN_KEY.matcher(text);
        while (keys.find()) {
            String a = keys.group(1), b = keys.group(2);
            if ((admissions.contains(a) && appointments.contains(b))
                    || (appointments.contains(a) && admissions.contains(b))) return true;
        }
        return false;
    }
}
