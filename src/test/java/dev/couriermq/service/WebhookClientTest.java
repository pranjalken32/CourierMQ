package dev.couriermq.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.couriermq.config.CourierMqSettings;
import java.time.Clock;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class WebhookClientTest {
    private final WebhookClient client =
            new WebhookClient(Clock.systemUTC(), new CourierMqSettings(null, Set.of("webhook.example"), true, 8080));

    @Test
    void signsTimestampAndRawBody() {
        assertThat(WebhookClient.sign("fixture-key", 1700000000, "{\"ok\":true}"))
                .isEqualTo("t=1700000000,v1=f4ecf9ba57c88b789222844054c9777c904fd78ae2df1378ce7400a9b9d2adc1");
    }

    @Test
    void allowsOnlyConfiguredHttpsHostsAndExactDemoUrls() {
        assertThat(client.target("https://webhook.example/deliver").getHost()).isEqualTo("webhook.example");
        assertThat(client.target("http://127.0.0.1:8080/demo/receiver/ok").getPath()).endsWith("/ok");
        for (String target : Set.of("http://127.0.0.1:8080/actuator/health",
                "http://127.0.0.1:8080/demo/receiver/ok?x=1", "https://webhook.example.other/deliver",
                "https://webhook.example:8443/deliver", "https://user@webhook.example/deliver",
                "http://webhook.example/deliver", "", "invalid url")) {
            assertThatThrownBy(() -> client.target(target)).isInstanceOf(ResponseStatusException.class);
        }
    }
}
