package com.sripaneeth.aidatabaseassistant.service;

import com.sripaneeth.aidatabaseassistant.dto.QueryRequest;
import com.sripaneeth.aidatabaseassistant.dto.QueryResponse;

public interface QueryService {

    QueryResponse process(QueryRequest queryRequest);
}
