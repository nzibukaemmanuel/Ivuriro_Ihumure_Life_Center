package com.clinic.cms;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.security.access.prepost.PreAuthorize;

@AnalyzeClasses(packages = "com.clinic.cms", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule controllers_do_not_touch_repositories =
            noClasses().that().resideInAPackage("..api..")
                    .should().dependOnClassesThat().resideInAPackage("..infrastructure..").allowEmptyShould(true);

    @ArchTest
    static final ArchRule domain_does_not_depend_on_api =
            noClasses().that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat().resideInAPackage("..api..").allowEmptyShould(true);

    private static final DescribedPredicate<JavaMethod> HANDLER = DescribedPredicate.describe(
            "are web request handlers",
            m -> m.getAnnotations().stream().anyMatch(a ->
                    a.getRawType().getPackageName().equals("org.springframework.web.bind.annotation")
                            && a.getRawType().getSimpleName().endsWith("Mapping")));

    /**
     * Deny by default: a new endpoint without an explicit permission check fails the build instead of
     * silently being open to every signed-in user. AuthController is the exception (login, refresh,
     * logout and the caller own profile and password change are not permission-gated).
     */
    @ArchTest
    static final ArchRule every_endpoint_declares_its_required_permission =
            methods().that(HANDLER).and().areDeclaredInClassesThat().doNotHaveSimpleName("AuthController")
                    .should().beAnnotatedWith(PreAuthorize.class).allowEmptyShould(true);
}
