package com.sripaneeth.aidatabaseassistant.integration;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class TestResultComparator {

    /**
     * Checks if actual result contains the expected map entries (case-insensitive keys, numeric tolerance).
     */
    public static void assertContainsRow(List<Map<String, Object>> actualRows, Map<String, Object> expectedRow) {
        assertNotNull(actualRows, "Actual rows list should not be null");
        assertFalse(actualRows.isEmpty(), "Actual rows list should not be empty");

        boolean matchFound = false;
        for (Map<String, Object> actualRow : actualRows) {
            if (rowMatches(actualRow, expectedRow)) {
                matchFound = true;
                break;
            }
        }

        assertTrue(matchFound, () -> "Expected row " + expectedRow + " was not found in actual result set: " + actualRows);
    }

    /**
     * Asserts that actual rows match expected rows (order-insensitive).
     */
    public static void assertResultMatches(List<Map<String, Object>> actualRows, List<Map<String, Object>> expectedRows) {
        assertNotNull(actualRows, "Actual rows list should not be null");
        assertEquals(expectedRows.size(), actualRows.size(), 
                () -> "Row count mismatch. Expected: " + expectedRows.size() + ", Actual: " + actualRows.size() + "\nActual data: " + actualRows);

        for (Map<String, Object> expectedRow : expectedRows) {
            assertContainsRow(actualRows, expectedRow);
        }
    }

    private static boolean rowMatches(Map<String, Object> actualRow, Map<String, Object> expectedRow) {
        for (Map.Entry<String, Object> expEntry : expectedRow.entrySet()) {
            String expKey = expEntry.getKey().toLowerCase();
            Object expVal = expEntry.getValue();

            // Find matching key in actualRow (case-insensitive)
            Object actualVal = null;
            boolean keyFound = false;
            for (Map.Entry<String, Object> actEntry : actualRow.entrySet()) {
                if (actEntry.getKey().equalsIgnoreCase(expKey) || 
                    actEntry.getKey().toLowerCase().endsWith("." + expKey) ||
                    expKey.endsWith("." + actEntry.getKey().toLowerCase())) {
                    actualVal = actEntry.getValue();
                    keyFound = true;
                    break;
                }
            }

            if (!keyFound) {
                // Try fuzzy key matching (e.g. total_billing_amount vs total_amount)
                for (Map.Entry<String, Object> actEntry : actualRow.entrySet()) {
                    if (actEntry.getKey().toLowerCase().contains(expKey) || expKey.contains(actEntry.getKey().toLowerCase())) {
                        actualVal = actEntry.getValue();
                        keyFound = true;
                        break;
                    }
                }
            }

            if (!keyFound) {
                return false;
            }

            if (!valuesEqual(expVal, actualVal)) {
                return false;
            }
        }
        return true;
    }

    private static boolean valuesEqual(Object exp, Object act) {
        if (exp == null && act == null) return true;
        if (exp == null || act == null) return false;

        // Numeric comparison with BigDecimal normalization
        if (isNumeric(exp) && isNumeric(act)) {
            BigDecimal b1 = toBigDecimal(exp);
            BigDecimal b2 = toBigDecimal(act);
            return b1.compareTo(b2) == 0;
        }

        return exp.toString().trim().equalsIgnoreCase(act.toString().trim());
    }

    private static boolean isNumeric(Object obj) {
        return obj instanceof Number || (obj instanceof String s && s.matches("^-?\\d+(\\.\\d+)?$"));
    }

    private static BigDecimal toBigDecimal(Object obj) {
        if (obj instanceof BigDecimal bd) return bd;
        if (obj instanceof Number num) return new BigDecimal(num.toString());
        return new BigDecimal(obj.toString().trim());
    }
}