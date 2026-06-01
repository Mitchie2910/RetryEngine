# RetryEngine

A Spring Boot service that queues outbound HTTP requests and retries failed ones using exponential backoff with jitter. PostgreSQL is the queue — no external broker needed.

---

## Setup

### Prerequisites
- Java 21+
- Docker (for Postgres)

### Install & Start

```bash
git clone https://github.com/Mitchie2910/RetryEngine.git
cd RetryEngine

# Start Postgres
docker compose up -d

# Set env vars
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/mydatabase
export SPRING_DATASOURCE_USERNAME=myuser
export SPRING_DATASOURCE_PASSWORD=secret

# Run
./mvnw spring-boot:run
```

Server starts on `http://localhost:8080`. The worker polls every 500ms automatically.

---

## API & curl Commands

### `POST /request` — Submit a job

```bash
curl -X POST http://localhost:8080/request \
  -H "Content-Type: application/json" \
  -d '{
    "url": "http://localhost:8080/mock/flaky?failTimes=3",
    "method": "GET",
    "maxRetries": 5,
    "backoffMs": 1000
  }'
```

| Field | Required | Default | Description |
|---|---|---|---|
| `url` | ✅ | — | Target URL |
| `method` | ✅ | — | `GET`, `POST`, `PUT`, `DELETE` |
| `body` | ❌ | null | JSON string for POST/PUT |
| `maxRetries` | ❌ | 5 | Max retry attempts before `FAILED` |
| `backoffMs` | ❌ | 1000 | Base delay in ms for backoff calculation |

**Response:**
```json
{ "requestId": "3fa85f64-...", "status": "pending" }
```

---

### `GET /requests` — List all requests

```bash
curl http://localhost:8080/requests

# Filter by status: PENDING, RETRYING, COMPLETED, FAILED
curl "http://localhost:8080/requests?status=FAILED"

# Paginate
curl "http://localhost:8080/requests?page=0&size=10"
```

---

### `GET /requests/{id}` — Get request + full attempt history

```bash
curl http://localhost:8080/requests/3fa85f64-5717-4562-b3fc-2c963f66afa6
```

---

### Mock server endpoints (built-in, same app)

Useful for testing retry scenarios without an external service.

```bash
# Fails 3 times, succeeds on 4th hit
curl http://localhost:8080/mock/flaky?failTimes=3

# Always 500 — exhausts retries
curl http://localhost:8080/mock/always-fail

# 404 — should NOT be retried
curl http://localhost:8080/mock/not-found

# 400 — should NOT be retried
curl http://localhost:8080/mock/bad-request

# Slow response — triggers client timeout
curl "http://localhost:8080/mock/slow?delayMs=10000"

# Reset flaky counters between tests
curl -X POST http://localhost:8080/mock/reset

# Check hit counts
curl http://localhost:8080/mock/status
```

---

## Architecture

![Retry Flow](images/img.png)

**Notable design choices:**

- **`FOR UPDATE SKIP LOCKED`** — prevents two worker threads from picking up the same row simultaneously. Safe for multi-threaded execution without explicit locking logic.
- **`nextRetryAt` in the DB, not in memory** — if the app restarts mid-backoff, no jobs are lost. The worker re-discovers them on the next poll.
- **Attempts table is append-only** — nothing is mutated after the fact; you get a full audit trail.
- **ThreadPoolTaskExecutor (5–10 threads)** — async API responses and parallel job processing without blocking request threads.

---

## Core Concepts

### Why exponential backoff?

When a downstream service returns `500`, retrying immediately usually just gets another `500` — the service is overloaded and needs time to recover. Exponential backoff doubles the wait with each failure:

```java
long exponentialDelay = initialDelay * (1L << attempt);
// attempt 0 → 1000ms, attempt 1 → 2000ms, attempt 2 → 4000ms...
```

This gives the remote service room to breathe instead of hammering it harder.

### Why jitter?

Without jitter, every job that failed at the same time will retry at the same time — a synchronized wave that causes the exact spike you're trying to avoid. The engine applies multiplicative jitter to spread retries across a window:

```java
double jitter = 0.8 + (Math.random() * 0.4); // between 0.8x and 1.2x
return (long) (exponentialDelay * jitter);
```

So instead of 50 jobs all retrying at exactly t+2000ms, they scatter across ~1600ms–2400ms.

### Why some errors shouldn't be retried?

**5xx errors** are the server's fault — transient, likely to resolve. Worth retrying.

**4xx errors** are the client's fault — the request itself is wrong. A `400` won't fix itself if you send the same payload again. A `404` means the resource doesn't exist. Retrying wastes resources and delays surfacing the real problem.


---

## Sample Output — `GET /requests/{id}`

Request that hit `/mock/flaky?failTimes=3`, so it failed 3 times before succeeding:

