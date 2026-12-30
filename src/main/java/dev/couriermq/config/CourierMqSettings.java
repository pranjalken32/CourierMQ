package dev.couriermq.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("couriermq")
public record CourierMqSettings(@NotBlank @Size(min = 24, max = 256) String adminToken,
                               Set<String> allowedHosts, boolean demoEnabled, int port) {}
