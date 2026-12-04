package com.manageros.ai.error;

import org.springframework.http.HttpStatus;

/** An error with a stable machine-readable code that is safe to return to the core service. */
public class AiServiceException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public AiServiceException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public AiServiceException(HttpStatus status, String code, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public static AiServiceException invalidOutput(String detail) {
        return new AiServiceException(HttpStatus.BAD_GATEWAY, "ai-invalid-output", detail);
    }

    public static AiServiceException providerUnavailable(String detail, Throwable cause) {
        return new AiServiceException(HttpStatus.SERVICE_UNAVAILABLE, "ai-provider-unavailable", detail, cause);
    }
}
