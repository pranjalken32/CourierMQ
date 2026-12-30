package dev.couriermq.repository;

import dev.couriermq.model.Endpoint;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface EndpointRepository extends MongoRepository<Endpoint, String> {
    List<Endpoint> findTop100ByOrderByCreatedAtDesc();
    List<Endpoint> findByEventTypes(String eventType, Limit limit);
    long deleteEndpointById(String id);
}
