package dev.orderflow;

import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Profile("command")
@RestController
@RequestMapping("/api/commands")
class Commands {
    private static final Map<String, Integer> PRICES = Map.of(
            "Espresso", 280, "Flat white", 420, "Matcha", 480, "Cold brew", 390);
    private final JdbcTemplate db;
    private final EventCodec codec;

    Commands(JdbcTemplate db, EventCodec codec) {
        this.db = db;
        this.codec = codec;
    }

    record Place(String product, int quantity) {
        int total() {
            if (product == null || !PRICES.containsKey(product) || quantity < 1 || quantity > 20) {
                throw new ResponseStatusException(BAD_REQUEST, "Invalid product or quantity");
            }
            return PRICES.get(product) * quantity;
        }
    }

    @GetMapping("/menu")
    Map<String, Integer> menu() {
        return PRICES;
    }

    @PostMapping("/orders")
    @ResponseStatus(CREATED)
    @Transactional
    public OrderEvent place(@RequestBody Place request, @RequestHeader("Idempotency-Key") UUID id) {
        int cents = request.total();
        int inserted = db.update("""
                INSERT INTO orders VALUES (?, ?, ?, ?, 'PLACED', 1)
                ON CONFLICT DO NOTHING
                """, id, request.product(), request.quantity(), cents);
        if (inserted == 0) {
            var original = codec.decode(db.queryForObject(
                    "SELECT payload FROM outbox WHERE order_id=? ORDER BY seq LIMIT 1", String.class, id));
            if (!original.product().equals(request.product()) || original.quantity() != request.quantity()) {
                throw new ResponseStatusException(CONFLICT, "Key used for another request");
            }
            return original;
        }
        return emit(new OrderEvent(UUID.randomUUID(), id, 1, request.product(),
                request.quantity(), cents, "PLACED", System.currentTimeMillis()));
    }

    @PostMapping("/orders/{id}/cancel")
    @Transactional
    public OrderEvent cancel(@PathVariable UUID id) {
        var changed = db.query("""
                UPDATE orders SET status='CANCELLED', version=version+1
                WHERE id=? AND status='PLACED' RETURNING *
                """, (rs, row) -> new OrderEvent(UUID.randomUUID(), id, rs.getInt("version"),
                rs.getString("product"), rs.getInt("quantity"), rs.getInt("cents"),
                rs.getString("status"), System.currentTimeMillis()), id);
        if (changed.isEmpty()) {
            boolean exists = Boolean.TRUE.equals(db.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM orders WHERE id=?)", Boolean.class, id));
            throw new ResponseStatusException(exists ? CONFLICT : NOT_FOUND);
        }
        return emit(changed.getFirst());
    }

    private OrderEvent emit(OrderEvent event) {
        db.update("INSERT INTO outbox(event_id, order_id, payload) VALUES(?,?,?)",
                event.eventId(), event.id(), codec.encode(event));
        return event;
    }

    @GetMapping("/stats")
    Map<String, Object> stats() {
        return db.queryForMap("""
                SELECT count(*) AS committed, count(*) FILTER(WHERE stream_id IS NULL) AS waiting,
                       (SELECT count(*) FROM orders) AS orders FROM outbox
                """);
    }
}
