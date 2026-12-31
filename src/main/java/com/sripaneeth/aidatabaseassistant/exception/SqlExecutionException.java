package com.sripaneeth.aidatabaseassistant.exception;

public class SqlExecutionException extends RuntimeException {

    public SqlExecutionException(String message, Throwable cause) {
        super(message, cause);
    }
}