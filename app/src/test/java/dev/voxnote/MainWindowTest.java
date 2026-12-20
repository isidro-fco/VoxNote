package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.controller.MainController;
import dev.voxnote.controller.MainController.SidebarMode;
import dev.voxnote.testing.Fx;
import dev.voxnote.view.layout.Breakpoint;
import dev.voxnote.view.layout.BsCol;
import dev.voxnote.view.layout.BsRow;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.Region;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The main window at the six responsive test widths (ROADMAP §10.8, §14). */
class MainWindowTest {

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void sidebarModeAndGridMatchTheBreakpoint(int width) throws Exception {
    Fx.run(() -> {
      Scene scene = load(width);
      Breakpoint bp = Breakpoint.forWidth(width);
      Region sidebar = (Region) scene.lookup(".sidebar");
      Button menu = (Button) scene.lookup("#menuButton");

      SidebarMode expected = MainController.modeFor(bp);
      switch (expected) {
        case FULL -> {
          assertThat(sidebar.getScene()).isNotNull();
          assertThat(sidebar.getWidth()).isEqualTo(240);
          assertThat(menu.isManaged()).isFalse();
        }
        case COMPACT -> {
          assertThat(sidebar.getWidth()).isEqualTo(72);
          assertThat(menu.isManaged()).isFalse();
        }
        case HIDDEN -> {
          assertThat(sidebar).as("sidebar is out of the scene until the menu opens").isNull();
          assertThat(menu.isVisible()).isTrue();
          assertThat(menu.isManaged()).isTrue();
        }
      }

      BsRow hero = (BsRow) scene.lookup("#heroRow");
      Node importCol = scene.lookup("#importCol");
      Node recordCol = scene.lookup("#recordCol");
      assertThat(hero.currentBreakpoint()).isEqualTo(bp);
      boolean sideBySide =
          importCol.getBoundsInParent().getMinY() == recordCol.getBoundsInParent().getMinY();
      assertThat(sideBySide).isEqualTo(bp.isAtLeast(Breakpoint.LG));
      assertThat(importCol.getBoundsInParent().intersects(recordCol.getBoundsInParent())).isFalse();

      BsRow resume = (BsRow) scene.lookup("#resumeRow");
      long visibleCards =
          resume.getChildren().stream().filter(n -> n instanceof BsCol && n.isVisible()).count();
      assertThat(visibleCards).isEqualTo(bp == Breakpoint.XXL ? 4 : 3);
    });
  }

  @Test
  void menuButtonOpensSidebarOverContentOnNarrowWindows() throws Exception {
    Fx.run(() -> {
      Scene scene = load(560);
      Button menu = (Button) scene.lookup("#menuButton");
      Node scrim = scene.lookup(".scrim");

      menu.fire();
      scene.getRoot().layout();
      Region sidebar = (Region) scene.lookup(".sidebar");
      assertThat(sidebar).isNotNull();
      assertThat(sidebar.getParent().getId()).isEqualTo("overlayHost");
      assertThat(scrim.isVisible()).isTrue();

      menu.fire();
      assertThat(scrim.isVisible()).isFalse();
      assertThat(scene.lookup(".sidebar")).isNull();
    });
  }

  @Test
  void stylesheetsLoadInTheRoadmapOrder() throws Exception {
    Fx.run(() -> {
      Scene scene = load(1280);
      assertThat(scene.getStylesheets()).hasSize(5);
      assertThat(scene.getStylesheets().get(0)).contains("bootstrapfx");
      assertThat(scene.getStylesheets().get(1)).endsWith("tokens.css");
      assertThat(scene.getStylesheets().get(2)).endsWith("bootstrap-theme.css");
    });
  }

  @Test
  void anEmptyLibraryShowsTheEmptyStateAndNoTranscriptPanel() throws Exception {
    Fx.run(() -> {
      try {
        Scene scene = VoxNoteApp.createMainScene(DemoData.empty(), 1300, 800);
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        assertThat(scene.lookup("#emptyLabel").isVisible()).isTrue();
        assertThat(scene.lookup("#transcriptRow").isVisible()).isFalse();
        assertThat(((BsRow) scene.lookup("#resumeRow")).getChildren()).isEmpty();
      } catch (java.io.IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
    });
  }

  @Test
  void theTranscriptPanelShowsTheLessonInProgress() throws Exception {
    Fx.run(() -> {
      Scene scene = load(1300);
      assertThat(scene.lookup("#transcriptRow").isVisible()).isTrue();
      assertThat(((javafx.scene.control.Label) scene.lookup("#shownTitle")).getText())
          .isEqualTo("Clase 12 · Normalización");
      assertThat(((javafx.scene.control.Label) scene.lookup("#shownStatus")).getText())
          .isEqualTo("Transcribiendo · 3 párrafos");
      assertThat(((javafx.scene.control.ListView<?>) scene.lookup("#segmentList")).getItems())
          .hasSize(3);
      assertThat(scene.lookup("#cancelButton").isVisible()).isTrue();
      assertThat(scene.lookup("#resumeButton").isVisible()).isFalse();
    });
  }

  private static Scene load(int width) {
    try {
      Scene scene = VoxNoteApp.createMainScene(DemoData.filled(), width, 800);
      scene.getRoot().applyCss();
      scene.getRoot().layout();
      return scene;
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }
}
