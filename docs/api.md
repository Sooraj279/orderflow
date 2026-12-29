# HTTP walkthrough

[Back to the lab](../README.md) · [Design decisions](design.md)

The web container routes these requests to the correct process. Examples use Bash. With Windows PowerShell, use the dashboard or run the Python checks with `py -3 scripts/check.py`.

## Place, read and cancel

```bash
base=http://localhost:8080/api
id=$(python3 -c 'import uuid; print(uuid.uuid4())')

curl -sS "$base/commands/menu"
curl -i "$base/commands/orders" \
  -H 'Content-Type: application/json' \
  -H "Idempotency-Key: $id" \
  -d '{"product":"Flat white","quantity":2}'

curl -sS "$base/commands/stats"
curl -sS "$base/view"
curl -i -X POST "$base/commands/orders/$id/cancel"
```

The placement returns 201 with fields like these. IDs and timestamps vary.

```json
{
  "eventId": "c29f6a14-3381-4f5c-b8c0-495dac9480ed",
  "id": "629bb001-2eae-456e-aebe-8510d3a9d57f",
  "version": 1,
  "product": "Flat white",
  "quantity": 2,
  "cents": 840,
  "status": "PLACED",
  "changed": 1798565502000
}
```

The view may take a moment to reflect the command. Repeat the GET to see version 2 after cancellation.

| Method and path under /api | Contract |
|---|---|
| GET /commands/menu | Product names mapped to prices in cents |
| POST /commands/orders | UUID header, known product and integer quantity 1–20. Invalid requests return 400, conflicting key reuse returns 409. |
| POST /commands/orders/{id}/cancel | Returns the updated snapshot. Unknown ID returns 404, repeated cancellation returns 409. |
| GET /commands/stats | Counts of orders, committed events and unpublished events |
| GET /view | Projection statistics, latest 50 snapshots and event ages in milliseconds |
| POST /lab/pause or /lab/resume | Toggle the projector without stopping queries |
| POST /lab/duplicate | Append another copy of the most recently changed projected order. Empty board returns 409. |
| POST /lab/rebuild | Clear the read model and pause at the beginning. Missing previously observed events return 409. |

Lab controls require `LAB_ENABLED=true` on the query service and the header below. This is a demo switch, not authentication.

```bash
curl -i -X POST -H 'X-OrderFlow-Lab: 1' "$base/lab/pause"
curl -i -X POST -H 'X-OrderFlow-Lab: 1' "$base/lab/resume"
docker compose exec redis redis-cli XRANGE orderflow:v1 - + COUNT 3
```
