package com.sripaneeth.aidatabaseassistant.service;

import com.sripaneeth.aidatabaseassistant.dto.QueryPlan;
import com.sripaneeth.aidatabaseassistant.dto.RelationshipDTO;
import com.sripaneeth.aidatabaseassistant.dto.SchemaDefinition;
import com.sripaneeth.aidatabaseassistant.dto.ValidationResult;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class QueryPlanValidator {

    public boolean isValid(QueryPlan plan, SchemaDefinition schema) {
        return validate(plan, schema).isValid();
    }

    public ValidationResult validate(QueryPlan plan, SchemaDefinition schema) {
        if (schema == null || schema.getTables() == null || schema.getTables().isEmpty()) {
            return ValidationResult.invalid("Database schema is null or empty.");
        }

        if (plan == null || plan.getTables() == null || plan.getTables().isEmpty()) {
            return ValidationResult.invalid("Query plan contains no tables.");
        }

        // Canonical table map for case-insensitive lookup
        Map<String, String> schemaTableMap = new HashMap<>();
        Map<String, Set<String>> schemaColumnsMap = new HashMap<>();

        for (Map.Entry<String, Set<String>> entry : schema.getTables().entrySet()) {
            String canonTable = entry.getKey();
            if (canonTable == null || canonTable.isBlank()) continue;
            String lowerTable = canonTable.trim().toLowerCase();
            schemaTableMap.put(lowerTable, canonTable.trim());

            Set<String> lowerCols = new HashSet<>();
            if (entry.getValue() != null) {
                for (String col : entry.getValue()) {
                    if (col != null && !col.isBlank()) {
                        lowerCols.add(col.trim().toLowerCase());
                    }
                }
            }
            schemaColumnsMap.put(lowerTable, lowerCols);
        }

        // QP-1: Validate all tables exist in schema
        Map<String, String> planTableMap = new HashMap<>(); // lower -> canonical
        for (String table : plan.getTables()) {
            if (table == null || table.isBlank()) {
                return ValidationResult.invalid("Query plan contains blank table name.");
            }
            String lower = table.trim().toLowerCase();
            if (!schemaTableMap.containsKey(lower)) {
                return ValidationResult.invalid("Table '" + table.trim() + "' does not exist in schema.");
            }
            planTableMap.put(lower, schemaTableMap.get(lower));
        }

        Set<RelationshipDTO> relationships = plan.getRelationships() != null ? plan.getRelationships() : Collections.emptySet();

        // Validate each relationship
        for (RelationshipDTO rel : relationships) {
            if (rel == null) {
                return ValidationResult.invalid("Query plan contains a null relationship.");
            }
            String srcTableLower = rel.getSourceTable() != null ? rel.getSourceTable().trim().toLowerCase() : "";
            String tgtTableLower = rel.getTargetTable() != null ? rel.getTargetTable().trim().toLowerCase() : "";
            String srcColLower = rel.getSourceColumn() != null ? rel.getSourceColumn().trim().toLowerCase() : "";
            String tgtColLower = rel.getTargetColumn() != null ? rel.getTargetColumn().trim().toLowerCase() : "";

            if (srcTableLower.isBlank() || tgtTableLower.isBlank() || srcColLower.isBlank() || tgtColLower.isBlank()) {
                return ValidationResult.invalid("Relationship contains empty components: " + rel);
            }

            // QP-4: Relationship tables must be in plan
            if (!planTableMap.containsKey(srcTableLower) || !planTableMap.containsKey(tgtTableLower)) {
                return ValidationResult.invalid("Relationship references table not in QueryPlan: " 
                        + rel.getSourceTable() + " -> " + rel.getTargetTable());
            }

            // QP-2: Columns must exist in schema
            Set<String> srcCols = schemaColumnsMap.get(srcTableLower);
            if (srcCols == null || !srcCols.contains(srcColLower)) {
                return ValidationResult.invalid("Column '" + rel.getSourceColumn() + "' does not exist in table '" + rel.getSourceTable() + "'.");
            }
            Set<String> tgtCols = schemaColumnsMap.get(tgtTableLower);
            if (tgtCols == null || !tgtCols.contains(tgtColLower)) {
                return ValidationResult.invalid("Column '" + rel.getTargetColumn() + "' does not exist in table '" + rel.getTargetTable() + "'.");
            }

            // QP-3: Relationship must exist in schema foreign keys
            boolean fkFound = false;
            if (schema.getActualRelationships() != null) {
                for (RelationshipDTO actualFk : schema.getActualRelationships()) {
                    if (actualFk != null && (matchesRelationship(rel, actualFk) || matchesRelationshipReverse(rel, actualFk))) {
                        fkFound = true;
                        break;
                    }
                }
            }

            if (!fkFound) {
                return ValidationResult.invalid("Relationship '" + rel.getSourceTable() + "." + rel.getSourceColumn() 
                        + " -> " + rel.getTargetTable() + "." + rel.getTargetColumn() 
                        + "' does not exist in schema foreign key metadata.");
            }
        }

        // QP-5: Connected Component & Self-Join Validation
        if (planTableMap.size() == 1) {
            // Single table query: relationships can be empty, or contain self-joins
            String singleTableLower = planTableMap.keySet().iterator().next();
            for (RelationshipDTO rel : relationships) {
                String srcTableLower = rel.getSourceTable().trim().toLowerCase();
                String tgtTableLower = rel.getTargetTable().trim().toLowerCase();
                if (!srcTableLower.equals(singleTableLower) || !tgtTableLower.equals(singleTableLower)) {
                    return ValidationResult.invalid("Single table plan contains relationship to different table: " + rel.getSourceTable() + " -> " + rel.getTargetTable());
                }
            }
        } else {
            // Multi-table query: build undirected graph and check single connected component
            Map<String, Set<String>> adjList = new HashMap<>();
            for (String tableLower : planTableMap.keySet()) {
                adjList.put(tableLower, new HashSet<>());
            }

            for (RelationshipDTO rel : relationships) {
                String srcTableLower = rel.getSourceTable().trim().toLowerCase();
                String tgtTableLower = rel.getTargetTable().trim().toLowerCase();
                if (adjList.containsKey(srcTableLower) && adjList.containsKey(tgtTableLower)) {
                    adjList.get(srcTableLower).add(tgtTableLower);
                    adjList.get(tgtTableLower).add(srcTableLower);
                }
            }

            // BFS traversal
            String startNode = planTableMap.keySet().iterator().next();
            Set<String> visited = new HashSet<>();
            Queue<String> queue = new LinkedList<>();

            visited.add(startNode);
            queue.add(startNode);

            while (!queue.isEmpty()) {
                String current = queue.poll();
                for (String neighbor : adjList.getOrDefault(current, Collections.emptySet())) {
                    if (!visited.contains(neighbor)) {
                        visited.add(neighbor);
                        queue.add(neighbor);
                    }
                }
            }

            if (visited.size() < planTableMap.size()) {
                return ValidationResult.invalid("Query plan contains disconnected or orphan tables. All selected tables must form a single connected component.");
            }
        }

        return ValidationResult.valid();
    }

    private boolean matchesRelationship(RelationshipDTO r1, RelationshipDTO r2) {
        if (r1 == null || r2 == null) return false;
        return equalsIgnoreCase(r1.getSourceTable(), r2.getSourceTable()) &&
               equalsIgnoreCase(r1.getSourceColumn(), r2.getSourceColumn()) &&
               equalsIgnoreCase(r1.getTargetTable(), r2.getTargetTable()) &&
               equalsIgnoreCase(r1.getTargetColumn(), r2.getTargetColumn());
    }

    private boolean matchesRelationshipReverse(RelationshipDTO r1, RelationshipDTO r2) {
        if (r1 == null || r2 == null) return false;
        return equalsIgnoreCase(r1.getSourceTable(), r2.getTargetTable()) &&
               equalsIgnoreCase(r1.getSourceColumn(), r2.getTargetColumn()) &&
               equalsIgnoreCase(r1.getTargetTable(), r2.getSourceTable()) &&
               equalsIgnoreCase(r1.getTargetColumn(), r2.getSourceColumn());
    }

    private boolean equalsIgnoreCase(String s1, String s2) {
        if (s1 == null || s2 == null) return false;
        return s1.trim().equalsIgnoreCase(s2.trim());
    }
}