package dev.orderflow;

import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.StreamEntryID;
import static org.springframework.http.HttpStatus.*;

@Profile("query")
@ConditionalOnProperty(name = "lab.enabled", havingValue = "true")
@RestController
@RequestMapping(value = "/api/lab", headers = "X-OrderFlow-Lab=1")
class Lab {
    private final JdbcTemplate db;
    private final JedisPooled redis;

    Lab(JdbcTemplate db, JedisPooled redis, EventCodec codec) {
        this.codec = codec;
        this.db = db;
        this.redis = redis;
    }

    @PostMapping("/pause")
    void pause() {
        db.update("UPDATE checkpoint SET paused=true");
    }

    @PostMapping("/resume")
    void resume() {
        db.update("UPDATE checkpoint SET paused=false");
    }

    @PostMapping("/duplicate")
    void duplicate() {
        var last = db.queryForList("SELECT payload FROM projection ORDER BY changed DESC LIMIT 1", String.class);
        if (last.isEmpty()) throw new ResponseStatusException(CONFLICT, "No projected orders");
        redis.xadd(OrderFlow.STREAM, StreamEntryID.NEW_ENTRY, Map.of("payload", last.getFirst()));
    }

    // Require a complete source for the events already observed before clearing the view.
    @PostMapping("/rebuild")
    @Transactional
    public void rebuild() {
        db.queryForMap("SELECT * FROM checkpoint FOR UPDATE");
        var known = db.queryForList("SELECT event_id::text FROM received", String.class);
        var available = redis.xrange(OrderFlow.STREAM, StreamEntryID.MINIMUM_ID, StreamEntryID.MAXIMUM_ID);
        var ids = new java.util.HashSet<String>();
        for (var entry : available) {
            ids.add(codec.decode(entry.getFields().get("payload")).eventId().toString());
        }
        if (!ids.containsAll(known)) throw new ResponseStatusException(CONFLICT, "Missing stream history");
        db.update("DELETE FROM projection");
        db.update("DELETE FROM received");
        db.update("UPDATE checkpoint SET position='0-0', duplicates=0, paused=true");
    }

    private final EventCodec codec;
}
