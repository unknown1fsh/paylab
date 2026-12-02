package com.ssay.paylab.archrules;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.EvaluationResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Proves each rule actually fires, so a green service build means something. */
class PaylabArchitectureRulesTest {

    private static final JavaClasses FIXTURES = new ClassFileImporter().importPackages("com.ssay.paylab.fixture");

    @Test
    void domainMustNotUseSpring() {
        assertViolated(PaylabArchitectureRules.DOMAIN_IS_FRAMEWORK_FREE, "SpringAwareEntity");
    }

    @Test
    void controllersMustNotReachPersistence() {
        assertViolated(PaylabArchitectureRules.CONTROLLERS_DO_NOT_BYPASS_SERVICES, "LeakyController");
    }

    @Test
    void floatingPointMoneyIsRejected() {
        assertViolated(PaylabArchitectureRules.NO_FLOATING_POINT_FIELDS, "amount");
    }

    @Test
    void servicesMustLiveInImplPackage() {
        assertViolated(PaylabArchitectureRules.SERVICE_IMPLEMENTATIONS_LIVE_IN_IMPL_PACKAGE, "MisplacedService");
    }

    @Test
    void crossServiceDependencyIsRejected() {
        JavaClasses classes = new ClassFileImporter().importPackages("com.ssay.paylab.payment", "com.ssay.paylab.ledger");
        EvaluationResult payment = PaylabArchitectureRules.serviceIsolation("payment").evaluate(classes);
        EvaluationResult ledger = PaylabArchitectureRules.serviceIsolation("ledger").evaluate(classes);

        assertThat(payment.hasViolation()).isTrue();
        assertThat(payment.getFailureReport().getDetails()).anySatisfy(d -> assertThat(d).contains("FixtureLedgerThing"));
        assertThat(ledger.hasViolation()).isFalse();
    }

    @Test
    void unknownServiceRootIsRejected() {
        assertThatThrownBy(() -> PaylabArchitectureRules.serviceIsolation("billing"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void layeringBundleContainsEveryRule() {
        assertThat(PaylabArchitectureRules.layering()).hasSize(8);
    }

    private static void assertViolated(ArchRule rule, String expectedFragment) {
        EvaluationResult result = rule.evaluate(FIXTURES);
        assertThat(result.hasViolation()).as(rule.getDescription()).isTrue();
        assertThat(result.getFailureReport().getDetails()).anySatisfy(d -> assertThat(d).contains(expectedFragment));
    }
}
