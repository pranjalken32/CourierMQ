package dev.couriermq.messaging;

import dev.couriermq.config.KafkaTopics;
import dev.couriermq.model.Delivery;
import dev.couriermq.service.DeliveryService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class DeliveryWorker {
    private static final Logger LOG = LoggerFactory.getLogger(DeliveryWorker.class);
    private final KafkaTemplate<String, String> kafka;
    private final DeliveryService deliveries;

    DeliveryWorker(KafkaTemplate<String, String> kafka, DeliveryService deliveries) {
        this.kafka = kafka;
        this.deliveries = deliveries;
    }

    @Scheduled(fixedDelay = 400)
    void fanout() {
        deliveries.fanoutPendingEvents();
    }

    @Scheduled(fixedDelay = 400)
    void dispatch() throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            DeliveryService.Dispatch dispatch = deliveries.reserveDispatch();
            if (dispatch == null) {
                return;
            }
            Delivery item = dispatch.delivery();
            boolean dead = item.status() == Delivery.Status.DLQ;
            try {
                kafka.send(dead ? KafkaTopics.DLQ : KafkaTopics.DELIVERIES, item.id(),
                        Integer.toString(item.generation())).get(7, TimeUnit.SECONDS);
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                LOG.warn("Kafka publish failed; delivery remains scheduled");
                return;
            }
            if (dead) {
                deliveries.confirmDlq(dispatch);
            }
        }
    }

    @KafkaListener(topics = KafkaTopics.DELIVERIES, concurrency = "3")
    void deliver(ConsumerRecord<String, String> message) throws InterruptedException {
        int generation;
        try {
            generation = Integer.parseInt(message.value());
        } catch (NumberFormatException e) {
            return;
        }
        deliveries.deliver(message.key(), generation);
    }
}
