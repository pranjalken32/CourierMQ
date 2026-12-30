package dev.couriermq.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.couriermq.model.ApiModels.EventRequest;
import dev.couriermq.model.ApiModels.Published;
import dev.couriermq.model.Event;
import dev.couriermq.repository.EndpointRepository;
import dev.couriermq.repository.EventRepository;
import java.time.Clock;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EventService {
    private final EventRepository events;
    private final EndpointRepository endpoints;
    private final RedisControlService limits;
    private final Clock clock;
    private final ObjectMapper mapper;

    public EventService(EventRepository events, EndpointRepository endpoints, RedisControlService limits,
                        Clock clock, ObjectMapper mapper) {
        this.events = events;
        this.endpoints = endpoints;
        this.limits = limits;
        this.clock = clock;
        this.mapper = mapper;
    }

    public Published publish(EventRequest request, String key) {
        if (!request.payload().isObject() || request.payload().toString().length() > 64_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payload must be a JSON object up to 64000 characters");
        }

        String id = limits.eventId(key, RedisControlService.digest(request.type() + "\n" + request.payload()));
        Event existing = events.findById(id).orElse(null);
        if (existing != null) {
            return new Published(id, existing.targets().size(), true);
        }
        List<Event.Target> targets = endpoints.findByEventTypes(request.type(), Limit.of(1001)).stream()
                .map(endpoint -> new Event.Target(endpoint.id(), endpoint.maxRetries())).toList();
        if (targets.size() > 1000) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "More than 1000 matching endpoints");
        }
        String body = mapper.createObjectNode().put("id", id).put("type", request.type())
                .set("payload", request.payload()).toString();
        try {
            events.insert(new Event(id, request.type(), body, targets, clock.instant(), !targets.isEmpty()));
            return new Published(id, targets.size(), false);
        } catch (DuplicateKeyException e) {
            Event winner = events.findById(id).orElseThrow(() -> e);
            return new Published(id, winner.targets().size(), true);
        }
    }
}
