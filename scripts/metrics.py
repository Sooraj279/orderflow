"""Check the provisioned dashboard and wait for both Prometheus targets."""
from urllib.request import urlopen
import json
import time


def get(url):
    with urlopen("http://127.0.0.1:" + url, timeout=4) as response:
        return json.load(response)


for _ in range(30):
    try:
        dashboard = get("3000/api/dashboards/uid/orderflow")["dashboard"]
        data = get("9090/api/v1/query?query=up%7Bjob%3D%22orderflow%22%7D")["data"]
        if len(data["result"]) == 2 and all(r["value"][1] == "1" for r in data["result"]):
            assert len(dashboard["panels"]) == 4
            print("PASS  Four provisioned Grafana panels and both services scraped")
            break
    except OSError:
        pass
    time.sleep(2)
else:
    raise RuntimeError("Observability stack did not become ready")
