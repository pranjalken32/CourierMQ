package dev.couriermq.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import dev.couriermq.model.Delivery;
import java.time.Instant;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

class DeliveryStateRepositoryImpl implements DeliveryStateRepository {
    private final MongoTemplate mongo;

    DeliveryStateRepositoryImpl(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public Delivery reserveDispatch(Instant now, Instant nextDispatch) {
        return mongo.findAndModify(Query.query(where("dispatchAt").lte(now)).with(Sort.by("dispatchAt")),
                new Update().set("dispatchAt", nextDispatch), Delivery.class);
    }

    @Override
    public void confirmDlq(String id, int generation, Instant nextDispatch) {
        mongo.updateFirst(Query.query(where("_id").is(id).and("status").is(Delivery.Status.DLQ)
                        .and("generation").is(generation).and("dispatchAt").is(nextDispatch)),
                new Update().unset("dispatchAt"), Delivery.class);
    }

    @Override
    public Delivery claim(String id, int generation, String lease, Instant now, Instant until) {
        return mongo.findAndModify(Query.query(where("_id").is(id).and("generation").is(generation)
                        .and("status").in(Delivery.Status.QUEUED, Delivery.Status.RETRYING)
                        .and("readyAt").lte(now)
                        .orOperator(where("leaseUntil").is(null), where("leaseUntil").lte(now))),
                new Update().set("lease", lease).set("leaseUntil", until).set("dispatchAt", until),
                FindAndModifyOptions.options().returnNew(true), Delivery.class);
    }

    @Override
    public void defer(String id, String lease, Instant ready) {
        mongo.updateFirst(claimed(id, lease), release(new Update().set("status", Delivery.Status.RETRYING)
                .set("readyAt", ready).set("dispatchAt", ready)), Delivery.class);
    }

    @Override
    public boolean complete(String id, String lease, Delivery.Attempt attempt, int attemptInRun,
                            Delivery.Status status, Instant nextDispatch) {
        Update completion = release(new Update().push("attempts", attempt)
                .set("status", status).set("attemptInRun", attemptInRun));
        if (nextDispatch == null) {
            completion.unset("readyAt").unset("dispatchAt");
        } else {
            completion.set("readyAt", nextDispatch).set("dispatchAt", nextDispatch);
        }
        return mongo.updateFirst(claimed(id, lease), completion, Delivery.class).getModifiedCount() == 1;
    }

    @Override
    public Delivery replay(String id, Instant now) {
        return mongo.findAndModify(Query.query(where("_id").is(id)
                        .and("status").is(Delivery.Status.DLQ).and("dispatchAt").is(null)),
                new Update().set("status", Delivery.Status.QUEUED).set("readyAt", now).set("dispatchAt", now)
                        .set("attemptInRun", 0).inc("generation", 1),
                FindAndModifyOptions.options().returnNew(true), Delivery.class);
    }

    private static Query claimed(String id, String lease) {
        return Query.query(where("_id").is(id).and("lease").is(lease));
    }

    private static Update release(Update update) {
        return update.unset("lease").unset("leaseUntil");
    }
}
