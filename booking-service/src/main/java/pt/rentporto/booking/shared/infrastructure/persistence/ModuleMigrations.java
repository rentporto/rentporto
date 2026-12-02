package pt.rentporto.booking.shared.infrastructure.persistence;

import java.util.List;
import org.flywaydb.core.Flyway;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Gives each module its own schema in the {@code booking} database, with its own migrations in
 * {@code db/{module}} and its own history table, so a module's migrations never depend on another's (ADR-15, ADR-31).
 *
 * <p>Spring Boot's Flyway migrates the tables of the service in the {@code public} schema first: the outbox, the
 * processed events, the scheduler locks and the event publication registry. The modules follow, all before JPA checks
 * the entities.
 */
@Configuration(proxyBeanMethods = false)
class ModuleMigrations {

    static final List<String> MODULES = List.of("reservation", "pricing", "payment");

    @Bean
    FlywayMigrationStrategy moduleMigrationStrategy() {
        return service -> {
            service.migrate();
            MODULES.forEach(module -> Flyway.configure()
                    .configuration(service.getConfiguration())
                    .schemas(module)
                    .defaultSchema(module)
                    .locations("classpath:db/" + module)
                    .load()
                    .migrate());
        };
    }
}
