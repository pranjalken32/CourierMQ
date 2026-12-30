package dev.couriermq.service;

import dev.couriermq.config.CourierMqSettings;
import dev.couriermq.model.Endpoint;
import dev.couriermq.model.Event;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class WebhookClient {
    private static final Set<String> DEMO_PATHS = Set.of(
            "/demo/receiver/ok", "/demo/receiver/flaky", "/demo/receiver/fail");
    private final Clock clock;
    private final CourierMqSettings settings;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build();

    WebhookClient(Clock clock, CourierMqSettings settings) {
        this.clock = clock;
        this.settings = settings;
    }

    URI target(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw invalidTarget();
        }
        if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
            throw invalidTarget();
        }
        if (settings.demoEnabled() && "http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost())
                && uri.getPort() == settings.port() && uri.getRawQuery() == null
                && DEMO_PATHS.contains(uri.getRawPath())) {
            return uri;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (!"https".equals(uri.getScheme()) || (uri.getPort() != -1 && uri.getPort() != 443)
                || settings.allowedHosts().stream().noneMatch(host::equalsIgnoreCase)) {
            throw invalidTarget();
        }
        return uri;
    }

    private static ResponseStatusException invalidTarget() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "URL is not an allowed webhook target");
    }

    Result send(Endpoint endpoint, Event event, String deliveryId, int attempt) throws InterruptedException {
        URI uri;
        try {
            uri = target(endpoint.url());
        } catch (ResponseStatusException e) {
            return new Result(null, 0, "target_not_allowed");
        }
        long timestamp = clock.instant().getEpochSecond();
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .header("X-CourierMQ-Signature", sign(endpoint.secret(), timestamp, event.body()))
                .header("X-CourierMQ-Delivery-Id", deliveryId)
                .header("X-CourierMQ-Event-Type", event.type())
                .header("X-CourierMQ-Attempt", Integer.toString(attempt))
                .POST(HttpRequest.BodyPublishers.ofString(event.body(), StandardCharsets.UTF_8)).build();
        long start = System.nanoTime();
        try {
            int status = http.send(request, HttpResponse.BodyHandlers.replacing(null)).statusCode();
            return new Result(status, elapsed(start), status >= 200 && status < 300 ? null : "http_error");
        } catch (IOException e) {
            return new Result(null, elapsed(start), "network_error");
        }
    }

    private static long elapsed(long start) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }

    static String sign(String secret, long timestamp, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] signature = mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8));
            return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(signature);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is unavailable", e);
        }
    }

    record Result(Integer httpStatus, long latencyMs, String error) {}
}
