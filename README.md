![OrderFlow • One order. Two models. A visible delay.](docs/cover.svg)

# OrderFlow

[![Verify](https://github.com/Sooraj279/orderflow/actions/workflows/verify.yml/badge.svg)](https://github.com/Sooraj279/orderflow/actions/workflows/verify.yml)
**Modern Distributed Systems · HFT Stuttgart · WS 2026/27 · PVL 16**

**Can the café take an order while its order board is offline?** Place a flat white, stop the projector, and watch the difference between an accepted order and a visible order. Restart the projector to see the board catch up from Redis Streams.

[Run the lab](#run-the-lab) · [90-second demo](#90-second-demo) · [Design decisions](docs/design.md) · [API examples](docs/api.md) · [Tests](#verification)

## Run the lab

Use Docker with Compose v2 and Linux containers. From the repository root, run

```sh
docker compose up --build
```

Open **[localhost:8080](http://localhost:8080)** once the build finishes. Wait for **In sync**. The first build downloads images and dependencies, compiles Java 21 and React/TypeScript, and runs tests. No host JDK, npm, database, or API key is required. The initial board is empty.

![The café dashboard after three placements and one cancellation in the Chrome acceptance test](docs/dashboard.png)

## 90-second demo

| Action | Look for | What it demonstrates |
|---|---|---|
| Choose two flat whites and click **Place order** | €8.40, a short order ID and version 1 | Server-side pricing and a projection |
| **Pause projector** and place two more orders | Committed increases by two. In outbox returns to zero. Event gap stays at two. | Redis can accept events while the read model is stale |
| **Resume projector** | The two orders appear and the gap closes | The consumer reads from its saved cursor |
| **Send duplicate** | Duplicates skipped rises by one. The order count stays fixed. | Redelivery of an existing event |
| **Cancel** one order | The same ID changes to Cancelled, version 2 | Multiple events can describe one order |
| **Rebuild view**, confirm, then **Resume projector** | The board clears, then the cancelled order returns as cancelled | The retained stream can reconstruct the view |

Wait for **In sync** between experiments. The dashboard samples both APIs independently about once a second. A brief mismatch during refresh is normal. **Age at apply** measures milliseconds from event creation to projection, including any pause. Replay increases this value.

## Architecture

```mermaid
flowchart TD
  UI["React + Nginx • localhost:8080"]
  UI -->|"Place or cancel"| C["Command API"]
  C -->|"One transaction"| W[("Orders + outbox")]
  W -->|"Poll"| P["Publisher in command process"]
  P -->|"XADD"| S[("Redis Streams")]
  S -->|"XREAD"| R["Projector in query process"]
  R -->|"One transaction"| V[("View + IDs + cursor")]
  UI -->|"List orders"| Q["Query API"]
  Q -->|"Read"| V
```

| Container | Responsibility | Host port |
|---|---|---|
| web | Serve the dashboard and route API requests | 8080 |
| command + writes | Spring Boot command API and its PostgreSQL database | Internal |
| redis | Retain the event stream with append-only persistence | Internal |
| query + reads | Spring Boot query API, background projector and separate PostgreSQL database | Internal |
| prometheus + grafana | Optional service and event metrics | 9090 and 3000 |

The two Spring Boot processes share a Maven build and event contract. Each Dockerfile selects its own profile, database and endpoints. The write path does not call the query service or Redis synchronously. A durable outbox bridges the gap between a SQL commit and publishing an event.

## Real failure experiments

Use a second terminal. Pause only the projector through the UI when you want the stale board to remain readable. Killing the **query** container also takes the read API offline.

```sh
docker compose stop redis
# Place an order. In outbox increases.
docker compose start redis
# Wait for the order to appear.
docker compose kill query
# Place another order while the board is unavailable.
docker compose start query
# Both orders should appear after the query API recovers.
```

## Verification

[GitHub Actions](https://github.com/Sooraj279/orderflow/actions/workflows/verify.yml) builds the stack on a clean runner. The workflow includes Java and React tests, browser checks, monitoring checks and two integration scripts. Look under the run's **Artifacts** for desktop and mobile captures.

To exercise a running disposable lab, use Python 3.10+ from the repository root. These tests add orders, rebuild the read model and interrupt services. Let them finish before using the dashboard.

```sh
python3 scripts/check.py
python3 scripts/outage.py
```

For fast checks without Docker, run `mvn test` with Java 21 and Maven 3.9, or run `npm ci && npm test && npm run build` inside `web/` with Node 22.16+. See [test coverage and limitations](docs/design.md#what-the-tests-prove).

## Optional monitoring

```sh
docker compose --profile metrics up -d --build
```

Open [Grafana](http://localhost:3000/d/orderflow) or [Prometheus](http://localhost:9090/targets). Grafana is provisioned for anonymous viewing. Place an order and send a duplicate. Allow two scrape intervals for values to appear. Application counters are process-local and may reset on restart. The UI uses durable SQL counts.

## Stop and troubleshoot

- Stop with `docker compose --profile metrics down`. Named volumes retain both databases and the stream.
- If the board stays paused after a restart, click **Resume projector**. The flag is durable.
- Check `docker compose ps` and `docker compose logs --tail=80 command query`. If port 8080 is busy, change only the host port in the web mapping.
- For a completely fresh, disposable lab, `docker compose --profile metrics down -v` **deletes all local lab orders and stream history**.

This is a local teaching system. The ports bind to loopback. Demo controls are enabled, credentials are local defaults, and stream retention is unbounded. Keep it off public networks.
