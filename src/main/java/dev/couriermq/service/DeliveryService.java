package dev.couriermq.service;

import dev.couriermq.model.ApiModels.DeliveryView;
import dev.couriermq.model.Delivery;
import dev.couriermq.model.Endpoint;
import dev.couriermq.model.Event;
import dev.couriermq.repository.DeliveryRepository;
import dev.couriermq.repository.EndpointRepository;
import dev.couriermq.repository.EventRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DeliveryService {
    private final DeliveryRepository deliveries;
    private final EndpointRepository endpoints;
    private final EventRepository events;
    private final WebhookClient client;
    private final RedisControlService limits;
    private final MeterRegistry metrics;
    private final Clock clock;

    DeliveryService(DeliveryRepository deliveries, EndpointRepository endpoints, EventRepository events,
                    WebhookClient client, RedisControlService limits, MeterRegistry metrics, Clock clock) {
        this.deliveries = deliveries;
        this.endpoints = endpoints;
        this.events = events;
        this.client = client;
        this.limits = limits;
        this.metrics = metrics;
        this.clock = clock;
    }

    public List<DeliveryView> list(Delivery.Status status) {
        List<Delivery> recent = status == null ? deliveries.findTop100ByOrderByCreatedAtDesc()
                : deliveries.findTop100ByStatusOrderByCreatedAtDesc(status);
        return recent.stream().map(DeliveryView::of).toList();
    }

    public DeliveryView replay(String id) {
        Delivery replayed = deliveries.replay(id, clock.instant());
        if (replayed == null) {
            if (!deliveries.existsById(id)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery not found");
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only published DLQ deliveries can be replayed");
        }
        count("queued");
        return DeliveryView.of(replayed);
    }

    public void fanoutPendingEvents() {
        for (Event event : events.findTop20ByFanoutPendingTrueOrderByCreatedAtAsc()) {
            for (Event.Target target : event.targets()) {
                String id = event.id() + ":" + target.endpointId();
                Instant now = clock.instant();
                try {
                    deliveries.insert(new Delivery(id, target.endpointId(), event.id(), event.type(),
                            target.maxRetries(), Delivery.Status.QUEUED, 0, 0, List.of(),
                            now, now, now, null, null));
                    count("queued");
                } catch (DuplicateKeyException ignored) {
                    // A previous pass or another worker already created this delivery.
                }
            }
            events.markFanoutComplete(event.id());
        }
    }

    public Dispatch reserveDispatch() {
        Instant now = clock.instant();
        Instant nextDispatch = now.plusSeconds(10);
        Delivery item = deliveries.reserveDispatch(now, nextDispatch);
        return item == null ? null : new Dispatch(item, nextDispatch);
    }

    public void confirmDlq(Dispatch dispatch) {
        Delivery item = dispatch.delivery();
        deliveries.confirmDlq(item.id(), item.generation(), dispatch.nextDispatch());
    }

    public void deliver(String id, int generation) throws InterruptedException {
        String lease = UUID.randomUUID().toString();
        Instant now = clock.instant();
        Delivery item = deliveries.claim(id, generation, lease, now, now.plusSeconds(30));
        if (item == null) {
            return;
        }

        Endpoint endpoint = endpoints.findById(item.endpointId()).orElse(null);
        Event event = events.findById(item.eventId()).orElse(null);
        int attemptInRun = item.attemptInRun() + 1;
        WebhookClient.Result result;
        Next next;
        if (endpoint == null || event == null) {
            result = new WebhookClient.Result(null, 0, endpoint == null ? "endpoint_removed" : "event_missing");
            next = new Next(Delivery.Status.DLQ, clock.instant());
        } else {
            long delay = limits.waitMillis(endpoint.id(), endpoint.rateLimitRpm());
            if (delay > 0) {
                deliveries.defer(id, lease, clock.instant().plusMillis(delay));
                return;
            }
            result = client.send(endpoint, event, id, attemptInRun);
            next = afterAttempt(result, attemptInRun, item.maxRetries(), clock.instant());
            metrics.timer("couriermq.delivery.latency").record(result.latencyMs(), TimeUnit.MILLISECONDS);
        }

        Delivery.Attempt attempt = new Delivery.Attempt(item.attempts().size() + 1, result.httpStatus(),
                result.latencyMs(), result.error(), clock.instant());
        if (deliveries.complete(id, lease, attempt, attemptInRun, next.status(), next.dispatchAt())) {
            count(switch (next.status()) {
                case DELIVERED -> "succeeded";
                case RETRYING -> "retried";
                case DLQ -> "dlq";
                default -> throw new IllegalStateException("Unexpected delivery status");
            });
        }
    }

    static Next afterAttempt(WebhookClient.Result result, int attemptInRun, int maxRetries, Instant now) {
        if (result.error() == null) {
            return new Next(Delivery.Status.DELIVERED, null);
        }
        if (attemptInRun > maxRetries) {
            return new Next(Delivery.Status.DLQ, now);
        }
        Duration delay = Duration.ofSeconds(Math.min(60, 2L << Math.min(attemptInRun - 1, 5)));
        return new Next(Delivery.Status.RETRYING, now.plus(delay));
    }

    private void count(String outcome) {
        metrics.counter("couriermq.deliveries", "outcome", outcome).increment();
    }

    public record Dispatch(Delivery delivery, Instant nextDispatch) {}
    record Next(Delivery.Status status, Instant dispatchAt) {}
}
