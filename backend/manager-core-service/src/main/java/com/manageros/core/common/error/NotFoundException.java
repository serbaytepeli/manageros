package com.manageros.core.common.error;

import org.springframework.http.HttpStatus;

public class NotFoundException extends ApiException {

    public NotFoundException(String code, String message) {
        super(HttpStatus.NOT_FOUND, code, message);
    }

    public static NotFoundException of(String resource) {
        return new NotFoundException(resource + "-not-found", resource + " not found");
    }
}
