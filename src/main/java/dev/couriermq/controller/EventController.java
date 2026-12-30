package dev.couriermq.controller;

import dev.couriermq.model.ApiModels.EventRequest;
import dev.couriermq.model.ApiModels.Published;
import dev.couriermq.service.EventService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/events")
@AdminApi
@SecurityRequirement(name = "courierAdmin")
class EventController {
    private final EventService events;

    EventController(EventService events) {
        this.events = events;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    Published publish(@Valid @RequestBody EventRequest request,
                      @RequestHeader(name = "Idempotency-Key", required = false)
                      @Pattern(regexp = "[A-Za-z0-9._:-]{1,128}") String key) {
        return events.publish(request, key);
    }
}
