package com.retryengine.demo.retry;

import com.retryengine.demo.client.HttpExecutor;

import com.retryengine.demo.entity.Request;
import com.retryengine.demo.exception.NonretryableException;
import com.retryengine.demo.exception.RetryableException;
import com.retryengine.demo.state.AttemptStateManager;
import com.retryengine.demo.state.RetryStateManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

import java.time.Instant;
import java.util.UUID;

@Component
@Slf4j
@RequiredArgsConstructor
public class RetryPolicy {

    private final RetryStateManager stateManager;
    private final HttpExecutor executor;
    private final AttemptStateManager attemptStateManager;

    public void execute(Request request) {

        int attempt = stateManager.getRetryCount(request.getUuid());
        int maxRetries = request.getMaxRetries();
        UUID jobId = request.getUuid();
        int initialDelay = request.getBackoff();

        try {

            ResponseEntity<String> response = executor.execute(request);

            if (response.getStatusCode().is4xxClientError()) {

                stateManager.transitionFailed(
                        jobId,
                        "Client error returned: " + response.getBody());

                attemptStateManager.persistFailure(
                        request,
                        response.getStatusCode().value(),
                        attempt,
                        "Client error",
                        calculateBackoff(attempt, initialDelay));

                return;
            }

            if (response.getStatusCode().is5xxServerError()) {

                if (attempt >= maxRetries) {

                    stateManager.transitionFailed(
                            jobId,
                            "Maximum retries reached: " + maxRetries);

                    attemptStateManager.persistFailure(
                            request,
                            response.getStatusCode().value(),
                            attempt,
                            "Maximum retries reached: " + maxRetries,
                            calculateBackoff(attempt, initialDelay)
                            );

                    return;
                }

                long sleepMillis = calculateBackoff(attempt, initialDelay);
                Instant nextRetryAt = Instant.now().plusMillis(sleepMillis);

                attemptStateManager.persistFailure(
                        request,
                        response.getStatusCode().value(),
                        attempt,
                        "Retry",
                        sleepMillis);

                stateManager.transitionRetry(jobId, nextRetryAt);

                return;
            }

            stateManager.transitionCompleted(jobId, response.getBody());

            attemptStateManager.persistSuccess(
                    request,
                    response.getStatusCode().value(),
                    attempt,
                    calculateBackoff(attempt, initialDelay));

        } catch (Exception e) {

            log.error("Unexpected execution error", e);

            stateManager.transitionFailed(jobId, e.getMessage());

            attemptStateManager.persistFailure(
                    request,
                    0,
                    attempt,
                    e.getMessage(),
                    calculateBackoff(attempt, initialDelay));
            return;
        }
    }

    private long calculateBackoff(int attempt, int initialDelay){
        long exponentialDelay = initialDelay * (1L << attempt);
        double jitter = 0.8+(Math.random() * 0.4);
        return (long) (exponentialDelay * jitter);
    }
}
