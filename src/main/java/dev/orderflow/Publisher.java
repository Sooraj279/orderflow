package dev.orderflow;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.StreamEntryID;

@Component
@Profile("command")
class Publisher {
    private final JdbcTemplate db;
    private final JedisPooled redis;
    private final MeterRegistry metrics;

    Publisher(JdbcTemplate db, JedisPooled redis, MeterRegistry metrics) {
        this.db = db;
        this.redis = redis;
        this.metrics = metrics;
    }

    // Crash between XADD and commit? Retry the same event ID on the next tick.
    @Scheduled(fixedDelay = 300)
    @Transactional
    public void publish() {
        var batch = db.queryForList("""
                SELECT seq, payload FROM outbox WHERE stream_id IS NULL
                ORDER BY seq LIMIT 50 FOR UPDATE SKIP LOCKED
                """);
        for (var entry : batch) {
            var position = redis.xadd(OrderFlow.STREAM, StreamEntryID.NEW_ENTRY,
                    Map.of("payload", entry.get("payload").toString()));
            db.update("UPDATE outbox SET stream_id=? WHERE seq=?", position.toString(), entry.get("seq"));
            metrics.counter("orderflow.published").increment();
        }
    }
}
