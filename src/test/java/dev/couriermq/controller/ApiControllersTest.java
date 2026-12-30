package dev.couriermq.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.couriermq.config.ApiAuthInterceptor;
import dev.couriermq.config.CourierMqSettings;
import dev.couriermq.repository.EndpointRepository;
import dev.couriermq.repository.EventRepository;
import dev.couriermq.service.DeliveryService;
import dev.couriermq.service.EndpointService;
import dev.couriermq.service.EventService;
import dev.couriermq.service.RedisControlService;
import dev.couriermq.service.WebhookClient;
import java.time.Clock;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ApiControllersTest {
    private final String token = UUID.randomUUID().toString();
    private final EndpointRepository endpoints = mock(EndpointRepository.class);
    private final EventRepository events = mock(EventRepository.class);
    private final DeliveryService deliveries = mock(DeliveryService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
                    new EndpointController(new EndpointService(endpoints, mock(WebhookClient.class), Clock.systemUTC())),
                    new EventController(new EventService(events, endpoints, mock(RedisControlService.class),
                            Clock.systemUTC(), new ObjectMapper())), new DeliveryController(deliveries))
            .setControllerAdvice(new ApiExceptionHandler())
            .addInterceptors(new ApiAuthInterceptor(new CourierMqSettings(token, Set.of(), false, 8080))).build();

    @Test
    void rejectsUnauthenticatedRequests() throws Exception {
        mvc.perform(get("/api/v1/endpoints")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/events")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/deliveries")).andExpect(status().isUnauthorized());
        verifyNoInteractions(endpoints, events, deliveries);
    }

    @Test
    void rejectsInvalidEndpointAndEventWithGenericErrors() throws Exception {
        mvc.perform(post("/api/v1/endpoints").header("Authorization", "Bearer " + token)
                        .contentType("application/json").content("""
                        {"url":"","secret":"short","eventTypes":[],"rateLimitRpm":0,"maxRetries":11}
                        """))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Invalid request"));
        mvc.perform(post("/api/v1/events").header("Authorization", "Bearer " + token)
                        .contentType("application/json").content("""
                        {"type":"order.created","payload":[]}
                        """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(endpoints, events, deliveries);
    }
}
