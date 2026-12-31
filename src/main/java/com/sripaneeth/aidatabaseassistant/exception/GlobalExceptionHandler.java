package com.sripaneeth.aidatabaseassistant.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(SchemaRetrievalException.class)
    public ResponseEntity<Map<String, String>> handleSchemaRetrievalException(
            SchemaRetrievalException e
    ) {
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of(
                        "error", e.getMessage()
                ));
    }

    @ExceptionHandler(GeminiServiceException.class)
    public ResponseEntity<Map<String, String>> handleGeminiServiceException(
            GeminiServiceException e
    ) {
        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of(
                        "error", e.getMessage()
                ));
    }

    @ExceptionHandler(SqlExecutionException.class)
    public ResponseEntity<Map<String, String>> handleSqlExecutionException(
            SqlExecutionException e
    ) {
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of(
                        "error", e.getMessage()
                ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleGenericException(
            Exception e
    ) {
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of(
                        "error", "An unexpected error occurred"
                ));
    }
}