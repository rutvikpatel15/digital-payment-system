package com.rutvik.payment.local;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.library.dependencies.SliceAssignment;
import com.tngtech.archunit.library.dependencies.SliceIdentifier;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Repository;
import org.springframework.web.bind.annotation.RestController;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.*;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

class ArchitectureTest {
    private static final JavaClasses APP = new ClassFileImporter()
            .importUrl(LocalApplication.class.getProtectionDomain().getCodeSource().getLocation());

    @Test void controllersDelegateStorage() {
        noClasses().that().areAnnotatedWith(RestController.class)
                .should().dependOnClassesThat().resideInAnyPackage("java.sql..","org.springframework.jdbc..","jakarta.persistence..")
                .orShould().dependOnClassesThat().areAnnotatedWith(Repository.class)
                .check(APP);
    }

    @Test void domainAndRetryPolicyRemainPure() {
        classes().that().resideInAPackage("..local.domain..")
                .should().onlyDependOnClassesThat().resideInAnyPackage("java..","..local.domain..").check(APP);
        noClasses().that().haveSimpleNameStartingWith("MoneyPolicy")
                .or().haveSimpleNameStartingWith("WebhookRetryPolicy")
                .should().dependOnClassesThat().resideInAnyPackage("org.springframework..","java.net..","java.sql..")
                .orShould().dependOnClassesThat().areAnnotatedWith(RestController.class).check(APP);
    }

    @Test void paymentProcessingUsesRepositoryWithoutWebDependencies() {
        noClasses().that().haveSimpleName("PaymentProcessing")
                .should().dependOnClassesThat().resideInAnyPackage("org.springframework..","java.sql..","..webhook..")
                .orShould().dependOnClassesThat().haveSimpleNameStartingWith("WalletController").check(APP);
    }

    @Test void onlyPaymentProcessingInvokesLedgerTransferPosting() {
        noClasses().that().doNotHaveSimpleName("PaymentProcessing")
                .should().callMethod(PaymentRepository.class,"post",java.util.UUID.class,String.class,
                        java.util.UUID.class,java.util.UUID.class,java.math.BigDecimal.class)
                .because("capture, reversal and direct transfer must share the posting path").check(APP);
    }

    @Test void internalSettlementAndWebhookDispatchStaySeparate() {
        noClasses().that().resideInAPackage("..local.webhook..")
                .should().dependOnClassesThat().haveSimpleName("WalletService")
                .orShould().dependOnClassesThat().haveSimpleName("LocalEvents").check(APP);
        noClasses().that().haveSimpleName("LocalEvents")
                .should().dependOnClassesThat().resideInAnyPackage("..webhook..","java.net.http..").check(APP);
    }

    @Test void packageGraphIncludingLocalRootIsAcyclic() {
        slices().assignedFrom(new SliceAssignment() {
            @Override public String getDescription() { return "local application packages"; }
            @Override public SliceIdentifier getIdentifierOf(JavaClass type) {
                return SliceIdentifier.of(type.getPackageName());
            }
        }).should().beFreeOfCycles().check(APP);
    }
}
