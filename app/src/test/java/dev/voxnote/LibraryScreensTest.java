package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.controller.Navigator;
import dev.voxnote.testing.Fx;
import java.io.IOException;
import java.io.UncheckedIOException;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Buscar, Marcadores and Primer arranque (ROADMAP §9.1, §9.7, §10.5). */
class LibraryScreensTest {

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  record Open(AppContext ctx, Scene scene) {
    Node find(String selector) {
      return scene.lookup(selector);
    }

    String text(String selector) {
      return ((Label) find(selector)).getText();
    }

    boolean shown(String selector) {
      Node n = find(selector);
      return n != null && n.isVisible() && n.isManaged();
    }

    void layout() {
      scene.getRoot().applyCss();
      scene.getRoot().layout();
    }

    int count(String selector) {
      return scene.getRoot().lookupAll(selector).size();
    }
  }

  static Open open(AppContext ctx, int width) {
    try {
      Open o = new Open(ctx, VoxNoteApp.createMainScene(ctx, width, 800));
      o.layout();
      return o;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Test
  void searchFindsEveryClassAndOpensTheMinute() throws Exception {
    Fx.run(() -> {
      Open o = open(DemoData.filled(), 1300);
      o.ctx().navigator().openSearch("");
      o.layout();
      assertThat(o.shown("#emptyBox")).isTrue();
      assertThat(o.text("#emptyTitle")).isEqualTo("¿Qué quieres encontrar?");

      o.ctx().navigator().openSearch("FORMA normal");
      o.layout();
      assertThat(o.shown("#emptyBox")).isFalse();
      assertThat(o.count(".search-group")).isGreaterThanOrEqualTo(1);
      assertThat(o.text("#countLabel")).matches("\\d+ resultados? en \\d+ clases?");
      assertThat(o.count(".search-mark")).isGreaterThan(0);

      Button first =
          (Button) o.scene().getRoot().lookupAll(".search-hit .time-link").iterator().next();
      first.fire();
      assertThat(o.ctx().navigator().getCurrent()).isEqualTo(Navigator.Screen.LESSON);

      o.ctx().navigator().openSearch("zzzqqq");
      o.layout();
      assertThat(o.text("#emptyTitle")).isEqualTo("Sin resultados para «zzzqqq»");
    });
  }

  @Test
  void searchAlsoFindsTranslatedParagraphs() throws Exception {
    Fx.run(() -> {
      AppContext ctx = DemoData.filled();
      DemoData.englishLesson(ctx);
      Open o = open(ctx, 1300);
      o.ctx().navigator().openSearch("Ciudad de Mexico");
      o.layout();
      assertThat(o.count(".search-group")).isEqualTo(1);
      assertThat(o.count(".search-hit")).isEqualTo(1);
      Label tag = (Label) o.scene().getRoot().lookup(".search-hit .note-tag");
      assertThat(tag.getText()).isEqualTo("Traducción");

      Button time = (Button) o.scene().getRoot().lookup(".search-hit .time-link");
      assertThat(time.getText()).isEqualTo("00:15");
      time.fire();
      assertThat(o.ctx().navigator().getCurrent()).isEqualTo(Navigator.Screen.LESSON);
    });
  }

  @Test
  void ctrlShiftFOpensTheSearch() throws Exception {
    Fx.run(() -> {
      Open o = open(DemoData.filled(), 1300);
      javafx.event.Event.fireEvent(
          o.scene().getRoot(),
          new javafx.scene.input.KeyEvent(
              javafx.scene.input.KeyEvent.KEY_PRESSED,
              "",
              "",
              KeyCode.F,
              true,
              true,
              false,
              false));
      assertThat(o.ctx().navigator().getCurrent()).isEqualTo(Navigator.Screen.SEARCH);
      o.layout();
      assertThat(o.find("#queryField")).isInstanceOf(TextField.class);
    });
  }

  @Test
  void bookmarksAreGroupedAndFilteredForTheExam() throws Exception {
    Fx.run(() -> {
      Open o = open(DemoData.filled(), 1300);
      o.ctx().navigator().openBookmarks();
      o.layout();
      int all = o.count(".bookmark-text");
      assertThat(all).isGreaterThan(0);
      assertThat(o.text("#summaryLabel")).contains("para el examen");
      ((ToggleButton) o.find("#filterExam")).fire();
      o.layout();
      assertThat(o.count(".bookmark-text")).isBetween(1, all);
      assertThat(o.count(".exam-tag")).isEqualTo(o.count(".bookmark-text"));
      // The chips never end up both off.
      ((ToggleButton) o.find("#filterExam")).fire();
      assertThat(((ToggleButton) o.find("#filterExam")).isSelected()).isTrue();

      Button minute = (Button) o.scene().getRoot().lookupAll(".time-link").iterator().next();
      minute.fire();
      assertThat(o.ctx().navigator().getCurrent()).isEqualTo(Navigator.Screen.LESSON);
    });
  }

  @Test
  void bookmarksWithoutAnyShowHowToMakeThem() throws Exception {
    Fx.run(() -> {
      Open o = open(DemoData.empty(), 1300);
      o.ctx().navigator().openBookmarks();
      o.layout();
      assertThat(o.text("#emptyTitle")).isEqualTo("Todavía no tienes marcadores");
    });
  }

  @Test
  void firstLaunchWalksFourStepsAndCreatesTheSubject() throws Exception {
    Fx.run(() -> {
      AppContext ctx = DemoData.empty();
      assertThat(ctx.onboardingNeeded()).isTrue();
      Open o = open(ctx, 1100);
      ctx.navigator().openOnboarding();
      o.layout();
      assertThat(o.text("#stepLabel")).isEqualTo("PASO 1 DE 4");
      Button next = (Button) o.find("#nextButton");
      assertThat(next.getText()).isEqualTo("Comenzar");
      assertThat(o.find("#backButton").isVisible()).isFalse();
      next.fire();
      assertThat(o.find("#stepDevices").isVisible()).isTrue();
      next.fire();
      assertThat(o.find("#stepModels").isVisible()).isTrue();
      assertThat(((Button) o.find("#downloadButton")).getText()).startsWith("Descargar (");
      ((Button) o.find("#backButton")).fire();
      assertThat(o.text("#stepLabel")).isEqualTo("PASO 2 DE 4");
      next.fire();
      next.fire();
      assertThat(next.getText()).isEqualTo("Empezar a usar VoxNote");
      ((TextField) o.find("#subjectField")).setText("Física");
      next.fire();
      assertThat(ctx.navigator().getCurrent()).isEqualTo(Navigator.Screen.HOME);
      assertThat(ctx.subjects().list()).extracting(s -> s.name()).contains("Física");
      assertThat(ctx.onboardingNeeded()).isFalse();
    });
  }

  @Test
  void aSubjectListsItsClassesWithFilters() throws Exception {
    Fx.run(() -> {
      Open o = open(DemoData.filled(), 1300);
      javafx.scene.Node row =
          o.scene().getRoot().lookupAll(".subject-item").stream()
              .filter(n -> n.getAccessibleText().startsWith("Bases de datos"))
              .findFirst()
              .orElseThrow();
      javafx.event.Event.fireEvent(
          row,
          new javafx.scene.input.MouseEvent(
              javafx.scene.input.MouseEvent.MOUSE_CLICKED,
              0,
              0,
              0,
              0,
              javafx.scene.input.MouseButton.PRIMARY,
              1,
              false,
              false,
              false,
              false,
              true,
              false,
              false,
              true,
              false,
              false,
              null));
      o.layout();
      assertThat(o.ctx().navigator().getCurrent()).isEqualTo(Navigator.Screen.SUBJECT);
      assertThat(o.text("#subjectTitle")).isEqualTo("Bases de datos");
      int all = o.count(".resume-card");
      assertThat(all).isGreaterThan(0);
      assertThat(
              o.scene().getRoot().lookupAll(".subject-item").stream()
                  .filter(n -> n.getPseudoClassStates().toString().contains("selected"))
                  .map(javafx.scene.Node::getAccessibleText))
          .singleElement()
          .satisfies(t -> assertThat(t).startsWith("Bases de datos"));
      ((ToggleButton) o.find("#filterReady")).fire();
      o.layout();
      int ready = o.count(".resume-card");
      ((ToggleButton) o.find("#filterBusy")).fire();
      o.layout();
      assertThat(o.count(".resume-card") + ready).isEqualTo(all);
    });
  }

  @Test
  void settingsShowTheDataFolderShortcutsAndLicenses() throws Exception {
    Open o =
        Fx.call(() -> {
          Open open = open(DemoData.filled(), 1300);
          open.ctx().navigator().open(Navigator.Screen.SETTINGS);
          open.layout();
          return open;
        });
    dev.voxnote.testing.Wait.until(
        java.time.Duration.ofSeconds(10),
        () -> {
          try {
            return !Fx.call(() -> o.text("#dataUsage")).startsWith("Calculando");
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
        });
    Fx.run(() -> {
      assertThat(o.text("#dataFolder"))
          .isEqualTo(o.ctx().paths().root().toAbsolutePath().toString());
      assertThat(o.text("#dataUsage")).startsWith("Modelos: ").contains("audio de tus clases");
      assertThat(o.count(".shortcut-row")).isEqualTo(10);
      assertThat(o.text("#aboutTitle")).startsWith("VoxNote ");
      assertThat(o.scene().getRoot().lookupAll("#licenseList .tier-details"))
          .extracting(n -> ((Label) n).getText())
          .contains("whisper.cpp · MIT", "Apache PDFBox · Apache-2.0");
    });
  }
}
