package dev.couriermq.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration(proxyBeanMethods = false)
public class KafkaTopics {
    public static final String DELIVERIES = "couriermq.deliveries";
    public static final String DLQ = "couriermq.dlq";

    @Bean
    NewTopic deliveriesTopic() {
        return TopicBuilder.name(DELIVERIES).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic deadLetterTopic() {
        return TopicBuilder.name(DLQ).partitions(3).replicas(1).build();
    }
}
