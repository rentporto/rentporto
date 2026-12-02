# ADR-31: Module schemas migrated by Flyway and the event publication registry in JPA

- **Status:** Accepted
- **Date:** 2026-12-02
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-07, ADR-15, ADR-18; backlog RP-60

## Context

ADR-15 gives each module of the `booking-service` its own schema, with its own Flyway migrations, and keeps the internal events between the modules in the Spring Modulith event publication registry. It does not say how one Spring Boot Flyway migrates three schemas with separate histories, where the tables of the service itself live (outbox, processed events, scheduler lock, event registry), nor which implementation of the registry to use. Spring Modulith has a JDBC and a JPA registry, and the project's persistence is done in JPA (ADR-18).

## Decision

### Schemas and migrations

- The `booking` database has four schemas:
  - `public`: the tables of the service, shared by the modules: `outbox`, `processed_events` and `scheduler_lock` (`db/messaging` of `common-messaging`) and `event_publication` (`db/shared`);
  - `reservation`, `pricing` and `payment`: the tables of each module, with migrations in `db/{module}`.
- Spring Boot's Flyway migrates `public` (`spring.flyway.locations` in `config/booking-service.yml`).
- A `FlywayMigrationStrategy` (`ModuleMigrations`, in the `shared` module) then runs one Flyway per module, with the same connection: `schemas` and `defaultSchema` set to the module, so each schema has its own `flyway_schema_history` and Flyway creates it if it does not exist.
- Everything is migrated before JPA validates the entities (`ddl-auto: validate`). The entities state their schema in `@Table(schema = …)`.
- A foreign key never crosses two schemas; a test checks it on the real database.

### Event publication registry

- The registry is the JPA one (`spring-modulith-starter-jpa`), so the project's persistence stays in JPA. Its table, `event_publication`, is created by a Flyway migration, like every other table.
- An event is written to the registry in the transaction that publishes it, and marked as completed when its `@ApplicationModuleListener` ends without error.
- `spring.modulith.events.republish-outstanding-events-on-restart` resubmits, at startup, the events whose listener did not complete. So the listeners between modules must be idempotent, like the RabbitMQ consumers (ADR-07).

### Boundaries between modules

- `shared` is an open module: it holds configuration (security, persistence) and no business rules, so every module may use it.
- A module exposes to the others only a `provided` named interface, in `application/port/provided`: an interface (e.g. `PricingApi`) with the records it returns nested inside it. The rest of the module is internal.
- `ModularityTest` runs `ApplicationModules.of(BookingApplication.class).verify()`; the `ArchitectureTest` checks the layers inside each module.

## Alternatives considered

- **One Flyway with every migration in `db/migration`, each file creating its tables in its schema** — one history for the three modules, so a module's migration numbers depend on the others'.
- **`spring.flyway.schemas` with the three schemas** — creates the schemas, but keeps one history and one set of locations.
- **The JDBC registry of Spring Modulith** — it can create its own table, but brings `JdbcTemplate` next to the JPA persistence, which ADR-18 avoided.
- **Expose each module's whole `application` package** — less code, but the outbound ports and the services would also be visible to the other modules.

## Consequences

### Positive

- Each module can be split into its own service with its schema and its migration history as they are.
- The internal events survive a restart and are retried, without new infrastructure.
- All the persistence of the service stays in JPA and in Flyway.

### Negative

- Four migration histories in the same database.
- The listeners between modules must tolerate being called twice.
- A new module must be added to the list of `ModuleMigrations`.
