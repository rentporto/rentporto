# Load test of the booking-service

Measures how many availability searches and quotes the booking-service answers with 1, 2 and 3 replicas, and how its autoscaler (ADR-28) reacts to a constant load. `../load-booking.sh` only shows the autoscaler working: it asks for the OpenAPI document, which does not reach the database.

| File | What it does |
|---|---|
| `quotes.js` | the load, in [k6](https://k6.io): two availability searches for each quote, with random dates |
| `run.sh` | runs k6 in a pod of the cluster, prepares the replicas and puts everything back at the end |
| `plot.py` | draws the charts and prints the table |
| `charts` | the charts of the results below |

## Results

Measured on 28 December 2026 in a virtual machine with 2 CPUs and 8 GB, with each replica limited to 0.25 CPU. Each value is the median of three runs, and none of the requests failed.

| Replicas | Highest rate with p95 < 500 ms | p95 at that rate | Most answered |
|---|---|---|---|
| 1 | 200 req/s | 286 ms | 272 req/s |
| 2 | 400 req/s | 180 ms | 493 req/s |
| 3 | 600 req/s (the highest tested) | 107 ms | 600 req/s, not saturated |

![Requests answered per second and p95 latency with 1, 2 and 3 replicas, from 100 to 600 requests per second: each replica adds about 200 requests per second within the objective of 500 ms](charts/capacity.png)

With a constant load of 150 requests per second on two replicas that had just started, and the 1 CPU limit of the project, the third replica was ready 1 min 44 s after the start of the load. The p95 went from 2 s to 15 ms before that, when the JVMs warmed up.

![CPU per replica, replicas ready and p95 latency during the autoscaler test: the third replica is ready after the latency has already gone down](charts/autoscaling.png)

## How to run it

On the k3d cluster of `deploy.sh`, from the root of the repository:

```
(cd docs/bruno && npx @usebruno/cli@4.3.0 run --env k3d)     # data: the category ECMR with its rate card
CPU_LIMIT=250m ./infra/k8s/load-test/run.sh capacity 3       # about 45 minutes
./infra/k8s/load-test/run.sh autoscaling                     # about 8 minutes
pip install matplotlib
python3 infra/k8s/load-test/plot.py                          # --lang pt for the charts in Portuguese
```

The results stay in `infra/k8s/load-test/results`, which git ignores. `run.sh` without arguments lists its variables.

## How it measures

- **The load does not wait for the service.** Each step sends a fixed number of requests per second, so an overloaded service shows up as a higher latency and as fewer answers than requests. k6 keeps at most 200 requests waiting, so above the capacity the latency depends on this number, not only on the service.
- **The replicas are warm.** A JVM that has just started answers several times fewer requests than one that has compiled its code. Three replicas run all the time, they are warmed up together for seven minutes, and a Service of the test sends the load to only 1, 2 or 3 of them. Every second run goes in the opposite order.
- **The machine must not be the limit.** k6, PostgreSQL and the replicas share the same machine, so `CPU_LIMIT` lowers the CPU of each replica. Check that the machine still has CPU free during the test (`vmstat 5`, or `docker stats`); if not, lower `CPU_LIMIT` or `RATES`.
- **The gateway is left out**, because it limits the requests of each client (ADR-21).

The numbers depend on the machine and on `CPU_LIMIT`. They compare 1, 2 and 3 replicas; they are not the capacity of a production cluster.
