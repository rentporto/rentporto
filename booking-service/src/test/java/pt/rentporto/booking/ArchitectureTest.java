package pt.rentporto.booking;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.payment.application.port.PaymentProvider;
import pt.rentporto.web.testing.ArchitectureRules;

class ArchitectureTest {

    private static final String SIMULATED_PROVIDER = "pt.rentporto.booking.payment.infrastructure.simulated..";

    @Test
    void followsTheHexagonalArchitectureOfAdr15() {
        ArchitectureRules.verify("pt.rentporto.booking");
    }

    @Test
    void onlyTheSimulatedAdapterKnowsThePaymentProviderAndTheRestUsesItsPort() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("pt.rentporto.booking");

        noClasses().that().resideOutsideOfPackage(SIMULATED_PROVIDER)
                .should().dependOnClassesThat().resideInAPackage(SIMULATED_PROVIDER)
                .because("the code outside the adapter uses only the PaymentProvider port (ADR-29, ADR-41)")
                .check(classes);

        classes().that().implement(PaymentProvider.class)
                .should().resideInAPackage(SIMULATED_PROVIDER)
                .because("the simulated provider is the only adapter of the PaymentProvider port (ADR-29)")
                .check(classes);

        noClasses().that().resideOutsideOfPackages("pt.rentporto.booking.payment.application..", SIMULATED_PROVIDER)
                .should().dependOnClassesThat().areAssignableTo(PaymentProvider.class)
                .because("only the application of the payment module calls the provider (ADR-15, ADR-29)")
                .check(classes);
    }
}
