package com.sripaneeth.aidatabaseassistant.dto;

import lombok.Data;
import java.util.Map;
import java.util.Set;

@Data
public class SchemaDefinition {
    private final Map<String, Set<String>> tables; // Table Name -> Columns
    private final Set<RelationshipDTO> actualRelationships;
    private final String schemaString;
}
