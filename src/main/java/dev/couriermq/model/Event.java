package dev.couriermq.model;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("events")
public record Event(@Id String id, String type, String body, List<Target> targets, Instant createdAt,
             @Indexed boolean fanoutPending) {
    public record Target(String endpointId, int maxRetries) {}
}
