package com.sripaneeth.aidatabaseassistant.controller;


import com.sripaneeth.aidatabaseassistant.dto.QueryRequest;
import com.sripaneeth.aidatabaseassistant.dto.QueryResponse;
import com.sripaneeth.aidatabaseassistant.service.QueryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class QueryController {

    private final QueryService queryService;

    public QueryController(QueryService queryService) {
        this.queryService = queryService;
    }

//    @PostMapping("/query")
//    public ResponseEntity<QueryResponse> processQuery(@RequestBody @Valid QueryRequest request) {
//        QueryResponse response = queryService.process(request);
//        return ResponseEntity.ok(response);
//    }


    @PostMapping("/query")
    public ResponseEntity<QueryResponse> processQuery(@RequestBody QueryRequest request) {

        QueryResponse response = queryService.process(request);
        return ResponseEntity.ok(response);
    }

}
