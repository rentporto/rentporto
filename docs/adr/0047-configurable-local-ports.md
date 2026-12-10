# ADR-47: Configurable host ports of the local environment

- **Status:** Accepted
- **Date:** 2026-12-10
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-16, ADR-21; backlog RP-55

## Context

The local environment publishes PostgreSQL on port 5432 of the host, RabbitMQ on 5672 and 15672, and the gateway on 8080. The machines of the team are also used for other work, which may already use those ports. Running the Bruno collection end to end (RP-55) found two of them taken on the same machine:

- 5432, by a PostgreSQL installed on the machine;
- 8080, by the load balancer of a k3d cluster of another project.

With the ports fixed, the only way to run RentPorto was to stop the other work.

## Decision

- **Defaults:** the defaults stay as they are; nothing changes for a machine where the ports are free.
- **Variables:** four variables move a port of the host, set in the `.env` (read by Docker Compose and by `dev.sh`) or in the shell:

  | Variable | Default | Moves |
  |---|---|---|
  | `RENTPORTO_POSTGRES_PORT` | 5432 | PostgreSQL, published by Compose and used by the services |
  | `RENTPORTO_RABBITMQ_PORT` | 5672 | RabbitMQ, published by Compose and used by the services |
  | `RENTPORTO_RABBITMQ_CONSOLE_PORT` | 15672 | the console of RabbitMQ, published by Compose and used by `infra/verify.sh` |
  | `RENTPORTO_GATEWAY_PORT` | 8080 | the gateway, the API and the Swagger UI, and the address `dev.sh` checks and prints |

- **Configuration:** the shared configuration reads the port of PostgreSQL into `rentporto.postgres.port`, used by the URL of every database, and the port of RabbitMQ into `spring.rabbitmq.port`. The gateway reads its own port.
- **Names:** the variables start with `RENTPORTO_`. Kubernetes gives each pod a variable `<SERVICE>_PORT` per Service, such as `POSTGRES_PORT=tcp://10.43.0.12:5432`, which a plain `POSTGRES_PORT` would take as the port. In Kubernetes none of the four is set, so the defaults apply.
- **Bruno:** the collection keeps `http://localhost:8080/api/v1` in the `compose` environment; a run against another port gives it with `--env-var baseUrl=...`.

## Alternatives considered

- **Stop the other work while RentPorto runs** — the machines are shared with other projects, and their clusters and databases would have to be stopped and started again each time.
- **Different fixed ports for RentPorto** — any fixed port can be taken on another machine; the defaults are the ones every guide and tool expects.
- **A Compose override file per machine** — it would move the published ports, but not the ports the services, `dev.sh` and `verify.sh` connect to.

## Consequences

### Positive

- RentPorto runs next to other projects on the same machine, with no change to them.
- The defaults, the Kubernetes environment and the documentation of the usual ports stay as they were.

### Negative

- Prometheus in Compose keeps scraping the gateway on 8080, so with another port it misses the metrics of the gateway.
- The other ports of the infrastructure (Mailpit, Grafana, Prometheus, Zipkin, WireMock) stay fixed until another conflict asks for them.
