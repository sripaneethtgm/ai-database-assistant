package com.sripaneeth.aidatabaseassistant.dto;

import lombok.Data;
import java.util.Set;
import java.util.stream.Collectors;

@Data
public class QueryPlan {
    private final Set<String> tables;
    private final Set<RelationshipDTO> relationships;

    public String toCanonicalString() {
        StringBuilder sb = new StringBuilder();
        sb.append("TABLES:\n");
        tables.forEach(t -> sb.append(t).append("\n"));
        sb.append("RELATIONSHIPS:\n");
        relationships.forEach(r -> sb.append(r.getSourceTable())
                .append(".")
                .append(r.getSourceColumn())
                .append(" -> ")
                .append(r.getTargetTable())
                .append(".")
                .append(r.getTargetColumn())
                .append("\n"));
        return sb.toString();
    }
}
