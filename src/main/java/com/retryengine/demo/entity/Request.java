package com.retryengine.demo.entity;


import com.retryengine.demo.enms.HttpMethod;
import com.retryengine.demo.enms.Status;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "requests")
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class Request {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID uuid;

    String url;

    @Enumerated(EnumType.STRING)
    HttpMethod method;

    String body;

    @Enumerated(EnumType.STRING)
    Status status;

    int attemptCount;

    int maxRetries;

    int backoff;

    Instant nextRetryAt;

    String lastError;

    String result;

    @CreationTimestamp
    Instant createdAt;

    @UpdateTimestamp
    Instant updatedAt;

    @OneToMany(mappedBy = "request", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Attempt> attempts = new ArrayList<>();








}
