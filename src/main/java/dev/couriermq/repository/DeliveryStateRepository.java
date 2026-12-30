package dev.couriermq.repository;

import dev.couriermq.model.Delivery;
import java.time.Instant;

public interface DeliveryStateRepository {
    Delivery reserveDispatch(Instant now, Instant nextDispatch);
    void confirmDlq(String id, int generation, Instant nextDispatch);
    Delivery claim(String id, int generation, String lease, Instant now, Instant until);
    void defer(String id, String lease, Instant ready);
    boolean complete(String id, String lease, Delivery.Attempt attempt, int attemptInRun,
                     Delivery.Status status, Instant nextDispatch);
    Delivery replay(String id, Instant now);
}
