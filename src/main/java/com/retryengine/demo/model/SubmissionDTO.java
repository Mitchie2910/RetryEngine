package com.retryengine.demo.model;

import java.util.UUID;

public record SubmissionDTO(
        UUID requestId,
        String status
) {}
