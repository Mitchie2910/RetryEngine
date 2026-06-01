package com.retryengine.demo.state;

import com.retryengine.demo.enms.HttpMethod;
import com.retryengine.demo.enms.Status;
import com.retryengine.demo.entity.Attempt;
import com.retryengine.demo.entity.Request;
import com.retryengine.demo.model.JobRequest;
import com.retryengine.demo.repository.AttemptRepository;
import com.retryengine.demo.repository.RequestRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RetryStateManager implements StateManager{


    private final RequestRepository requestRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Request initJob(JobRequest request) {

       Request initializedRequest = Request.builder()
                .url(request.url())
                .method(request.method())
                .body(request.body())
               .createdAt(Instant.now())
                .status(Status.PENDING)
               .maxRetries(request.maxRetries())
               .backoff(request.backoffMs())
               .nextRetryAt(Instant.now())
               .attemptCount(0)
                .build();

       requestRepository.save(initializedRequest);
       return initializedRequest;
    }

    @Override
    public void transition(UUID jobId, Status newState) {
        Request request =requestRepository.findById(jobId).orElseThrow();

        request.setStatus(newState);
        request.setUpdatedAt(Instant.now());

        requestRepository.save(request);
    }

    @Transactional
    @Override
    public void transitionRetry(UUID jobId, Instant retryAt) {
        Request request =entityManager.getReference(Request.class, jobId);
        request.setAttemptCount(request.getAttemptCount()+1);

        request.setStatus(Status.RETRYING);
        request.setNextRetryAt(retryAt);
    }

    @Transactional
    @Override
    public void transitionCompleted(UUID jobId, String result) {

        requestRepository.incrementAttempt(jobId, Instant.now());
        Request request =entityManager.getReference(Request.class, jobId);


        request.setAttemptCount(request.getAttemptCount()+1);
        request.setStatus(Status.COMPLETED);
        request.setResult(result);
    }

    @Transactional
    @Override
    public void transitionFailed(UUID jobId, String error) {
        Request request =entityManager.getReference(Request.class, jobId);
        request.setAttemptCount(request.getAttemptCount()+1);

        request.setStatus(Status.FAILED);
        request.setLastError(error);
    }

//    @Transactional
//    @Override
//    public int incrementRetryCount(UUID jobId) {
//
//        return requestRepository.incrementAndGet(jobId, Instant.now());
//    }

    @Override
    public int getRetryCount(UUID jobId) {
        return requestRepository.getAttemptCount(jobId);
    }

//    @Override
//    public void updateNextRetryAt(UUID jobId, Instant nextRetryAt) {
//        requestRepository.updateNextRetryAt(jobId, nextRetryAt);
//    }

//    @Override
//    public void storeResult(UUID jobId, String result) {
//        requestRepository.storeResult(jobId, result);
//    }

    @Override
    public Request getSnapshot(UUID jobId) {
        return requestRepository.findById(jobId).orElseThrow();
    }



    @Override
    public boolean isTerminal(UUID jobId) {
        Request request = getSnapshot(jobId);
        return request.getStatus() == Status.COMPLETED || request.getStatus() == Status.FAILED;
    }
}
