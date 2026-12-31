package com.sripaneeth.aidatabaseassistant.service;

import com.sripaneeth.aidatabaseassistant.dto.QueryPlan;
import com.sripaneeth.aidatabaseassistant.dto.RelationshipDTO;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class QueryPlanParser {

    public QueryPlan parse(String rawPlan) {
        if (rawPlan == null || rawPlan.isBlank()) {
            throw new IllegalArgumentException("Query plan is null or empty.");
        }

        // Strip markdown code fences if present
        String cleanedPlan = rawPlan.trim();
        if (cleanedPlan.startsWith("```")) {
            cleanedPlan = cleanedPlan.replaceFirst("^```[a-zA-Z]*\\R?", "");
        }
        if (cleanedPlan.endsWith("```")) {
            cleanedPlan = cleanedPlan.substring(0, cleanedPlan.length() - 3).trim();
        }

        Set<String> tables = new HashSet<>();
        Set<RelationshipDTO> relationships = new HashSet<>();

        // 1. Validate existence of mandatory sections
        if (!cleanedPlan.contains("TABLES:") || !cleanedPlan.contains("RELATIONSHIPS:")) {
            throw new IllegalArgumentException("Plan missing mandatory TABLES or RELATIONSHIPS section.");
        }

        // Extract TABLES
        Pattern tablePattern = Pattern.compile("(?<=TABLES:)(.*?)(?=RELATIONSHIPS:|$)", Pattern.DOTALL);
        Matcher tableMatcher = tablePattern.matcher(cleanedPlan);
        if (tableMatcher.find()) {
            String[] tableLines = tableMatcher.group(1).trim().split("\\R");
            for (String table : tableLines) {
                String cleanedTable = cleanTableToken(table);
                if (!cleanedTable.isBlank()) {
                    tables.add(cleanedTable);
                }
            }
        }
        
        // Ensure at least one table was extracted
        if (tables.isEmpty()) {
            throw new IllegalArgumentException("No tables found in TABLES section.");
        }

        // Extract RELATIONSHIPS
        Pattern relPattern = Pattern.compile("(?<=RELATIONSHIPS:)(.*)", Pattern.DOTALL);
        Matcher relMatcher = relPattern.matcher(cleanedPlan);
        if (relMatcher.find()) {
            String rawRelationships = relMatcher.group(1).trim();
            if (!rawRelationships.isEmpty()) {
                String[] relLines = rawRelationships.split("\\R");
                for (String rel : relLines) {
                    String cleanedRel = cleanRelationshipLine(rel);
                    if (cleanedRel.isBlank()) continue;
                    // Strict format: table1.col1 -> table2.col2
                    String[] parts = cleanedRel.split("->");
                    if (parts.length != 2) {
                        throw new IllegalArgumentException("Malformed relationship line (missing '->'): " + rel);
                    }
                    String[] left = parts[0].trim().split("\\.");
                    String[] right = parts[1].trim().split("\\.");
                    if (left.length != 2 || right.length != 2) {
                        throw new IllegalArgumentException("Malformed relationship components (expected table.col): " + rel);
                    }
                    String srcTable = cleanToken(left[0]);
                    String srcCol = cleanToken(left[1]);
                    String tgtTable = cleanToken(right[0]);
                    String tgtCol = cleanToken(right[1]);

                    if (srcTable.isBlank() || srcCol.isBlank() || tgtTable.isBlank() || tgtCol.isBlank()) {
                        throw new IllegalArgumentException("Blank component in relationship line: " + rel);
                    }

                    relationships.add(new RelationshipDTO(srcTable, srcCol, tgtTable, tgtCol));
                }
            }
        }

        return new QueryPlan(tables, relationships);
    }

    private String cleanTableToken(String line) {
        if (line == null) return "";
        String trimmed = line.trim();
        trimmed = trimmed.replaceFirst("^[\\-\\*\t\\d\\.\\s]+", "").trim();
        return cleanToken(trimmed);
    }

    private String cleanRelationshipLine(String line) {
        if (line == null) return "";
        String trimmed = line.trim();
        trimmed = trimmed.replaceFirst("^[\\-\\*\t\\d\\.\\s]+", "").trim();
        return trimmed;
    }

    private String cleanToken(String token) {
        if (token == null) return "";
        return token.replace("`", "").replace("\"", "").replace("'", "").trim();
    }
}