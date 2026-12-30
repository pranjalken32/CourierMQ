package dev.couriermq.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.server.ResponseStatusException;

class RedisControlServiceTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RedisControlService controls = new RedisControlService(redis);

    @Test
    void returnsReservedIdForMatchingContentAndRejectsConflicts() {
        when(redis.execute(any(), anyList(), anyString(), eq("86400000"))).thenReturn("existing:matching");
        assertThat(controls.eventId("order-123", "matching")).isEqualTo("existing");
        assertThatThrownBy(() -> controls.eventId("order-123", "different"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
    }

    @Test
    void generatesSeparateIdsWhenKeyIsOmitted() {
        assertThat(controls.eventId(null, "matching")).isNotEqualTo(controls.eventId(null, "matching"));
        verifyNoInteractions(redis);
    }

    @Test
    void usesRedisDelayAndFailsClosedWithoutAResult() {
        when(redis.execute(any(), anyList(), eq("2"), anyString())).thenReturn(0L, 59_950L, null);
        assertThat(controls.waitMillis("endpoint", 2)).isZero();
        assertThat(controls.waitMillis("endpoint", 2)).isEqualTo(59_950);
        assertThatThrownBy(() -> controls.waitMillis("endpoint", 2)).isInstanceOf(IllegalStateException.class);
    }
}
