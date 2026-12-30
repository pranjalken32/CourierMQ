package dev.couriermq.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RedisControlService {
    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);
    private static final DefaultRedisScript<String> RESERVE = new DefaultRedisScript<>("""
            local current = redis.call('GET', KEYS[1])
            if current then return current end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
            return ARGV[1]
            """, String.class);
    private static final DefaultRedisScript<Long> RATE_LIMIT = new DefaultRedisScript<>("""
            local stamp = redis.call('TIME')
            local now = stamp[1] * 1000 + math.floor(stamp[2] / 1000)
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - 60000)
            if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[1]) then
                local oldest = redis.call('ZRANGE', KEYS[1], 0, 0, 'WITHSCORES')
                return math.max(1, tonumber(oldest[2]) + 60000 - now)
            end
            redis.call('ZADD', KEYS[1], now, ARGV[2])
            redis.call('PEXPIRE', KEYS[1], 60000)
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;

    RedisControlService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    String eventId(String key, String fingerprint) {
        if (key == null) {
            return UUID.randomUUID().toString();
        }
        String reservation = redis.execute(RESERVE, List.of("couriermq:idem:" + digest(key)),
                UUID.randomUUID() + ":" + fingerprint, Long.toString(IDEMPOTENCY_TTL.toMillis()));
        if (reservation == null) {
            throw new IllegalStateException("No idempotency result");
        }
        String[] parts = reservation.split(":", 2);
        if (!parts[1].equals(fingerprint)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency key already used");
        }
        return parts[0];
    }

    long waitMillis(String endpointId, int rpm) {
        Long delay = redis.execute(RATE_LIMIT, List.of("couriermq:rpm:" + endpointId),
                Integer.toString(rpm), UUID.randomUUID().toString());
        if (delay == null) {
            throw new IllegalStateException("No rate limit result");
        }
        return delay;
    }

    static String digest(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
