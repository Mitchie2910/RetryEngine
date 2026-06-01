package com.retryengine.demo.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.retryengine.demo.enms.HttpMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Builder;

@Builder
public record JobRequest(
        @JsonProperty("url")
        @NotBlank
        String url,
                         @JsonProperty("method")
                         @NotNull
                         HttpMethod method,
                         @JsonProperty("body")
                         String body,
                         @Positive
                         Integer maxRetries,
                         @Positive
                         Integer backoffMs
                         ) {
    public JobRequest {
        if (maxRetries == null) {
            maxRetries = 5;
        }
        if (backoffMs == null) {
            backoffMs = 1000;
        }
    }
}
