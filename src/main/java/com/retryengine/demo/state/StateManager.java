package com.retryengine.demo.state;

import com.retryengine.demo.enms.Status;
import com.retryengine.demo.entity.Attempt;
import com.retryengine.demo.entity.Request;
import com.retryengine.demo.model.JobRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface StateManager {
    /**
     * Initialize a new job in the state machine.
     */
    Request initJob(JobRequest request);

    /**
     * Transition job to a new state (e.g. PENDING → RUNNING → COMPLETED).
     */
    void transition(UUID jobId, Status newState);

    /**
     * Mark job as failed with reason (does NOT necessarily mean final failure).
     */
    void transitionFailed(UUID jobId, String error);

    void transitionRetry(UUID jobId, Instant nextRetryAt);

    /**
     * Increment retry counter atomically.
     * Returns updated retry count.
     */
//    int incrementRetryCount(UUID jobId);

    int getRetryCount(UUID jobId);

    void transitionCompleted(UUID jobId, String body);

    /**
     * Set when the job is allowed to run again.
     */

    /**
     * Store successful result payload.
     */
//    void storeResult(UUID jobId, String result);

    /**
     * Get a snapshot of the current job state.
     */
    Request getSnapshot(UUID jobId);

    /**
     * Get all jobs that are ready to be processed.
     * (Used by worker polling loop)
     */


    /**
     * Check if job has reached a terminal state (COMPLETED or FAILED).
     */
    boolean isTerminal(UUID jobId);



}
