package com.ssay.paylab.archrules;

import com.tngtech.archunit.lang.ArchRule;

import java.util.Arrays;
import java.util.List;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

/**
 * Layering and isolation rules shared by every PayLab service.
 *
 * <p>Package convention per service ({@code com.ssay.paylab.<service>}):
 * {@code controller · dto · mapper · service · service.impl · domain · persistence · integration ·
 * messaging · config · exception}.
 *
 * <p>Rules allow empty matches so a young service passes until it has classes in a layer;
 * the fixtures in this module's tests prove each rule fires on a violation.
 */
public final class PaylabArchitectureRules {

    /** Every deployable service root. A service may not depend on another one's packages. */
    public static final List<String> SERVICE_ROOTS = List.of(
            "payment", "vault", "acquirer", "ledger", "payout", "recon", "notification", "adminbff");

    private static final String ROOT = "com.ssay.paylab.";

    private PaylabArchitectureRules() {
    }

    /** Domain model stays plain Java: no Spring, no JPA, no web, no Jackson. */
    public static final ArchRule DOMAIN_IS_FRAMEWORK_FREE = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework..", "jakarta.persistence..", "jakarta.servlet..",
                    "com.fasterxml.jackson..", "tools.jackson..", "org.hibernate..")
            .allowEmptyShould(true)
            .because("business rules must be testable without a framework");

    /** Controllers stay thin: they never reach persistence or integration directly. */
    public static final ArchRule CONTROLLERS_DO_NOT_BYPASS_SERVICES = noClasses()
            .that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().resideInAnyPackage("..persistence..", "..integration..", "..messaging..")
            .allowEmptyShould(true)
            .because("controllers only validate and map; workflow belongs to services");

    public static final ArchRule SERVICES_DO_NOT_DEPEND_ON_CONTROLLERS = noClasses()
            .that().resideInAnyPackage("..service..", "..domain..", "..persistence..")
            .should().dependOnClassesThat().resideInAPackage("..controller..")
            .allowEmptyShould(true);

    public static final ArchRule REST_CONTROLLERS_LIVE_IN_CONTROLLER_PACKAGE = classes()
            .that().areAnnotatedWith("org.springframework.web.bind.annotation.RestController")
            .should().resideInAPackage("..controller..")
            .allowEmptyShould(true);

    public static final ArchRule SERVICE_IMPLEMENTATIONS_LIVE_IN_IMPL_PACKAGE = classes()
            .that().areAnnotatedWith("org.springframework.stereotype.Service")
            .should().resideInAPackage("..service.impl..")
            .allowEmptyShould(true)
            .because("services are an interface + impl pair");

    public static final ArchRule EXCEPTION_HANDLERS_LIVE_IN_EXCEPTION_PACKAGE = classes()
            .that().areAnnotatedWith("org.springframework.web.bind.annotation.RestControllerAdvice")
            .should().resideInAPackage("..exception..")
            .allowEmptyShould(true);

    /** Money is long minor units; floating point is banned from production code. */
    public static final ArchRule NO_FLOATING_POINT_FIELDS = noFields()
            .that().areDeclaredInClassesThat().resideInAPackage("com.ssay.paylab..")
            .should().haveRawType(double.class)
            .orShould().haveRawType(float.class)
            .orShould().haveRawType(Double.class)
            .orShould().haveRawType(Float.class)
            .allowEmptyShould(true)
            .because("money is long kuruş in a Money value object, never double/float");

    public static final ArchRule NO_BIG_DECIMAL_FIELDS_IN_DOMAIN = fields()
            .that().areDeclaredInClassesThat().resideInAPackage("..domain..")
            .should().notHaveRawType(java.math.BigDecimal.class)
            .allowEmptyShould(true)
            .because("domain amounts use Money (long minor units)");

    /** Rules every service test class applies. */
    public static List<ArchRule> layering() {
        return List.of(
                DOMAIN_IS_FRAMEWORK_FREE,
                CONTROLLERS_DO_NOT_BYPASS_SERVICES,
                SERVICES_DO_NOT_DEPEND_ON_CONTROLLERS,
                REST_CONTROLLERS_LIVE_IN_CONTROLLER_PACKAGE,
                SERVICE_IMPLEMENTATIONS_LIVE_IN_IMPL_PACKAGE,
                EXCEPTION_HANDLERS_LIVE_IN_EXCEPTION_PACKAGE,
                NO_FLOATING_POINT_FIELDS,
                NO_BIG_DECIMAL_FIELDS_IN_DOMAIN);
    }

    /** A service may use platform libraries but never another service's internals. */
    public static ArchRule serviceIsolation(String ownServiceRoot) {
        if (!SERVICE_ROOTS.contains(ownServiceRoot)) {
            throw new IllegalArgumentException("Unknown service root: " + ownServiceRoot);
        }
        String[] others = SERVICE_ROOTS.stream()
                .filter(s -> !s.equals(ownServiceRoot))
                .map(s -> ROOT + s + "..")
                .toArray(String[]::new);
        return noClasses()
                .that().resideInAPackage(ROOT + ownServiceRoot + "..")
                .should().dependOnClassesThat().resideInAnyPackage(others)
                .allowEmptyShould(true)
                .because("services communicate through REST and versioned events only; others: "
                        + Arrays.toString(others));
    }
}
