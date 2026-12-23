package com.shop;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.beans.factory.annotation.Autowired;

@AnalyzeClasses(packages = "com.shop", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  @ArchTest
  static final ArchRule domainIsPure = noClasses().that().resideInAPackage("..domain..")
      .should().dependOnClassesThat()
      .resideInAnyPackage("..api..", "..infrastructure..", "org.springframework.web..")
      .allowEmptyShould(true);

  @ArchTest
  static final ArchRule applicationDoesNotDependOnApi = noClasses().that().resideInAPackage("..application..")
      .should().dependOnClassesThat().resideInAPackage("com.shop..api..")
      .allowEmptyShould(true);

  @ArchTest
  static final ArchRule commonDependsOnNoModule = noClasses().that().resideInAPackage("com.shop.common..")
      .should().dependOnClassesThat().resideInAnyPackage("com.shop.tenant..", "com.shop.customer..",
          "com.shop.catalog..", "com.shop.inventory..", "com.shop.cart..", "com.shop.order..",
          "com.shop.payment..", "com.shop.wishlist..", "com.shop.notification..", "com.shop.media..",
          "com.shop.search..", "com.shop.live..", "com.shop.platform..")
      .allowEmptyShould(true);

  /** PlatformDatabase bypasses Row-Level Security, so request code must never reach it. */
  @ArchTest
  static final ArchRule onlyPlatformCodeCrossesTenants = noClasses().that().resideOutsideOfPackage("com.shop.platform..")
      .should().dependOnClassesThat().resideInAPackage("com.shop.platform..");

  @ArchTest
  static final ArchRule noFieldInjection = noFields().should().beAnnotatedWith(Autowired.class)
      .allowEmptyShould(true);

  @ArchTest
  static final ArchRule noSynchronizedMethods = noMethods().should().haveModifier(JavaModifier.SYNCHRONIZED)
      .allowEmptyShould(true);
}
