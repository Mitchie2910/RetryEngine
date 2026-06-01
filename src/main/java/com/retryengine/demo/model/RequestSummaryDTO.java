package com.retryengine.demo.model;

import com.retryengine.demo.enms.HttpMethod;
import com.retryengine.demo.enms.Status;

import java.time.Instant;
import java.util.UUID;

public record RequestSummaryDTO(
        UUID uuid,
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
        Instant updatedAt
) {
}
