package pt.rentporto.booking;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.rentporto.booking.testing.BookingServiceTest;

@BookingServiceTest
class BookingApplicationTests {

    @Autowired
    private EntityManager entityManager;

    @Test
    void eachModuleHasItsOwnSchemaAndMigrationHistory() {
        for (String module : List.of("reservation", "pricing", "payment")) {
            Number applied = (Number) entityManager.createNativeQuery(
                    "SELECT count(*) FROM " + module + ".flyway_schema_history WHERE success").getSingleResult();
            assertThat(applied.intValue()).as("migrations applied to the %s schema", module).isPositive();
        }
    }

    @Test
    void noForeignKeyCrossesTheSchemas() {
        Number crossing = (Number) entityManager.createNativeQuery("""
                SELECT count(*)
                FROM pg_constraint c
                JOIN pg_class source ON source.oid = c.conrelid
                JOIN pg_class target ON target.oid = c.confrelid
                WHERE c.contype = 'f' AND source.relnamespace <> target.relnamespace
                """).getSingleResult();

        assertThat(crossing.intValue()).isZero();
    }
}
