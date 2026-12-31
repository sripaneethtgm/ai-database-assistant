package com.sripaneeth.aidatabaseassistant.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@AllArgsConstructor
@EqualsAndHashCode
public class RelationshipDTO {
    private String sourceTable;
    private String sourceColumn;
    private String targetTable;
    private String targetColumn;
}
