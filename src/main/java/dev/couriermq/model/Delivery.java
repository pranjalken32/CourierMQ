package dev.couriermq.model;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("deliveries")
public record Delivery(
        @Id String id, String endpointId, String eventId, String eventType, int maxRetries,
        Status status, int generation, int attemptInRun, List<Attempt> attempts, Instant createdAt,
        Instant readyAt, @Indexed Instant dispatchAt, String lease, Instant leaseUntil) {

    public enum Status { QUEUED, DELIVERED, RETRYING, DLQ }

    public record Attempt(int number, Integer httpStatus, long latencyMs, String error, Instant at) {}
}
