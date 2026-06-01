package com.retryengine.demo.worker;

import com.retryengine.demo.entity.Request;
import com.retryengine.demo.repository.RequestRepository;
import com.retryengine.demo.retry.RetryPolicy;
import com.retryengine.demo.state.RetryStateManager;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
@RequiredArgsConstructor
@EnableAsync
public class Worker {

    private final RetryPolicy retryPolicy;
    private final RequestRepository requestRepository;

    @Scheduled(fixedRate = 500)
    @Transactional
    @Async
    public void process(){
        List<Request> requests = requestRepository.findReadyRequests(Instant.now(), 10);
        for(Request request: requests){
            retryPolicy.execute(request);
        }
    }

}
