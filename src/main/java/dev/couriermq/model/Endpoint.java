package dev.couriermq.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.util.Set;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("endpoints")
public record Endpoint(@Id String id, String url, @JsonIgnore String secret, @Indexed Set<String> eventTypes,
                int rateLimitRpm, int maxRetries, Instant createdAt) {

    public View view() {
        return new View(id, url, eventTypes, rateLimitRpm, maxRetries, createdAt);
    }

    public record View(String id, String url, Set<String> eventTypes, int rateLimitRpm,
                int maxRetries, Instant createdAt) {}
}
