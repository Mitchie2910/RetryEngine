package com.retryengine.demo.controller;

import com.retryengine.demo.enms.Status;
import com.retryengine.demo.model.JobRequest;
import com.retryengine.demo.model.RequestDTO;
import com.retryengine.demo.model.RequestSummaryDTO;
import com.retryengine.demo.model.SubmissionDTO;
import com.retryengine.demo.service.ApiService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@RestController
@RequiredArgsConstructor
public class Controller {
    private final ApiService apiService;

    @GetMapping("/requests")
    public CompletableFuture<List<RequestSummaryDTO>> listRequests(
            @RequestParam(required = false) Status status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return apiService.listRequests(status, page, size);
    }

    @GetMapping("requests/{id}")
    public CompletableFuture<RequestDTO> getRequest(
            @PathVariable UUID id
    ) {
        return apiService.getRequest(id);
    }

    @PostMapping("/request")
    public CompletableFuture<SubmissionDTO> submitJob(
            @RequestBody JobRequest request
            ){
        return apiService.submitJob(request);
    }
}
