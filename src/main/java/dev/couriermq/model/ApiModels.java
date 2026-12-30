package dev.couriermq.model;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;

public final class ApiModels {
    private static final String EVENT_TYPE = "[a-zA-Z0-9][a-zA-Z0-9._-]{0,99}";

    private ApiModels() {}

    public record EndpointRequest(@NotBlank @Size(max = 2000) String url,
                                  @NotBlank @Size(min = 16, max = 256) String secret,
                                  @NotNull @Size(min = 1, max = 32)
                                  Set<@NotBlank @Pattern(regexp = EVENT_TYPE) String> eventTypes,
                                  @NotNull @Min(1) @Max(6000) Integer rateLimitRpm,
                                  @NotNull @Min(0) @Max(10) Integer maxRetries) {}

    public record EventRequest(@NotBlank @Pattern(regexp = EVENT_TYPE) String type, @NotNull JsonNode payload) {}

    public record Published(String eventId, int endpointCount, boolean deduplicated) {}

    public record DeliveryView(String id, String endpointId, String eventId, String eventType, Delivery.Status status,
                               List<Delivery.Attempt> attempts, Instant createdAt, boolean replayable) {
        public static DeliveryView of(Delivery item) {
            return new DeliveryView(item.id(), item.endpointId(), item.eventId(), item.eventType(), item.status(),
                    item.attempts(), item.createdAt(), item.status() == Delivery.Status.DLQ && item.dispatchAt() == null);
        }
    }
}
