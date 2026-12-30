package dev.couriermq.controller;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "couriermq.demo-enabled", havingValue = "true")
class DemoReceiverController {
    @PostMapping("/demo/receiver/{mode}")
    ResponseEntity<Void> receive(@PathVariable String mode,
                                 @RequestHeader(name = "X-CourierMQ-Attempt", defaultValue = "1") int attempt) {
        return switch (mode) {
            case "ok" -> ResponseEntity.noContent().build();
            case "flaky" -> attempt >= 3 ? ResponseEntity.noContent().build() : ResponseEntity.status(503).build();
            case "fail" -> ResponseEntity.status(503).build();
            default -> ResponseEntity.notFound().build();
        };
    }
}
