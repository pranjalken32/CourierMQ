package dev.couriermq.controller;

import dev.couriermq.model.ApiModels.DeliveryView;
import dev.couriermq.model.Delivery;
import dev.couriermq.service.DeliveryService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/deliveries")
@AdminApi
@SecurityRequirement(name = "courierAdmin")
class DeliveryController {
    private final DeliveryService deliveries;

    DeliveryController(DeliveryService deliveries) {
        this.deliveries = deliveries;
    }

    @GetMapping
    List<DeliveryView> deliveries(@RequestParam(required = false) Delivery.Status status) {
        return deliveries.list(status);
    }

    @PostMapping("/{id}/replay")
    @ResponseStatus(HttpStatus.ACCEPTED)
    DeliveryView replay(@PathVariable String id) {
        return deliveries.replay(id);
    }
}
