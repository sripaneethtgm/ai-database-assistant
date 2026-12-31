package com.sripaneeth.aidatabaseassistant.service.impl;

import com.sripaneeth.aidatabaseassistant.dto.RelationshipDTO;
import com.sripaneeth.aidatabaseassistant.dto.SchemaDefinition;
import com.sripaneeth.aidatabaseassistant.service.SchemaService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class SchemaServiceImpl implements SchemaService {

    private final JdbcTemplate jdbcTemplate;

    public SchemaServiceImpl(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public SchemaDefinition getDatabaseSchema() {

        Map<String, Set<String>> tablesMap = new HashMap<>();
        Set<RelationshipDTO> actualRelationships = new HashSet<>();
        StringBuilder schemaString = new StringBuilder();

        String databaseName = jdbcTemplate.queryForObject("SELECT DATABASE()", String.class);

        List<Map<String, Object>> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = ?", databaseName);

        for (Map<String, Object> table : tables) {
            String tableName = (String) table.get("table_name");
            Set<String> columnsSet = new HashSet<>();

            schemaString.append("Table: ").append(tableName).append("\n");

            List<Map<String, Object>> columns = jdbcTemplate.queryForList(
                    "SELECT column_name, data_type FROM information_schema.columns WHERE table_schema = ? AND table_name = ?",
                    databaseName, tableName);

            for (Map<String, Object> column : columns) {
                String columnName = (String) column.get("column_name");
                columnsSet.add(columnName);
                schemaString.append("- ").append(columnName).append(": ").append(column.get("data_type")).append("\n");
            }
            tablesMap.put(tableName, columnsSet);
            schemaString.append("\n");
        }

        schemaString.append("Relationships:\n");
        List<Map<String, Object>> relationships = jdbcTemplate.queryForList(
                "SELECT table_name, column_name, referenced_table_name, referenced_column_name FROM information_schema.key_column_usage WHERE table_schema = ? AND referenced_table_name IS NOT NULL",
                databaseName);

        for (Map<String, Object> rel : relationships) {
            String table = (String) rel.get("table_name");
            String col = (String) rel.get("column_name");
            String refTable = (String) rel.get("referenced_table_name");
            String refCol = (String) rel.get("referenced_column_name");

            actualRelationships.add(new RelationshipDTO(table, col, refTable, refCol));
            schemaString.append("- ").append(table).append(".").append(col).append(" -> ").append(refTable).append(".").append(refCol).append("\n");
        }

        return new SchemaDefinition(tablesMap, actualRelationships, schemaString.toString());
    }
}
