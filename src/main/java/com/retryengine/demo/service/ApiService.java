package com.retryengine.demo.service;

import com.retryengine.demo.enms.Status;
import com.retryengine.demo.entity.Attempt;
import com.retryengine.demo.entity.Request;
import com.retryengine.demo.model.*;
import com.retryengine.demo.repository.AttemptRepository;
import com.retryengine.demo.repository.RequestRepository;
import com.retryengine.demo.state.RetryStateManager;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@RequiredArgsConstructor
@Service
public class ApiService {

    private final RequestRepository requestRepository;
    private final RetryStateManager retryStateManager;
    private final Executor executor;

    public CompletableFuture<List<RequestSummaryDTO>> listRequests(Status status, int page, int size){
        return CompletableFuture.supplyAsync(()->{
            Pageable pageable = PageRequest.of(
                    page,
                    size,
                    Sort.by(Sort.Direction.DESC, "createdAt")
            );

            Page<Request> requests;

            if (status != null) {
                requests = requestRepository.findByStatus(status, pageable);
            } else {
                requests = requestRepository.findAll(pageable);
            }

            return requests.stream()
                    .map(this::toSummaryDto)
                    .toList();
        }, executor);
    }

    public CompletableFuture<RequestDTO>getRequest(UUID id){
        return CompletableFuture.supplyAsync(()-> requestRepository.findByIdWithAttempts(id)
                 .map(this::requestDTO)
                 .orElseThrow(), executor);
    }

    public CompletableFuture<SubmissionDTO> submitJob(JobRequest request) {

       return CompletableFuture.supplyAsync(()-> toDto(
               retryStateManager.initJob(request)
       ), executor);
    }


    private RequestDTO requestDTO(Request request) {
        return new RequestDTO(
                request.getUuid(),
                request.getUrl(),
                request.getMethod(),
                request.getStatus(),
                request.getAttemptCount(),
                request.getMaxRetries(),
                request.getBackoff(),
                request.getNextRetryAt(),
                request.getLastError(),
                request.getResult(),
                request.getCreatedAt(),
                request.getUpdatedAt(),
                request.getAttempts()
                        .stream()
                        .map(this::toDto)
                        .toList()
        );
    }

    private AttemptDTO toDto(Attempt attempt) {
        return new AttemptDTO(
                attempt.getId(),
                attempt.getAttemptNumber(),
                attempt.isSuccess(),
                attempt.getHttpStatus(),
                attempt.getErrorMessage(),
                attempt.getBackoff(),
                attempt.getOccurredAt()
        );
    }

    private SubmissionDTO toDto (Request initRequest){
        return new SubmissionDTO(
                initRequest.getUuid(),
                initRequest.getStatus().name().toLowerCase()
        );
    }

    private RequestSummaryDTO toSummaryDto (Request request){
        if (request == null) return null;

        return new RequestSummaryDTO(
                request.getUuid(),
                request.getUrl(),
                request.getMethod(),
                request.getStatus(),
                request.getAttemptCount(),
                request.getMaxRetries(),
                request.getBackoff(),
                request.getNextRetryAt(),
                request.getLastError(),
                request.getResult(),
                request.getCreatedAt(),
                request.getUpdatedAt()
        );
    }
}
