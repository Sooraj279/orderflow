package dev.orderflow;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.StreamEntryID;
import redis.clients.jedis.params.XReadParams;

@Component
@Profile("query")
class Projector {
    private final JdbcTemplate db;
    private final JedisPooled redis;
    private final EventCodec codec;
    private final MeterRegistry metrics;

    Projector(JdbcTemplate db, JedisPooled redis, EventCodec codec, MeterRegistry metrics) {
        this.db = db;
        this.redis = redis;
        this.codec = codec;
        this.metrics = metrics;
    }

    // One projection, one locked cursor. A rollback restores both view and offset.
    @Scheduled(fixedDelay = 350)
    @Transactional
    public void project() {
        var row = db.queryForMap("SELECT * FROM checkpoint FOR UPDATE");
        if (Boolean.TRUE.equals(row.get("paused"))) return;
        var cursor = new StreamEntryID(row.get("position").toString());
        var streams = redis.xread(new XReadParams().count(50), Map.of(OrderFlow.STREAM, cursor));
        if (streams == null) return;

        for (var stream : streams) {
            for (var message : stream.getValue()) {
                var payload = message.getFields().get("payload");
                apply(codec.decode(payload), payload);
                db.update("UPDATE checkpoint SET position=?", message.getID().toString());
            }
        }
    }

    private void apply(OrderEvent event, String payload) {
        if (db.update("INSERT INTO received VALUES(?) ON CONFLICT DO NOTHING", event.eventId()) == 0) {
            db.update("UPDATE checkpoint SET duplicates=duplicates+1");
            metrics.counter("orderflow.duplicates").increment();
            return;
        }
        long lag = Math.max(0, System.currentTimeMillis() - event.changed());
        db.update("""
                INSERT INTO projection VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET version=excluded.version, payload=excluded.payload,
                    changed=excluded.changed, lag_ms=excluded.lag_ms
                WHERE projection.version < excluded.version
                """, event.id(), event.version(), payload, event.changed(), lag);
        metrics.timer("orderflow.projection.age").record(Duration.ofMillis(lag));
    }
}
