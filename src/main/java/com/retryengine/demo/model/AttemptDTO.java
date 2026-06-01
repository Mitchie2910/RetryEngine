package com.retryengine.demo.model;

import java.time.Instant;
import java.util.UUID;

public record AttemptDTO(
        UUID id,
        int attemptNumber,
        boolean success,
        int httpStatus,
        String errorMessage,
        long backoff,
        Instant occurredAt
) {
}
