package com.retryengine.demo.repository;

import com.retryengine.demo.enms.Status;
import com.retryengine.demo.entity.Request;
import jakarta.transaction.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RequestRepository extends JpaRepository<Request, UUID> {
    @Modifying
    @Query(
            value = """
        UPDATE requests
        SET attempt_count = attempt_count + 1,
                    updated_at = :now
        WHERE uuid = :id
        """,
            nativeQuery = true
    )
    void incrementAttempt(@Param("id") UUID id, @Param("now") Instant updatedAt);

    @Query("SELECT r.attemptCount FROM Request r WHERE r.id = :id")
    int getAttemptCount(@Param("id") UUID id);

    @Query("""
    select r from Request r
    left join fetch r.attempts
    where r.uuid = :id
""")
    Optional<Request> findByIdWithAttempts(UUID id);

//    @Modifying
//    @Query("""
//    update Request r
//    set r.nextRetryAt = :nextRetryAt,
//    r.updatedAt = CURRENT_TIMESTAMP
//    where r.id = :id
//""")
//    void updateNextRetryAt(
//            @Param("id") UUID id,
//            @Param("nextRetryAt") Instant nextRetryAt
//    );

//    @Modifying
//    @Query("""
//    update Request r
//    set r.result = :result,
//    r.updatedAt = CURRENT_TIMESTAMP
//    where r.uuid = :id
//""")
//    void storeResult(
//            @Param("id") UUID id,
//            @Param("result") String result
//    );

    @Query(value = """
    SELECT *
    FROM requests
    WHERE status IN ('PENDING', 'RETRYING')
      AND next_retry_at <= :now
    ORDER BY next_retry_at ASC
    FOR UPDATE SKIP LOCKED
    LIMIT :limit
""", nativeQuery = true)
    List<Request> findReadyRequests(
            @Param("now") Instant now,
            @Param("limit") int limit
    );

    Page<Request> findByStatus(Status status, Pageable pageable);
}
