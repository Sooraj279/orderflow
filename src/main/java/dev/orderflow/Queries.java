package dev.orderflow;

import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("query")
@RequestMapping("/api/view")
class Queries {
    private final JdbcTemplate db;
    private final EventCodec codec;

    Queries(JdbcTemplate db, EventCodec codec) {
        this.db = db;
        this.codec = codec;
    }

    record View(OrderEvent order, long ageMs) {}
    record Dashboard(Map<String, Object> stats, List<View> rows) {}

    @GetMapping
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Dashboard view() {
        var stats = db.queryForMap("""
                SELECT position, paused, duplicates,
                    (SELECT count(*) FROM received) AS processed,
                    (SELECT count(*) FROM projection) AS visible
                FROM checkpoint
                """);
        var rows = db.query("""
                SELECT payload, lag_ms FROM projection ORDER BY changed DESC, id LIMIT 50
                """, (rs, i) -> new View(codec.decode(rs.getString(1)), rs.getLong(2)));
        return new Dashboard(stats, rows);
    }
}
