package com.manageros.ai.error;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps errors to RFC 9457 problem documents without echoing request content (which may be sensitive). */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AiServiceException.class)
    public org.springframework.http.ResponseEntity<ProblemDetail> handle(AiServiceException e) {
        if (e.status().is5xxServerError()) {
            log.warn("AI request failed: code={} cause={}", e.code(),
                    e.getCause() == null ? "-" : e.getCause().getClass().getSimpleName());
        }
        return org.springframework.http.ResponseEntity.status(e.status())
                .body(Problems.problem(e.status(), e.code(), e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public org.springframework.http.ResponseEntity<ProblemDetail> validation(MethodArgumentNotValidException e) {
        ProblemDetail pd = Problems.problem(HttpStatus.BAD_REQUEST, "validation-failed", "Request validation failed");
        pd.setProperty("fields", e.getBindingResult().getFieldErrors().stream().map(f -> f.getField()).distinct().toList());
        return org.springframework.http.ResponseEntity.badRequest().body(pd);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public org.springframework.http.ResponseEntity<ProblemDetail> unreadable(HttpMessageNotReadableException e) {
        return org.springframework.http.ResponseEntity.badRequest()
                .body(Problems.problem(HttpStatus.BAD_REQUEST, "malformed-request", "Request body could not be parsed"));
    }

    @ExceptionHandler({org.springframework.web.ErrorResponseException.class,
            org.springframework.web.servlet.resource.NoResourceFoundException.class,
            org.springframework.web.HttpRequestMethodNotSupportedException.class,
            org.springframework.web.HttpMediaTypeNotSupportedException.class,
            org.springframework.web.bind.MissingRequestHeaderException.class})
    public org.springframework.http.ResponseEntity<ProblemDetail> framework(Exception e) {
        org.springframework.web.ErrorResponse er = (org.springframework.web.ErrorResponse) e;
        return org.springframework.http.ResponseEntity.status(er.getStatusCode()).body(er.getBody());
    }

    @ExceptionHandler(Exception.class)
    public org.springframework.http.ResponseEntity<ProblemDetail> unexpected(Exception e) {
        log.error("Unexpected AI service error: {}", e.getClass().getName());
        return org.springframework.http.ResponseEntity.internalServerError()
                .body(Problems.problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Unexpected error"));
    }
}
