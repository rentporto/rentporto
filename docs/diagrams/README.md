# Diagrams

Diagrams of RentPorto: the domain, the architecture, the main flows, the databases, the deployment and the continuous integration.

| No. | Diagram | What it shows |
|---|---|---|
| 01 | [Subdomains](#01-subdomains) | Core, supporting and generic subdomains, with the bounded context and the service of each one |
| 02 | [Context map](#02-context-map) | The relations between the bounded contexts, by REST and by events |
| 03 | [Containers](#03-containers) | The gateway, the services, RabbitMQ, PostgreSQL and the platform, and how they communicate |
| 04 | [RabbitMQ topology](#04-rabbitmq-topology) | The publishers, the exchanges, and the queues of each consumer with their routing keys |
| 05 | [Reservation saga](#05-reservation-saga) | From the request to the confirmed reservation or the failed payment |
| 06 | [Pick-up](#06-pick-up) | The deposit, the assignment of a vehicle and the start of the rental |
| 07 | [Return and settlement](#07-return-and-settlement) | The extra charges, the settlement of the deposit and the closing of the rental |
| 08 | [auth-service](#08-auth-service) | Accounts and their roles |
| 09 | [customer-service](#09-customer-service) | Customer profiles and driving licences |
| 10 | [fleet-service](#10-fleet-service) | Stations, categories, vehicles, transfers and assignments |
| 11 | [rental-service](#11-rental-service) | Rental agreements, with their extras, drivers, damages and charges |
| 12 | [notification-service](#12-notification-service) | Recipients, emails sent and pick-up reminders |
| 13 | [Messaging tables](#13-messaging-tables) | Outbox, processed events and scheduler lock |
| 14 | [booking-service: reservation and payment](#14-booking-service-reservation-and-payment) | Reservations, payments, the capacity of the stations and the events between modules |
| 15 | [booking-service: pricing](#15-booking-service-pricing) | Quotes and the price list |
| 16 | [Hexagonal layers](#16-hexagonal-layers) | The layers of a service and the folders of each layer |
| 17 | [Deployment on k3d](#17-deployment-on-k3d) | The cluster, and what `deploy.sh` creates in it |
| 18 | [CI pipeline](#18-ci-pipeline) | The jobs of a pull request and of a push to `main` |

## Domain

### 01. Subdomains

The booking-service holds both core subdomains, and also Payments, which is generic: quote, reservation and prepayment happen in the same flow ([ADR-01](../adr/0001-decomposition-into-microservices.md)).

![Subdomains grouped into core, supporting and generic](01-subdomains.png)

### 02. Context map

The three contexts of the booking-service run in the same process, so they work together without REST or RabbitMQ. Between services, a call is REST when the answer is needed at once, and an event when something has changed ([ADR-02](../adr/0002-hybrid-communication.md)).

![Context map, with the pattern of each relation](02-context-map.png)

## Architecture

### 03. Containers

The Ingress only exists on the k3d cluster; in the local environment, the client calls the gateway directly.

![Containers, from the client to the databases](03-containers.png)

### 04. RabbitMQ topology

Each consumer has one queue per event, so a message that fails in one service does not hold the others. In the booking-service, each module has its own queues ([ADR-03](../adr/0003-rabbitmq-as-message-broker.md)).

![Publishers, exchanges and queues of RabbitMQ](04-rabbitmq-topology.png)

### 16. Hexagonal layers

Every service has these layers; in the booking-service, they are inside each module. `ArchitectureTest` fails the build when a class is in the wrong layer or folder ([ADR-15](../adr/0015-modular-structure-of-the-booking-service.md), [ADR-30](../adr/0030-package-organisation.md)).

![Layers of a service and the direction of their dependencies](16-hexagonal-layers.png)

## Main flows

### 05. Reservation saga

The card is charged only after the commit, so no database lock waits for the payment provider. Not in the diagram: a reservation that is not paid within 15 minutes expires, and a payment that arrives later is refunded ([ADR-06](../adr/0006-orchestrated-saga-for-reservations.md), [ADR-37](../adr/0037-expiry-and-late-payment.md)).

![Sequence of the reservation saga](05-reservation-saga.png)

### 06. Pick-up

The deposit comes before the vehicle, so a declined card never leaves a vehicle assigned. A pick-up that failed halfway can be tried again: it goes on from where it stopped, without a second deposit or a second vehicle ([ADR-44](../adr/0044-deposit-hold.md)).

![Sequence of the pick-up](06-pick-up.png)

### 07. Return and settlement

The agent gets the answer before the deposit is settled, which happens by messages. If the card declines the charge above the deposit, the rental still closes and the amount stays outstanding ([ADR-45](../adr/0045-deposit-settlement.md)). The `reservation` module only needs the return of a one-way rental, to free its pick-up station ([ADR-35](../adr/0035-one-way-rule-in-capacity.md)).

![Sequence of the return and the settlement of the deposit](07-return-and-settlement.png)

## Databases

Each service has its own database, and no foreign key leaves it: a dashed line joins two tables by identifier only ([ADR-05](../adr/0005-postgresql-with-a-database-per-service.md)).

### 08. auth-service

Only the hash of the password is stored. An account can have several roles.

![Tables of the auth-service](08-er-auth.png)

### 09. customer-service

The driver profile (age and years of licence) is not stored: it is computed from these dates for the day of the pick-up.

![Table of the customer-service](09-er-customer.png)

### 10. fleet-service

The capacity of a station is not a table: it is counted from the vehicles. `vehicle_status_changes` keeps the history of each vehicle.

![Tables of the fleet-service](10-er-fleet.png)

### 11. rental-service

The contract terms are copied from `ReservationConfirmed`, so a later price change does not affect the rental ([ADR-09](../adr/0009-contract-terms-in-reservation-confirmed.md)). The columns of the pick-up, the return and the settlement are empty until each step happens.

![Tables of the rental-service](11-er-rental.png)

### 12. notification-service

The service keeps its own copy of the name and email of each customer, so it sends emails without calling the customer-service.

![Tables of the notification-service](12-er-notification.png)

### 13. Messaging tables

These tables are in the database of every service that uses RabbitMQ, which is all of them except the auth-service ([ADR-07](../adr/0007-outbox-and-idempotent-consumers.md), [ADR-18](../adr/0018-shared-lock-in-jpa.md)).

![Outbox, processed events and scheduler lock tables](13-er-messaging.png)

### 14. booking-service: reservation and payment

Each module has its own schema, and `event_publication` is in `public`, shared by the modules: an event between them that was not handled is sent again when the service restarts ([ADR-31](../adr/0031-module-schemas-and-event-registry.md)). A refund, a deposit, a capture and an extra charge are also rows of `payments`, told apart by `type`.

![Tables of the reservation and payment modules, and the event registry](14-er-booking-reservation-payment.png)

### 15. booking-service: pricing

A quote never changes: it keeps all its lines and contract terms, so nothing is calculated again later ([ADR-32](../adr/0032-immutable-quotes-with-contract-terms.md)). `categories` is filled by the events of the fleet-service.

![Tables of the pricing module](15-er-booking-pricing.png)

## Deployment and CI

### 17. Deployment on k3d

The ConfigMap holds the branch that the config-server reads, which is `main` unless `CONFIG_LABEL` names another. The Secrets are created only once, so a new deploy keeps the same passwords ([ADR-23](../adr/0023-deployment-on-k3d.md)).

![Deployment on the k3d cluster](17-k3d-deployment.png)

### 18. CI pipeline

Only the jobs affected by the change run, and a job that is skipped does not fail `CI result`. The images are published only on a push to `main` ([ADR-17](../adr/0017-public-repository.md)).

![Jobs of the CI pipeline](18-ci-pipeline.png)
