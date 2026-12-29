"""Integration checks against a disposable lab. Rebuild resets the projection."""
import os
import json
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from urllib.request import Request, urlopen
from urllib.error import HTTPError

COMMAND = os.getenv("COMMAND", "http://localhost:8080")
QUERY = os.getenv("QUERY", "http://localhost:8080")


def call(path, body=None, key=None, expected=200):
    base = COMMAND if path.startswith("/commands") else QUERY
    headers = {"Content-Type": "application/json", "X-OrderFlow-Lab": "1"}
    if key:
        headers["Idempotency-Key"] = key
    data = None if body is None else json.dumps(body).encode()
    try:
        with urlopen(Request(base + "/api" + path, data, headers), timeout=8) as response:
            assert response.status == expected, (path, response.status, expected)
            raw = response.read()
            return json.loads(raw) if raw else None
    except HTTPError as error:
        if error.code != expected:
            raise


def until(predicate):
    for _ in range(100):
        state = call("/view")
        if predicate(state):
            return state
        time.sleep(0.15)
    raise AssertionError(state["stats"])


def main():
    key = str(uuid.uuid4())
    body = {"product": "Flat white", "quantity": 2}
    path = "/commands/orders"
    call("/lab/resume", {})
    baseline = call("/commands/stats")
    current = until(lambda v: v["stats"]["processed"] == baseline["committed"])
    call(path, dict(body, quantity=0), key, 400)
    call(path, dict(body, quantity=1.5), key, 400)
    call(path, dict(body, cents=1), key, 400)
    call(path, body, None, 400)
    call(path + "/" + key + "/cancel", {}, expected=404)
    print("PASS  Validation, price protection, missing key and unknown cancellation")
    call("/lab/pause", {})
    with ThreadPoolExecutor(max_workers=6) as pool:
        results = list(pool.map(lambda _: call(path, body, key, 201), range(12)))
    assert all(r == results[0] for r in results)
    assert results[0]["cents"] == 840
    call(path, dict(body, quantity=3), key, 409)
    assert call("/commands/stats")["committed"] == baseline["committed"] + 1
    time.sleep(1)
    assert call("/view")["rows"] == current["rows"]
    print("PASS  Twelve concurrent retries, one order, stale view while paused")
    call("/lab/resume", {})

    def shown(v, status):
        return any(r["order"]["id"] == key and r["order"]["status"] == status for r in v["rows"])

    placed = until(lambda v: shown(v, "PLACED"))
    print("PASS  Catch-up, observed age (ms)", placed["rows"][0]["ageMs"])
    call("/lab/duplicate", {})
    dedup = until(lambda v: v["stats"]["duplicates"] > placed["stats"]["duplicates"])
    assert dedup["rows"] == placed["rows"]
    assert dedup["stats"]["processed"] == placed["stats"]["processed"]
    print("PASS  Duplicate event ignored")
    cancel = path + "/" + key + "/cancel"
    assert call(cancel, {})["version"] == 2
    call(cancel, {}, expected=409)
    final = until(lambda v: shown(v, "CANCELLED"))
    assert final["stats"]["visible"] == baseline["orders"] + 1
    assert final["stats"]["processed"] == baseline["committed"] + 2
    print("PASS  Cancellation, version 2 and conflict on repeat")
    call("/lab/rebuild", {})
    cleared = call("/view")
    assert cleared["stats"]["paused"] and not cleared["rows"]
    call("/lab/resume", {})
    replay = until(lambda v: v["stats"]["position"] == final["stats"]["position"])
    assert replay["stats"] == final["stats"]
    assert [r["order"] for r in replay["rows"]] == [r["order"] for r in final["rows"]]
    print("PASS  Full retained-stream replay matches original view and counters")


if __name__ == "__main__":
    main()
