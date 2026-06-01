package com.retryengine.demo.model;

import com.retryengine.demo.enms.HttpMethod;
import com.retryengine.demo.enms.Status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RequestDTO(
        UUID id,
        String url,
        HttpMethod method,
        Status status,
        int attemptCount,
        int maxRetries,
        int backoff,
        Instant nextRetryAt,
        String lastError,
        String result,
        Instant createdAt,
        Instant updatedAt,
        List<AttemptDTO> attempts
) {
}
