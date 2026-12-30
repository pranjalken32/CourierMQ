package dev.couriermq.service;

import static org.assertj.core.api.Assertions.assertThat;

import dev.couriermq.model.Delivery;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class DeliveryServiceTest {
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final WebhookClient.Result failure = new WebhookClient.Result(503, 15, "http_error");

    @Test
    void backsOffThenMovesExhaustedDeliveryToDlq() {
        assertThat(DeliveryService.afterAttempt(failure, 1, 2, now))
                .isEqualTo(new DeliveryService.Next(Delivery.Status.RETRYING, now.plusSeconds(2)));
        assertThat(DeliveryService.afterAttempt(failure, 2, 2, now))
                .isEqualTo(new DeliveryService.Next(Delivery.Status.RETRYING, now.plusSeconds(4)));
        assertThat(DeliveryService.afterAttempt(failure, 3, 2, now))
                .isEqualTo(new DeliveryService.Next(Delivery.Status.DLQ, now));
    }

    @Test
    void zeroRetriesAndSuccessAreTerminal() {
        assertThat(DeliveryService.afterAttempt(failure, 1, 0, now).status()).isEqualTo(Delivery.Status.DLQ);
        assertThat(DeliveryService.afterAttempt(new WebhookClient.Result(204, 15, null), 1, 0, now))
                .isEqualTo(new DeliveryService.Next(Delivery.Status.DELIVERED, null));
    }
}
