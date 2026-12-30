package dev.couriermq.controller;

import dev.couriermq.model.ApiModels.EndpointRequest;
import dev.couriermq.model.Endpoint;
import dev.couriermq.service.EndpointService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/endpoints")
@AdminApi
@SecurityRequirement(name = "courierAdmin")
class EndpointController {
    private final EndpointService endpoints;

    EndpointController(EndpointService endpoints) {
        this.endpoints = endpoints;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Endpoint.View register(@Valid @RequestBody EndpointRequest request) {
        return endpoints.register(request);
    }

    @GetMapping
    List<Endpoint.View> endpoints() {
        return endpoints.list();
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String id) {
        endpoints.delete(id);
    }
}
