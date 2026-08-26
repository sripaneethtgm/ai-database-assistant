package com.sripaneeth.aidatabaseassistant.dto;


import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.Map;

@Getter
@Setter
public class QueryResponse {

    String generatedSql;

    boolean valid;

    String message;

    List<Map<String, Object>> data;
}
