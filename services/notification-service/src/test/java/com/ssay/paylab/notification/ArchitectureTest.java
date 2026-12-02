package com.ssay.paylab.notification;

import com.ssay.paylab.archrules.PaylabArchitectureRules;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.stream.Stream;

/** Layering and isolation rules from paylab-arch-rules, applied to this service's production code. */
class ArchitectureTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.ssay.paylab.notification");

    @TestFactory
    Stream<DynamicTest> layeringRules() {
        return PaylabArchitectureRules.layering().stream()
                .map(rule -> DynamicTest.dynamicTest(rule.getDescription(), () -> rule.check(CLASSES)));
    }

    @Test
    void doesNotDependOnOtherServices() {
        ArchRule rule = PaylabArchitectureRules.serviceIsolation("notification");
        rule.check(CLASSES);
    }
}
