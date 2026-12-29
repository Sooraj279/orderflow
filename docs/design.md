# Follow one flat white

[Back to the lab](../README.md) · [HTTP examples](api.md)

A cashier needs a reliable answer to “was the order accepted?” The barista needs a fast list of drinks. A short delay on the board is acceptable if the cashier can still work. These are different consistency requirements, which makes the café a useful case for **Command Query Responsibility Segregation** (CQRS).

## 1. Command and outbox

[Commands.java](../src/main/java/dev/orderflow/Commands.java) takes a product, quantity and a client-generated UUID. The server calculates the total in integer cents. A PostgreSQL primary key enforces one creation per UUID even when concurrent requests race.

Within one Spring transaction, the handler writes the order and a serialized, immutable event snapshot to the outbox. A failed second insert rolls back the first. HTTP 201 means the write transaction committed. Publication can still be pending.

[Publisher.java](../src/main/java/dev/orderflow/Publisher.java) polls every 300 ms after the preceding batch completes. It locks up to 50 unpublished rows and sends each snapshot to the stream using XADD. A failed send rolls back the SQL batch. The next tick retries it.

## 2. Crash window

Suppose Redis accepts an append just before the publisher crashes. PostgreSQL still considers the event unpublished. A retry can append it again. The two Redis entries have different stream positions but carry the same event ID.

| Identifier | Example | Role |
|---|---|---|
| Order ID | A | Business identity, also the create request key |
| Event ID | E1 | Identity of one change, stable across retries |
| Stream position | 1050-0 | Redis delivery position, used for resuming |
| Version | 1 | Sequence of changes within order A |

A second request with the same key and payload returns the original placement response, even after cancellation. A changed payload with that key is a conflict. The dashboard keeps the key through a failed submit while the selection stays unchanged. Reloading the page starts a new request.

## 3. Projection

[Projector.java](../src/main/java/dev/orderflow/Projector.java) takes a row lock on the SQL checkpoint and uses XREAD for entries strictly after its cursor. Each batch performs three operations in one transaction.

1. Insert the event ID into `received`. A duplicate increments a counter and skips the view update.
2. Upsert a snapshot only if its version exceeds the version already projected.
3. Save the stream position, including when a duplicate was skipped.

If the process crashes before commit, the view and cursor both roll back. After commit, the cursor points past the applied changes. This is **at-least-once delivery with idempotent application**. No distributed transaction spans Redis and PostgreSQL.

A single cursor is appropriate here because one logical projection needs every event in order. A consumer group with parallel workers would need pending-entry recovery and careful ordering per order. The current lock serializes batches. It limits throughput and is intentional.

## 4. Read model and replay

[Queries.java](../src/main/java/dev/orderflow/Queries.java) reads counts and the newest 50 rows from a consistent SQL snapshot. The board does not query the command database for order details. The UI also requests separate command-side counters for comparison.

[Lab.java](../src/main/java/dev/orderflow/Lab.java) pauses the same checkpoint the worker locks. Before clearing the projection for a rebuild, it verifies that the retained stream contains every previously received event ID. Resume reads again from 0-0. Projected order data should match. Age measurements change because older events are processed again.

**CQRS and event sourcing are distinct.** The authoritative write state here is the orders table. Replay reconstructs the read model, and does not restore lost write-side orders.

## What the tests prove

| Experiment | Observable invariant |
|---|---|
| [JUnit](../src/test/java/dev/orderflow/CommandsTest.java) | Known drinks, quantity boundaries and integer totals |
| [React](../web/src/App.test.tsx) | Quantity, price, paused view and command header with mocked APIs |
| [Chrome](../scripts/browser_test.py) | Three orders placed during pause, catch-up, cancellation and viewport overflow checks |
| [API checks](../scripts/check.py) | Twelve concurrent submissions share one result. A repeated event leaves the rows unchanged. Replay restores the same visible rows and counters. |
| [Failure checks](../scripts/outage.py) | Writes survive a temporary Redis outage and a killed query container |
| [Monitoring](../scripts/metrics.py) | Both scrape targets are up and Grafana returns a four-panel dashboard |

## Limits and further experiments

- The event gap is a sampled estimate, clamped to zero because two HTTP calls can observe different instants. It combines unsent and unprojected events. An empty outbox alone cannot prove convergence.
- Redis AOF and named volumes support restart. Permanent stream loss requires a separate restoration procedure. Published rows are retained but are not automatically republished after data loss.
- The lab assumes trusted, valid events. A malformed event can block its batch. A production system would need schema evolution, alerts and a controlled quarantine policy.
- Replay scans retained history in memory. The stream, outbox and deduplication table grow without bound. No performance or high-availability guarantee is claimed.
- The app shares one clock domain in Compose. On different machines, clock skew would affect observed age. Micrometer counters reflect processing attempts, while SQL records committed outcomes.
