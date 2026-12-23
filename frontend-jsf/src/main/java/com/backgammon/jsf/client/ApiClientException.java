package com.backgammon.jsf.client;

public class ApiClientException extends RuntimeException {

    private final int status;

    public ApiClientException(String message) {
        this(message, 0, null);
    }

    public ApiClientException(String message, int status) {
        this(message, status, null);
    }

    public ApiClientException(String message, int status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }

    public boolean isUnauthorized() {
        return status == 401;
    }
}
