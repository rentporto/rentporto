# RentPorto

[![CI](https://github.com/rentporto/rentporto/actions/workflows/ci.yml/badge.svg)](https://github.com/rentporto/rentporto/actions/workflows/ci.yml)

RentPorto is the platform of a car-rental company in Porto, migrated from a modular monolith with a single shared
database to six Spring Boot microservices, one per bounded context or group of contexts. There is no frontend: every
interaction goes through the REST API ([ADR-13](docs/adr/0013-no-frontend.md)).

> **Status:** the six services are implemented. A rental runs from end to end through the API, from the quote to the
> receipt, with payments charged to a simulated provider ([ADR-29](docs/adr/0029-simulated-payments.md)).

- [Overview](#overview)
- [Architecture](#architecture)
- [Domain-driven design](#domain-driven-design)
- [Running locally](#running-locally)
- [Developing](#developing)
- [Deploying to Kubernetes (k3d)](#deploying-to-kubernetes-k3d)
- [Running in a virtual machine](#running-in-a-virtual-machine)
- [Documentation](#documentation)

## Overview

The life of a rental:

1. **Quote.** A customer registers, fills in the profile (tax number, driving licence) and asks for a quote for a
   vehicle category, at a station, for a period.
2. **Reservation.** The customer books and prepays. Once the payment succeeds, the reservation is confirmed and its
   contract terms are frozen.
3. **Pick-up.** An agent takes the deposit on the customer's card, and the fleet assigns a vehicle of the reserved
   category.
4. **Return.** The agent records the return inspection (odometer, fuel, damages). The late-return, fuel and damage
   charges are computed and the deposit is settled.
5. **Notifications.** The customer receives an email at each step, including a reminder before the pick-up.

| Role | What it does |
|---|---|
| Customer | Registers, manages the profile, quotes, books and cancels reservations, sees rentals and receipts |
| Agent | Looks up customers, handles the pick-ups of the day, hands over and receives vehicles |
| Fleet manager | Manages vehicle categories and vehicles, sends vehicles to maintenance, transfers them between stations |
| Pricing manager | Manages rate cards, seasons, fees, extras and coverages |
| Administrator | Creates the staff accounts, sees the notification history, looks up customers and payments |

Customers sign up themselves; the administrator creates the staff accounts. The first administrator is created when
the auth-service starts ([ADR-20](docs/adr/0020-jwt-key-and-first-administrator.md)).

## Architecture

![Containers: requests enter through the gateway to the six services; booking calls customer, and rental calls booking
and fleet, by REST; customer, booking, rental and fleet publish events to RabbitMQ, and booking, rental, fleet and
notification consume them; each service has its own database in PostgreSQL](docs/diagrams/03-containers.png)

The other diagrams, of the domain, the main flows, the databases, the deployment and the CI, are in
[`docs/diagrams`](docs/diagrams/README.md).

- **Gateway:** the only entry point, at `/api/v1`. It validates the JWT, routes each resource to the service that owns
  it and limits the requests of each client: 100 per minute, and 10 logins per minute per IP
  ([ADR-21](docs/adr/0021-entry-through-the-api-gateway.md)).
- **Data:** each service owns its database: one PostgreSQL instance, with one logical database and one user per
  service ([ADR-05](docs/adr/0005-postgresql-with-a-database-per-service.md)).
- **Communication:**
  - REST when the caller needs an immediate answer, messages on RabbitMQ when state changes
    ([ADR-02](docs/adr/0002-hybrid-communication.md), [ADR-03](docs/adr/0003-rabbitmq-as-message-broker.md));
  - calls between services carry the user's JWT ([ADR-22](docs/adr/0022-calls-between-services-with-the-user-jwt.md)).
- **Configuration:** a Spring Cloud Config Server serves the `config/` folder
  ([ADR-19](docs/adr/0019-external-configuration-in-config-server.md)).
- **Observability:**
  - metrics in Prometheus and Grafana ([ADR-24](docs/adr/0024-metrics-with-prometheus-and-grafana.md),
    [ADR-26](docs/adr/0026-grafana-dashboard.md));
  - traces in Zipkin ([ADR-25](docs/adr/0025-distributed-tracing-with-zipkin.md)).

| Service | Port | Bounded contexts |
|---|---|---|
| `gateway` | 8080 | — |
| `auth-service` | 8081 | Identity and Access |
| `customer-service` | 8082 | Customers |
| `fleet-service` | 8083 | Fleet |
| `booking-service` | 8084 | Reservations, Pricing, Payments |
| `rental-service` | 8085 | Rental |
| `notification-service` | 8086 | Notifications |
| `config-server` | 8888 | — |

**Stack:**

| Area | Technologies |
|---|---|
| Services | Java 25, Spring Boot 4.1, Spring Cloud 2025.1 (Gateway, Config, OpenFeign), Spring Modulith 2.1 |
| Security and resilience | Spring Security with RS256 JWT, Resilience4j |
| Data and messaging | PostgreSQL 17 with JPA and Flyway, RabbitMQ 4.1 |
| API documentation | springdoc OpenAPI, AsyncAPI |
| Observability | Micrometer, Prometheus, Grafana, Zipkin |
| Tests | JUnit, Testcontainers, WireMock, ArchUnit |
| Delivery | Docker, Kubernetes (k3d, Kustomize), GitHub Actions |

## Domain-driven design

### Bounded contexts

A simplified Event Storming found eight bounded contexts. The strongest boundary signal was polysemy: "vehicle" and
"customer" mean different things in the fleet, reservations, rental, pricing and payments. The contexts are grouped
into six services:

- **The booking-service holds three contexts** (Reservations, Pricing, Payments) as separate modules, each with its own
  database schema. Quote, reservation and prepayment happen in the same flow
  ([ADR-01](docs/adr/0001-decomposition-into-microservices.md), [ADR-15](docs/adr/0015-modular-structure-of-the-booking-service.md)).
- **Certified invoicing is out of scope:** it stays in the remaining monolith.

![Subdomains: reservations and pricing are core; rental, fleet and customers are supporting; payments, notifications,
and identity and access are generic](docs/diagrams/01-subdomains.png)

| Context | Owner | Main model | Responsibility |
|---|---|---|---|
| Identity and Access | auth-service | `Account`, `Email`, `Role` | Accounts, login, signing the JWT, publishing the JWKS |
| Customers | customer-service | `Customer`, `TaxNumber`, `DriverLicense`, `DriverProfile` | Customer profile and driver eligibility |
| Fleet | fleet-service | `Vehicle`, `VehicleCategory`, `Station`, `Transfer`, `VehicleAssignment`, `AcrissCode`, `LicensePlate` | Categories, vehicles and their status, station capacity, transfers, assigning a vehicle at pick-up |
| Reservations | booking-service `reservation` | `Reservation`, `CapacityUsage`, `CategoryView`, `CapacityView` | Availability, the reservation saga, cancellation, expiry and no-shows |
| Pricing | booking-service `pricing` | `Quote`, `ContractTerms`, `RateCard`, `Season`, `Fee`, `Extra`, `Coverage` | The price list, quotes and their contract terms |
| Payments | booking-service `payment` | `Payment` (prepayment, refund, deposit, capture, extra charge) | Charging a simulated payment provider ([ADR-29](docs/adr/0029-simulated-payments.md)), refunds, deposits and receipts |
| Rental | rental-service | `RentalAgreement`, `ContractTerms`, `ReturnInspection`, `Settlement`, `Money` | Pick-up, return inspection, extra charges, settlement |
| Notifications | notification-service | `Notification`, `Recipient`, `PickupReminder` | Customer emails and pick-up reminders |

### Ubiquitous language

| Term | Meaning |
|---|---|
| Category | An ACRISS code (e.g. `CDMR`). Customers reserve a category, not a vehicle; a vehicle of that category is assigned at pick-up ([ADR-10](docs/adr/0010-reserve-by-category.md)). |
| Station capacity | How many vehicles of a category a station can deliver. It limits availability. |
| Contract terms | Daily rate, extras, coverage, excess, deposit and fuel prices agreed at booking. They are frozen in the `ReservationConfirmed` event, so a later price change does not affect the rental ([ADR-09](docs/adr/0009-contract-terms-in-reservation-confirmed.md)). |
| Deposit | An amount held on the customer's card at pick-up. At return it is settled: the amount due is captured and the rest is released. |
| Return inspection | Odometer, fuel level and damages recorded at return. They drive the extra charges (late return, fuel, damage). |
| Settlement | The final account of a rental. |
| Transfer | Moving a vehicle between stations. |
| No-show | A confirmed reservation whose customer never picked up the vehicle. |

### Integration between contexts

![Context map: the relations between the eight bounded contexts and the payment provider, from upstream to downstream,
with the pattern of each one and whether it uses REST or events](docs/diagrams/02-context-map.png)

Every message uses the same envelope (`eventId`, `type`, `version`, `occurredAt`, `correlationId`, `payload`).
- **Events** go to the topic exchange `rentporto.events`.
- **Commands** go to their own queue.

The contracts are in [`docs/asyncapi/asyncapi.yaml`](docs/asyncapi/asyncapi.yaml). The queues and their dead-letter
queues are in [`infra/rabbitmq/definitions.json`](infra/rabbitmq/definitions.json).

| Message | Published by | Consumed by |
|---|---|---|
| `CustomerRegistered` | customer | notification |
| `StationCapacityChanged`, `VehicleCategoryChanged` | fleet | booking |
| `ReservationConfirmed`, `ReservationCancelled`, `ReservationNoShow` | booking | rental, notification |
| `ReservationExpired`, `PaymentFailed`, `PaymentRefunded` | booking | notification |
| `DepositSettled` | booking | rental |
| `RentalStarted` | rental | booking, notification |
| `VehicleReturned` | rental | fleet, booking |
| `RentalClosed` | rental | notification |
| `SettleDeposit` (command) | rental | booking |

Synchronous calls:
- **rental → fleet:** assigns a vehicle at pick-up. It is retried, which is safe because of the `Idempotency-Key`.
- **rental → booking:** takes the deposit at pick-up.
- **booking → customer:** reads the driver profile when booking.

Each one has a timeout and its own circuit breaker, whose state is on the Grafana dashboard.

### Reservation saga

The `reservation` module orchestrates the booking, and the state of the reservation is the state of the saga
([ADR-06](docs/adr/0006-orchestrated-saga-for-reservations.md), [ADR-29](docs/adr/0029-simulated-payments.md)):

1. In one transaction, it checks the capacity, uses the quote and creates the reservation as `PENDING_PAYMENT`.
2. After the commit, the `payment` module charges the payment provider.
3. If the payment succeeds, the reservation becomes `CONFIRMED` and `ReservationConfirmed` is published. If it fails,
   the reservation becomes `PAYMENT_FAILED` and the capacity is released.
4. A scheduler expires reservations that are not paid within 15 minutes and marks the no-shows.
5. A cancellation, a no-show or a payment that arrives after the reservation expired asks the `payment` module for the
   refund that is due ([ADR-37](docs/adr/0037-expiry-and-late-payment.md),
   [ADR-38](docs/adr/0038-reservation-cancellation.md), [ADR-39](docs/adr/0039-pick-up-and-no-show.md)).

![Sequence of the reservation saga: the reservation is created as PENDING_PAYMENT and, after the commit, its payment is
charged; if the card is accepted, it is CONFIRMED and the rental and notification services are told; if not, it is
PAYMENT_FAILED and the capacity is released](docs/diagrams/05-reservation-saga.png)

The reactions are choreographed by events:
- **On confirmation:** the rental-service creates the rental agreement, and the notification-service emails the
  customer.
- **At return:**
  - one transaction records `VehicleReturned` and the `SettleDeposit` command;
  - `DepositSettled` closes the agreement and publishes `RentalClosed`.

### Reliability patterns

- **Transactional outbox:** a message is written in the same transaction as the change and published afterwards
  ([ADR-07](docs/adr/0007-outbox-and-idempotent-consumers.md)).
- **Idempotent consumers:** each consumer records the events it has handled, so a message delivered twice is handled
  once.
- **Retries and dead-letter queues:** three attempts with backoff, then the message goes to the queue's `.dlq`.
- **Shared lock in JPA:** a scheduled task runs on one replica only
  ([ADR-18](docs/adr/0018-shared-lock-in-jpa.md)).
- **Timeouts and circuit breakers:** every synchronous call between services has both, so a service that is slow or
  down does not hold its callers ([ADR-02](docs/adr/0002-hybrid-communication.md)).
- **Isolated payments:** the calls to the payment provider run on their own thread pool, with a timeout and a circuit
  breaker. When the provider does not answer, the reservations being paid fail, while search and quotes keep answering
  ([ADR-42](docs/adr/0042-prepayment-charge.md)); the [infrastructure README](infra/README.md#payments) shows how to
  see it on the dashboard.
- **`Idempotency-Key`:** creating a resource twice with the same key returns the same resource.
- **Anti-corruption layers:**
  - each service translates the messages and responses of other services into its own model;
  - the domain never uses the shared message contracts.

### Code structure

Each service follows a hexagonal architecture ([ADR-15](docs/adr/0015-modular-structure-of-the-booking-service.md)):
- **Dependencies point inwards:** `api` and `infrastructure` → `application` → `domain`.
- **The domain does not use Spring.**
- **The application reaches the outside only through its ports.**

Inside each layer there is one folder per kind of file ([ADR-30](docs/adr/0030-package-organisation.md)):

```
pt/rentporto/{service}/
├── api/             contract · controller · request · response · model
├── application/     service · port · exception · model
├── domain/          model · repository · service · exception
└── infrastructure/  one folder per technology: persistence, messaging, security, client, mail…
```

These rules are not just conventions. The `ArchitectureTest` of every service runs
[`ArchitectureRules`](common-web/src/test/java/pt/rentporto/web/testing/ArchitectureRules.java) (ArchUnit), so a class in
the wrong layer or folder fails the build.

## Running locally

**Prerequisites:**
- JDK 25: with SDKMAN, `sdk env` reads [`.sdkmanrc`](.sdkmanrc);
- Docker with Compose v2;
- Node.js, only for the Bruno CLI.

Always use the Maven wrapper (`./mvnw`).

**Start everything** with the development script:

```bash
./dev.sh                  # every service, in the background
./dev.sh fleet-service    # one service in this terminal, with the others as they are; Ctrl+C stops it
./dev.sh stop             # stop the services and the infrastructure, keeping the data
```

- **`./dev.sh`:**
  - starts the infrastructure in Docker Compose (PostgreSQL, RabbitMQ, Mailpit, Prometheus, Grafana, Zipkin,
    WireMock);
  - builds every service;
  - starts the Config Server first, then the other services and the gateway in the background, and waits until they
    are up;
  - each service writes its log to `<service>/target/<service>.log`.
- **`./dev.sh <service>`:**
  - stops the copy of that service running in the background, rebuilds it and runs it in the terminal;
  - extra arguments go to the service, e.g. `./dev.sh fleet-service --logging.level.pt.rentporto=debug`.
- **Passwords:** the infrastructure passwords default to the values in [`.env.example`](.env.example). To change
  them, copy it to `.env`.
- **Ports in use:** when another program on the machine already uses the port of PostgreSQL, RabbitMQ or the gateway,
  set `RENTPORTO_POSTGRES_PORT`, `RENTPORTO_RABBITMQ_PORT`, `RENTPORTO_RABBITMQ_CONSOLE_PORT` or
  `RENTPORTO_GATEWAY_PORT` in the `.env` or in the shell, e.g. `RENTPORTO_GATEWAY_PORT=18080 ./dev.sh`; the API is
  then on that port ([ADR-47](docs/adr/0047-configurable-local-ports.md)).

Without the script, start the infrastructure, build once and start the Config Server before the other services, each
in its own terminal:

```bash
docker compose up -d --wait
./infra/verify.sh
./mvnw -DskipTests clean install
./mvnw -pl config-server spring-boot:run
./mvnw -pl auth-service spring-boot:run      # and the same for the other services and the gateway
```

**The `dev` profile** is the default:
- **Configuration:** the Config Server reads the local [`config/`](config) folder, so a change applies when the
  service restarts, without a commit.
- **First administrator:** the auth-service creates it at startup. Its credentials are in
  [`config/auth-service.yml`](config/auth-service.yml) and in the [infrastructure README](infra/README.md).
- **JWT key:** the auth-service generates a new key at each start, so log in again after restarting it.

| What | Where |
|---|---|
| API | http://localhost:8080/api/v1 |
| Swagger UI (all services) | http://localhost:8080/api/docs |
| Mailpit (emails sent) | http://localhost:8025 |
| RabbitMQ console | http://localhost:15672 |
| Prometheus | http://localhost:9090 |
| Grafana dashboard | http://localhost:3000/d/rentporto |
| Zipkin | http://localhost:9411 |

**Try the API** with the [Bruno collection](docs/bruno/README.md). It has one folder per role, logs in by itself,
and its `full-flow` folder runs a rental from the registration of the customer to the receipt:

```bash
cd docs/bruno
npx @usebruno/cli@4.3.0 run --env compose
npx @usebruno/cli@4.3.0 run full-flow --env compose --env-var baseUrl=http://localhost:18080/api/v1   # another port
```

**Payments** are simulated: the test card of the reservation decides the answer (`card_ok`, `card_declined`,
`card_no_extra`, `card_slow`). See [ADR-29](docs/adr/0029-simulated-payments.md) and the
[infrastructure README](infra/README.md).

**Stopping:**
- `./dev.sh stop` stops the services and the infrastructure, and keeps the data. `docker compose stop` does the same
  for the infrastructure only.
- `docker compose down -v` also deletes the volumes, and with them **all the local data**.

## Developing

**Build and test** (the integration tests use Testcontainers, so Docker must be running; they do not need the Config
Server):

```bash
./mvnw clean verify                          # every module
./mvnw -pl fleet-service -am clean verify    # one service and the modules it uses
```

**Contracts are tested:**
- **OpenAPI:** `OpenApiContractTest` compares each service's API with its committed contract in
  [`docs/openapi/`](docs/openapi). After an intended change, regenerate the contract with
  `./mvnw -pl <service> -am clean verify -Dopenapi.update=true`, then commit it.
- **AsyncAPI:** the `common-events` tests check [`docs/asyncapi/asyncapi.yaml`](docs/asyncapi/asyncapi.yaml) and the
  RabbitMQ definitions against the message classes.

**Conventions:**
- **Stories and branches:**
  - each user story is an issue `RP-NN`, written with the issue template;
  - work happens on a branch per story, with commits like `feat(RP-54): …` or `refactor: …`;
  - pull requests follow the [template](.github/pull_request_template.md);
  - `main` only accepts pull requests whose `CI result` check passes
    ([ADR-17](docs/adr/0017-public-repository.md)).
- **Architecture decisions:** each one is an ADR in [`docs/adr`](docs/adr/README.md). To add one, copy
  `0000-template.md` to the next number. A change of decision gets a new ADR, which supersedes the old one; an accepted ADR
  is only edited to keep it accurate.
- **Shared files:**
  - configuration changes go through pull requests to [`config/`](config);
  - the Grafana dashboard is code: change [`infra/grafana/dashboards/rentporto.json`](infra/grafana/dashboards/rentporto.json),
    not the Grafana UI.
- **Endpoints:**
  - a new public resource needs a route in the gateway;
  - endpoints used only by other services live under `/internal/**`, and the gateway does not expose them.

```
├── auth-service, customer-service, fleet-service,
│   booking-service, rental-service, notification-service
├── gateway            API gateway
├── config-server      Spring Cloud Config Server
├── common-events      message contracts shared by the services
├── common-messaging   outbox, idempotent consumers, scheduler lock
├── common-web         error format, OpenAPI, security, clock; test helpers
├── config             configuration served by the Config Server
├── infra              compose infrastructure, Kubernetes manifests, Prometheus, Grafana, RabbitMQ
├── docs               ADRs, diagrams, OpenAPI, AsyncAPI, Bruno collection
├── compose.yaml       local infrastructure
├── Vagrantfile        virtual machine with every tool installed
├── dev.sh             running the services locally
└── deploy.sh          deployment to k3d
```

## Deploying to Kubernetes (k3d)

There is no cloud environment. The production-like deployment is a local Kubernetes cluster in k3d, with the same
images, probes, resource limits, secrets and autoscaling a real cluster would use
([ADR-16](docs/adr/0016-k3d-as-local-cluster.md), [ADR-23](docs/adr/0023-deployment-on-k3d.md)).

![Deployment on k3d: the Ingress sends /api to the gateway, which reaches the booking-service, with 2 to 3 replicas, and
the other services; they use PostgreSQL, RabbitMQ and the Secrets generated by the deploy; Prometheus reads the metrics,
and the config-server reads the configuration from GitHub](docs/diagrams/17-k3d-deployment.png)

**Prerequisites:** Docker with about 10 GB of memory, `k3d`, `kubectl`, `openssl`, `curl` and `python3`.

```bash
./deploy.sh                           # create or start the cluster, build, deploy and check
./deploy.sh --skip-build              # reuse the images already built
CONFIG_LABEL=<branch> ./deploy.sh     # the Config Server reads another branch pushed to GitHub
```

The script:

1. **Cluster:** creates the cluster `rentporto` (or starts it), without switching your `kubectl` context. Use
   `--context k3d-rentporto` in your commands.
2. **Images:** builds the eight applications and imports their images into the cluster.
3. **Secrets:** creates the ones that do not exist yet, with random passwords and a new key to sign the JWT.
4. **Manifests:** applies the `k3d` overlay of [`infra/k8s`](infra/k8s).
5. **Waiting:** waits until every pod is ready.
6. **Checks:**
   - the administrator logs in through the Ingress;
   - the Swagger UI answers;
   - Prometheus scrapes every application and RabbitMQ;
   - the Grafana dashboard works;
   - Zipkin has the trace of the login;
   - the autoscaler measures the CPU.

To reach the system, add these two lines to `/etc/hosts`:

```
127.0.0.1 rentporto.local
::1 rentporto.local
```

- **API:** http://rentporto.local/api/v1.
- **Swagger UI:** http://rentporto.local/api/docs.
- **Administrator password:**
  ```bash
  kubectl --context k3d-rentporto -n rentporto get secret auth-service -o jsonpath='{.data.AUTH_ADMIN_PASSWORD}' | base64 --decode
  ```
- **Tools:** the Ingress only routes `/api`, so open the tools with a port-forward, for example
  `kubectl --context k3d-rentporto -n rentporto port-forward svc/grafana 3000`. The services are `rabbitmq` 15672,
  `mailpit` 8025, `prometheus` 9090, `grafana` 3000 and `zipkin` 9411.
- **Autoscaling:** the booking-service scales between 2 and 3 replicas with its CPU
  ([ADR-28](docs/adr/0028-booking-service-autoscaling.md)). `./infra/k8s/load-booking.sh` puts load on it, so
  you can watch it scale. The load test that measures its capacity with 1, 2 and 3 replicas is in
  [`infra/k8s/load-test`](infra/k8s/load-test/README.md).
- **Removing everything:** `k3d cluster delete rentporto` deletes the cluster, its secrets and its data.

**Load test of the booking-service:** with 0.5 CPU per replica, on a MacBook Pro with an Apple M1 Pro, one replica keeps
up with 400 requests per second, two with 1000 and three with at least 1200, the highest rate tested.

![Requests answered per second and p95 latency with 1, 2 and 3 replicas, from 200 to 1200 requests per second: one
replica stops at about 450 requests per second, two at about 1100, and three answer all of
them](infra/k8s/load-test/charts/capacity.png)

With a constant load of 150 requests per second and 1 CPU per replica, the autoscaler had the third replica ready after
1 min 28 s. The latency had already gone down by then, because the JVMs had warmed up.

![CPU per replica, replicas ready and p95 latency during the autoscaler test: the third replica is ready after the
latency has already gone down](infra/k8s/load-test/charts/autoscaling.png)

**Continuous integration** ([`ci.yml`](.github/workflows/ci.yml)) runs on every pull request and on every push to
`main`:
- builds and tests the services the change affects;
- on `main`, publishes their images to `ghcr.io/rentporto/<service>`, tagged with the commit;
- checks the message contracts;
- starts the compose infrastructure;
- validates the Kubernetes manifests.

## Running in a virtual machine

The [`Vagrantfile`](Vagrantfile) creates an Ubuntu 24.04 machine in VirtualBox with everything the project needs
(Docker, JDK 25, k3d, `kubectl` and Node.js) and a copy of the project in `~/rentporto`. It works on ARM (Apple Silicon)
and on Intel/AMD computers: Vagrant downloads the Ubuntu of the right architecture, from a
[release](https://github.com/rentporto/rentporto/releases/tag/vagrant-box-ubuntu-24.04-202510.26.0) of this repository.

**Prerequisites:** [Vagrant](https://developer.hashicorp.com/vagrant/install) 2.4 or later,
[VirtualBox](https://www.virtualbox.org/wiki/Downloads) 7.2 or later, internet access, and a computer with 16 GB of
memory and 25 GB of free disk: the machine uses 12 GB of memory, 4 CPUs and, with the cluster, about 20 GB of disk.

```bash
vagrant up          # create the machine the first time, and start it
vagrant ssh         # open a terminal in it
cd rentporto
./deploy.sh         # the k3d cluster; or ./dev.sh for the development environment, one at a time
```

- **Addresses:** the ports of the machine are forwarded to the same ports of your computer, so the addresses of
  [Running locally](#running-locally) work in its browser. The k3d cluster is on port 8000: add
  `127.0.0.1 rentporto.local` to the hosts file of the computer and open http://rentporto.local:8000/api/docs.
- **Ports in use:** when a port of the computer is taken, `vagrant up` chooses another one; `vagrant port` lists them.
- **Tools of the cluster:** a port-forward has to listen on every address of the machine to be reached from outside it:
  `kubectl --context k3d-rentporto -n rentporto port-forward --address 0.0.0.0 svc/grafana 3000`.
- **Project:** the copy is a clone of your repository, on the same branch and with its commits only. Uncommitted changes
  stay out, and `git pull` in the machine brings the new commits.
- **Size:** `RENTPORTO_VM_MEMORY=8192 RENTPORTO_VM_CPUS=2 vagrant up` creates a smaller machine, enough for `./dev.sh`.
- **Stopping:** `vagrant halt` stops the machine and keeps the data; `vagrant destroy` deletes it.

**Exporting the machine** to a single file, which opens in VirtualBox without Vagrant (user and password `vagrant`):

```bash
vagrant halt
VBoxManage export rentporto -o ../rentporto.ova
```

The `.ova` only runs on computers of the architecture where it was created: one made on Apple Silicon does not start on
an Intel/AMD computer, nor the other way round. Exported after `./deploy.sh`, it has about 10 GB, and the cluster starts
with the machine, on the same ports, in about 5 minutes.

## Documentation

| Document | Content |
|---|---|
| [`docs/adr`](docs/adr/README.md) | Architecture decision records |
| [`docs/openapi`](docs/openapi) | OpenAPI contract of each service, also browsable in the Swagger UI |
| [`docs/asyncapi/asyncapi.yaml`](docs/asyncapi/asyncapi.yaml) | Contract of the messages |
| [`docs/diagrams`](docs/diagrams/README.md) | Diagrams of the domain, the architecture, the main flows and the databases |
| [`docs/bruno`](docs/bruno/README.md) | Bruno collection, one folder per role and a full rental |
| [`infra/README.md`](infra/README.md) | Local infrastructure and the k3d cluster in detail |

## Team

Nuno Soares and Vitor Sousa.
