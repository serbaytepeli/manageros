package com.manageros.core.common.error;

import org.springframework.http.HttpStatus;

public class ConflictException extends ApiException {

    public ConflictException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }

    public static void checkVersion(Long expected, Long actual) {
        if (expected != null && !expected.equals(actual)) {
            throw new ConflictException("version-conflict",
                    "The record was modified by another request. Reload and try again.");
        }
    }
}
