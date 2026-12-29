"""Stop real containers, verify backlog and restart. Use only on the demo stack."""
import subprocess
import time
import uuid
from check import call, until


def compose(action, service):
    subprocess.run(["docker", "compose", action, service], check=True, timeout=60)


def place():
    key = str(uuid.uuid4())
    call("/commands/orders", {"product": "Espresso", "quantity": 1}, key, 201)
    return key


def visible(key):
    for _ in range(60):
        try:
            until(lambda v: any(row["order"]["id"] == key for row in v["rows"]))
            return
        except OSError:
            time.sleep(1)
    raise RuntimeError("Query did not recover")


if __name__ == "__main__":
    call("/lab/resume", {})
    try:
        compose("stop", "redis")
        first = place()
        time.sleep(1)
        assert call("/commands/stats")["waiting"] >= 1
    finally:
        compose("start", "redis")
    visible(first)
    print("PASS  Redis outage and outbox recovery")
    try:
        compose("kill", "query")
        second = place()
    finally:
        compose("start", "query")
    visible(second)
    print("PASS  Query process restart and catch-up")
