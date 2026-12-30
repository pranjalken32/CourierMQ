package dev.couriermq.service;

import dev.couriermq.model.ApiModels.EndpointRequest;
import dev.couriermq.model.Endpoint;
import dev.couriermq.repository.EndpointRepository;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EndpointService {
    private final EndpointRepository endpoints;
    private final WebhookClient client;
    private final Clock clock;

    public EndpointService(EndpointRepository endpoints, WebhookClient client, Clock clock) {
        this.endpoints = endpoints;
        this.client = client;
        this.clock = clock;
    }

    public Endpoint.View register(EndpointRequest request) {
        String url = client.target(request.url()).toASCIIString();
        return endpoints.insert(new Endpoint(UUID.randomUUID().toString(), url, request.secret(),
                request.eventTypes(), request.rateLimitRpm(), request.maxRetries(), clock.instant())).view();
    }

    public List<Endpoint.View> list() {
        return endpoints.findTop100ByOrderByCreatedAtDesc().stream().map(Endpoint::view).toList();
    }

    public void delete(String id) {
        if (endpoints.deleteEndpointById(id) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Endpoint not found");
        }
    }
}
