package com.sripaneeth.aidatabaseassistant.integration;

import com.sripaneeth.aidatabaseassistant.dto.QueryResponse;

import java.util.List;
import java.util.Map;

public class IntegrationTestObservability {

    public static void logTestHeader(String testName, String userQuery) {
        System.out.println("\n" + "=".repeat(80));
        System.out.println("INTEGRATION TEST: " + testName);
        System.out.println("QUERY: " + userQuery);
        System.out.println("-".repeat(80));
    }

    public static void logPipelineResult(QueryResponse response) {
        System.out.println("RESPONSE VALID: " + response.isValid());
        System.out.println("RESPONSE MESSAGE: " + response.getMessage());
        System.out.println("GENERATED SQL:\n" + (response.getGeneratedSql() != null ? response.getGeneratedSql() : "(null)"));
        System.out.println("-".repeat(40));
        System.out.println("DATABASE RESULT ROWS: " + (response.getData() != null ? response.getData().size() : 0));
        if (response.getData() != null) {
            for (int i = 0; i < response.getData().size(); i++) {
                System.out.println("  [" + i + "] " + response.getData().get(i));
            }
        }
        System.out.println("=".repeat(80) + "\n");
    }

    public static void logFailure(String testName, String stage, String reason) {
        System.err.println("\n" + "!".repeat(80));
        System.err.println("TEST FAILURE in [" + testName + "] at stage [" + stage + "]");
        System.err.println("REASON: " + reason);
        System.err.println("!".repeat(80) + "\n");
    }
}