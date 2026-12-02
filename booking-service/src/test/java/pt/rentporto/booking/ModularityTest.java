package pt.rentporto.booking;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * Fails if a module uses a class of another module outside its named interfaces, or if the modules depend on each
 * other in a cycle (ADR-15). The layers inside each module are checked by {@link ArchitectureTest}.
 */
class ModularityTest {

    @Test
    void theModulesRespectTheirBoundaries() {
        ApplicationModules.of(BookingApplication.class).verify();
    }
}
