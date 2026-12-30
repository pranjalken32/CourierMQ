package dev.couriermq.repository;

import dev.couriermq.model.Event;
import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

public interface EventRepository extends MongoRepository<Event, String> {
    List<Event> findTop20ByFanoutPendingTrueOrderByCreatedAtAsc();

    @Query("{ '_id': ?0 }")
    @Update("{ '$set': { 'fanoutPending': false } }")
    void markFanoutComplete(String id);
}
