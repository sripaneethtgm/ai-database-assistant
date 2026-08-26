package com.sripaneeth.aidatabaseassistant.service;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class SqlValidationService {

    private static final List<String> ALLOWED_TABLES = List.of(
            "STUDENTS",
            "COURSES",
            "ENROLLMENTS"
    );

    private static final List<String> DANGEROUS_KEYWORDS = List.of(
            "DELETE",
            "UPDATE",
            "INSERT",
            "DROP",
            "ALTER",
            "TRUNCATE",
            "CREATE",
            "REPLACE"
    );

    public boolean isValidSelectQuery(String sql) {

        if (sql == null || sql.isBlank()) {
            return false;
        }

        String normalizedSql = sql.trim().toUpperCase();

        // Only SELECT queries are allowed
        if (!normalizedSql.startsWith("SELECT")) {
            return false;
        }

        // Remove string values before checking SQL keywords
        String sqlWithoutStrings =
                normalizedSql.replaceAll("'[^']*'", "''");

        // Reject dangerous SQL operations
        for (String keyword : DANGEROUS_KEYWORDS) {
            if (sqlWithoutStrings.matches(
                    "(?s).*\\b" + keyword + "\\b.*")) {
                return false;
            }
        }

        // Allow only one SQL statement
        String sqlWithoutEndingSemicolon =
                sqlWithoutStrings.replaceAll(";\\s*$", "");

        if (sqlWithoutEndingSemicolon.contains(";")) {
            return false;
        }

        // Extract tables used after FROM or JOIN
        Pattern pattern = Pattern.compile(
                "\\b(?:FROM|JOIN)\\s+([A-Z_][A-Z0-9_]*)"
        );

        Matcher matcher = pattern.matcher(sqlWithoutStrings);

        boolean tableFound = false;

        while (matcher.find()) {

            tableFound = true;

            String tableName = matcher.group(1);

            if (!ALLOWED_TABLES.contains(tableName)) {
                return false;
            }
        }

        return tableFound;
    }
}