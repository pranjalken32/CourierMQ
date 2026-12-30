package dev.couriermq.repository;

import dev.couriermq.model.Delivery;
import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface DeliveryRepository extends MongoRepository<Delivery, String>, DeliveryStateRepository {
    List<Delivery> findTop100ByOrderByCreatedAtDesc();
    List<Delivery> findTop100ByStatusOrderByCreatedAtDesc(Delivery.Status status);
}
