package dev.voxnote.arch;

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

  @ArchTest
  static final ArchRule modelDoesNotTouchSceneGraph =
      noClasses()
          .that()
          .resideInAPackage("dev.voxnote.model..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("javafx.scene..", "javafx.stage..", "javafx.fxml..", "javafx.css..")
          .allowEmptyShould(true);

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
