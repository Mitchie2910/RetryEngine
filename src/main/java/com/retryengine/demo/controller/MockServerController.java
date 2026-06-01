package com.retryengine.demo.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MockServerController — simulates a flaky external service.
 *
 * Run this alongside your retry engine on a different port (e.g. 8081).
 * Add to application-mock.properties:
 *   server.port=8081
 *
 * Or launch as a completely separate Spring Boot app (recommended).
 */
@RestController
@RequestMapping("/mock")
public class MockServerController {

    // Per-endpoint hit counters — key is the endpoint name
    private final Map<String, AtomicInteger> hitCounters = new ConcurrentHashMap<>();

    // ─────────────────────────────────────────────────────────────
    // 1. FLAKY ENDPOINT — fails N times then succeeds
    //    Default: fails 3 times, succeeds on 4th hit
    //    Query param ?failTimes=N overrides the threshold (first call sets it)
    // ─────────────────────────────────────────────────────────────
    private final Map<String, Integer> failThresholds = new ConcurrentHashMap<>();

    @RequestMapping(value = "/flaky", method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<Map<String, Object>> flaky(
            @RequestParam(value = "failTimes", defaultValue = "3") int failTimes,
            @RequestParam(value = "id", defaultValue = "default") String id) {

        String key = "flaky-" + id;
        hitCounters.putIfAbsent(key, new AtomicInteger(0));
        failThresholds.putIfAbsent(key, failTimes);

        int threshold = failThresholds.get(key);
        int count = hitCounters.get(key).incrementAndGet();

        System.out.printf("[MOCK /flaky id=%s] hit #%d — threshold=%d%n", id, count, threshold);

        if (count <= threshold) {
            // Still failing
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of(
                            "error", "Service temporarily unavailable",
                            "attempt", count,
                            "willSucceedAfter", threshold,
                            "timestamp", Instant.now().toString()
                    ));
        }

        // Success
        return ResponseEntity.ok(Map.of(
                "message", "Success after " + (count - 1) + " failure(s)",
                "attempt", count,
                "timestamp", Instant.now().toString()
        ));
    }

    // ─────────────────────────────────────────────────────────────
    // 2. ALWAYS-500 ENDPOINT — exhausts maxRetries (dead-letter test)
    // ─────────────────────────────────────────────────────────────
    @RequestMapping(value = "/always-fail", method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<Map<String, Object>> alwaysFail() {
        System.out.println("[MOCK /always-fail] returning 500");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of(
                        "error", "Permanent server error",
                        "timestamp", Instant.now().toString()
                ));
    }

    // ─────────────────────────────────────────────────────────────
    // 3. ALWAYS-404 ENDPOINT — 4xx, must NOT be retried
    // ─────────────────────────────────────────────────────────────
    @RequestMapping(value = "/not-found", method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<Map<String, Object>> notFound() {
        System.out.println("[MOCK /not-found] returning 404 — should not be retried");
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of(
                        "error", "Resource not found",
                        "timestamp", Instant.now().toString()
                ));
    }

    // ─────────────────────────────────────────────────────────────
    // 4. ALWAYS-400 ENDPOINT — bad request, also must NOT be retried
    // ─────────────────────────────────────────────────────────────
    @RequestMapping(value = "/bad-request", method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<Map<String, Object>> badRequest() {
        System.out.println("[MOCK /bad-request] returning 400 — should not be retried");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of(
                        "error", "Bad request — invalid payload",
                        "timestamp", Instant.now().toString()
                ));
    }

    // ─────────────────────────────────────────────────────────────
    // 5. SLOW ENDPOINT — simulates timeout (use with your client timeout config)
    // ─────────────────────────────────────────────────────────────
    @RequestMapping(value = "/slow", method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<Map<String, Object>> slow(
            @RequestParam(value = "delayMs", defaultValue = "10000") long delayMs) throws InterruptedException {
        System.out.printf("[MOCK /slow] sleeping %dms to trigger timeout%n", delayMs);
        Thread.sleep(delayMs);
        return ResponseEntity.ok(Map.of("message", "Finally responded after " + delayMs + "ms"));
    }

    // ─────────────────────────────────────────────────────────────
    // 6. RESET — resets hit counters so tests are repeatable
    // ─────────────────────────────────────────────────────────────
    @PostMapping("/reset")
    public ResponseEntity<Map<String, Object>> reset(
            @RequestParam(value = "id", defaultValue = "default") String id) {
        String key = "flaky-" + id;
        hitCounters.remove(key);
        failThresholds.remove(key);
        System.out.printf("[MOCK /reset] cleared counters for id=%s%n", id);
        return ResponseEntity.ok(Map.of(
                "message", "Counters reset for id=" + id,
                "timestamp", Instant.now().toString()
        ));
    }

    // ─────────────────────────────────────────────────────────────
    // 7. STATUS — shows current counters (useful for debugging)
    // ─────────────────────────────────────────────────────────────
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status() {
        Map<String, Integer> counts = new ConcurrentHashMap<>();
        hitCounters.forEach((k, v) -> counts.put(k, v.get()));
        return ResponseEntity.ok(Map.of(
                "hitCounts", counts,
                "failThresholds", failThresholds,
                "timestamp", Instant.now().toString()
        ));
    }
}