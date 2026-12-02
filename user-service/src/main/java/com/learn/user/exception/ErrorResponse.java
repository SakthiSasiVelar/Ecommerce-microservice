package com.learn.user.exception;

import java.time.Instant;

public record ErrorResponse(
        Instant timestamp,
        int status,
        String message,
        String path,
        String correlationId) {
}