```json
{
  "uuid": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "url": "http://localhost:8080/mock/flaky?failTimes=3",
  "method": "GET",
  "status": "COMPLETED",
  "attemptCount": 4,
  "maxRetries": 5,
  "backoffMs": 1000,
  "nextRetryAt": "2025-06-01T09:00:00.000Z",
  "lastError": null,
  "result": "{\"message\":\"Success after 3 failure(s)\",\"attempt\":4}",
  "createdAt": "2025-06-01T09:00:00.112Z",
  "updatedAt": "2025-06-01T09:00:22.887Z",
  "attempts": [
    {
      "attemptNumber": 0,
      "success": false,
      "httpStatus": 500,
      "errorMessage": "Retry",
      "backoff": 987,
      "occurredAt": "2025-06-01T09:00:00.891Z"
    },
    {
      "attemptNumber": 1,
      "success": false,
      "httpStatus": 500,
      "errorMessage": "Retry",
      "backoff": 2134,
      "occurredAt": "2025-06-01T09:00:02.109Z"
    },
    {
      "attemptNumber": 2,
      "success": false,
      "httpStatus": 500,
      "errorMessage": "Retry",
      "backoff": 3891,
      "occurredAt": "2025-06-01T09:00:05.003Z"
    },
    {
      "attemptNumber": 3,
      "success": true,
      "httpStatus": 200,
      "errorMessage": null,
      "backoff": 8244,
      "occurredAt": "2025-06-01T09:00:22.887Z"
    }
  ]
}
```

Backoffs: ~987ms → ~2134ms → ~3891ms — roughly doubling each time, with jitter scattering the exact values.

---

## What I Struggled With

**Getting `FOR UPDATE SKIP LOCKED` right.** I initially wrote the worker without row-level locking. With a thread pool of 5–10 workers polling every 500ms, multiple threads would pick up the same job and fire duplicate HTTP requests. `FOR UPDATE SKIP LOCKED` — a Postgres-specific clause — solved it cleanly: each row gets locked by the first thread that claims it, and others skip past it. Getting that into a `@Query` with `nativeQuery = true` took trial and error.

**The `@Scheduled` + `@Async` interaction.** `@Scheduled` methods run on a single-threaded scheduler by default. Adding `@Async` on the same method was supposed to offload work to the thread pool, but it silently did nothing at first because the `@EnableAsync` annotation was on the `Worker` class itself (same class as the `@Scheduled` method) — Spring proxying doesn't intercept self-calls. Moving `@EnableAsync` to a config class and calling the async method correctly fixed it.

**Managing state across transactions.** Using `entityManager.getReference()` vs `repository.findById()` tripped me up. `getReference()` returns a proxy that doesn't hit the DB until a field is accessed — inside a `@Transactional` method that's fine, but I had cases where the transaction had closed before accessing the proxy, causing `LazyInitializationException`. The fix was being deliberate about which methods needed a live entity vs a proxy.

**Many-to-One relationship between Attempt entities and Request entites**: I struggled with the relationship initially. I later figured out that the attempt rows linked to the a request entity should be lazily loaded so as avoid the N+1 error. The attempt rows are only loaded along with the request entity when returning a single request instance. 

---

## What I Learned

**`FOR UPDATE SKIP LOCKED` I learned how to lock rows for processing. In addition, I learned that the `@Transactional` annotation should be used when calling locked queries for the purpose of releasing the locks upon commits of the transaction 

**`@Scheduled` + `@Async` needs a careful setup.** Spring's proxy model means annotations on the same class don't compose the way you'd expect. Pulling config into `SchedulerConfig` and `ExecutorConfig` made the wiring explicit and correct.

**Spring's `RestClient` (not `RestTemplate`).** . I learned that when building the `RestClient`, a custom error handler should be defined which would allow 4xx and 5xx errors to be returned to the calling method.

**Java records for DTOs.** `JobRequest` is a record. It's concise, immutable, and works seamlessly with Jackson and Bean Validation. No more boilerplate `@Data` classes for request/response models.

**Efficient querying** Mid-project I realized I was writing inefficient, expensive queries. Up to four I/O operations for a single task. I then learned about using the `EntityReference` API to make updates to a database row without having to query for the entire row. In addition, I learned how to use native SQL queries to reduce I/O operations and increase query performance.
I basically learned the limits of ORMs and figured out how to strike a balance with native queries.

---

## Resources

- [Exponential Backoff and Jitter — AWS Architecture Blog](https://aws.amazon.com/blogs/architecture/exponential-backoff-and-jitter/) — canonical reference on jitter strategies; directly informed the `0.8 + random * 0.4` multiplier approach
- [PostgreSQL `FOR UPDATE SKIP LOCKED` docs](https://www.postgresql.org/docs/current/sql-select.html#SQL-FOR-UPDATE-SHARE) — official docs on the locking clause
- [Spring `@Scheduled` + `@Async` with thread pool](https://spring.io/guides/gs/async-method/) — Spring guide that clarified the proxy/self-invocation problem
- [Spring `RestClient` migration guide](https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/web/client/RestClient.html) — reference for replacing `RestTemplate`
- [Baeldung: Spring `@Transactional` pitfalls](https://www.baeldung.com/transaction-configuration-with-jpa-and-spring) — helped me understand `entityManager.getReference()` vs loading a full entity

---

## Why This Made Me a Better Backend Developer

I am now able to reason about concurrency at the database layer. I now know how to lock rows so other workers do not duplicate work.

I am now able to design to accommodate failures. I can now reason about failures, rather than designing for the happy path of the program flow.

I know how to build background workers that can easily be scaled, without worrying about contention

I can build a mock server/controller to programmatically test behaviors

