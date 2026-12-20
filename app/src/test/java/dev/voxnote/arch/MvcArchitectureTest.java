package dev.voxnote.arch;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** MVC boundaries from ROADMAP §5.1, checked on every build (§14). */
@AnalyzeClasses(packages = "dev.voxnote", importOptions = ImportOption.DoNotIncludeTests.class)
class MvcArchitectureTest {

  @ArchTest
  static final ArchRule modelDoesNotKnowViewOrController =
      noClasses()
          .that()
          .resideInAPackage("dev.voxnote.model..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("dev.voxnote.view..", "dev.voxnote.controller..")
          .allowEmptyShould(true);

  /**
   * The model never touches the scene graph. {@code javafx.scene.media} is not part of it (a
   * MediaPlayer is not a node), so it is allowed, but only in {@code model.media}.
   */
  @ArchTest
  static final ArchRule modelDoesNotTouchSceneGraph =
      noClasses()
          .that()
          .resideInAPackage("dev.voxnote.model..")
          .should()
          .dependOnClassesThat(
              resideInAnyPackage(
                      "javafx.scene..", "javafx.stage..", "javafx.fxml..", "javafx.css..")
                  .and(not(resideInAPackage("javafx.scene.media"))))
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule onlyModelMediaPlaysAudio =
      noClasses()
          .that()
          .resideOutsideOfPackage("dev.voxnote.model.media")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("javafx.scene.media");

  /** CLAUDE.md: no network at runtime except in the model manager. */
  @ArchTest
  static final ArchRule onlyTheModelManagerUsesTheNetwork =
      noClasses()
          .that()
          .resideOutsideOfPackage("dev.voxnote.model.catalog")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("java.net.http..", "javax.net..")
          .orShould()
          .callMethod(java.net.URL.class, "openConnection")
          .orShould()
          .callMethod(java.net.URL.class, "openStream")
          .orShould()
          .dependOnClassesThat()
          .haveFullyQualifiedName("java.net.Socket");

  @ArchTest
  static final ArchRule viewOnlyBindsToState =
      noClasses()
          .that()
          .resideInAPackage("dev.voxnote.view..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "dev.voxnote.controller..",
              "dev.voxnote.model.repository..",
              "dev.voxnote.model.service..",
              "dev.voxnote.model.engine..",
              "dev.voxnote.model.media..",
              "dev.voxnote.model.jobs..",
              "dev.voxnote.model.export..");

  @ArchTest
  static final ArchRule controllersDoNoSqlNorProcesses =
      noClasses()
          .that()
          .resideInAPackage("dev.voxnote.controller..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("java.sql..", "dev.voxnote.model.repository..")
          .orShould()
          .dependOnClassesThat()
          .haveFullyQualifiedName("java.lang.ProcessBuilder");

  @ArchTest
  static final ArchRule viewsDoNoSqlNorProcesses =
      noClasses()
          .that()
          .resideInAPackage("dev.voxnote.view..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("java.sql..")
          .orShould()
          .dependOnClassesThat()
          .haveFullyQualifiedName("java.lang.ProcessBuilder");
}
