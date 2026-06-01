package com.retryengine.demo.state;

import com.retryengine.demo.entity.Attempt;
import com.retryengine.demo.entity.Request;
import com.retryengine.demo.repository.AttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
public class AttemptStateManager {

    private final AttemptRepository attemptRepository;

    public void persistSuccess(Request request, int status, int attemptNumber, long backoff){
        Attempt attempt = Attempt.builder()
                .request(request)
                .attemptNumber(attemptNumber+1)
                .success(true)
                .httpStatus(status)
                .errorMessage("")
                .backoff(backoff)
                .build();
        attemptRepository.save(attempt);
    }

    public void persistFailure(Request request, int status, int attemptNumber, String errorMessage, long backoff){
        Attempt attempt = Attempt.builder()
                .request(request)
                .attemptNumber(attemptNumber+1)
                .success(false)
                .httpStatus(status)
                .errorMessage(errorMessage)
                .backoff(backoff)
                .build();
        attemptRepository.save(attempt);
    }

}
