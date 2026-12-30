package dev.couriermq;

import dev.couriermq.config.CourierMqSettings;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(CourierMqSettings.class)
@SecurityScheme(name = "courierAdmin", type = SecuritySchemeType.HTTP, scheme = "bearer")
public class CourierMq {
    public static void main(String[] args) {
        SpringApplication.run(CourierMq.class, args);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
