package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.controller.Navigator;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.state.LessonState;
import dev.voxnote.model.state.StudyTab;
import dev.voxnote.testing.Fx;
import dev.voxnote.view.control.Toast;
import dev.voxnote.view.control.TranscriptListView;
import dev.voxnote.view.control.WaveformView;
import dev.voxnote.view.layout.Breakpoint;
import java.io.IOException;
import java.io.UncheckedIOException;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Clase transcrita at the six test widths and its §9.5 / §9.8 behaviour. */
class LessonScreenTest {

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  /** A demo app showing the ready lesson. */
  record Open(AppContext ctx, Scene scene, LessonState state) {
    Node find(String selector) {
      return scene.lookup(selector);
    }

    Navigator.Screen navigatorScreen() {
      return ctx.navigator().getCurrent();
    }

    void layout() {
      scene.getRoot().applyCss();
      scene.getRoot().layout();
    }

    void type(String ch) {
      Event.fireEvent(
          scene.getRoot(),
          new KeyEvent(KeyEvent.KEY_TYPED, ch, "", KeyCode.UNDEFINED, false, false, false, false));
    }

    void press(KeyCode code, boolean ctrl) {
      Event.fireEvent(
          scene.getRoot(),
          new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, ctrl, false, false));
    }
  }

  static Open open(int width) {
    AppContext ctx = DemoData.filled();
    try {
      Scene scene = VoxNoteApp.createMainScene(ctx, width, 800);
      ctx.navigator().openLesson(DemoData.readyLesson(ctx));
      Open o = new Open(ctx, scene, ctx.lessonState());
      o.layout();
      o.layout();
      return o;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void layoutFollowsTheBreakpoint(int width) throws Exception {
    Fx.run(() -> {
      Open o = open(width);
      Breakpoint bp = Breakpoint.forWidth(width);
      Node transcriptCol = o.find("#transcriptCol");
      Node studyCol = o.find("#studyCol");
      Node tabs = o.find("#mobileTabBar");
      Node shortcuts = o.find("#shortcutsLabel");

      assertThat(o.find("#titleLabel")).isNotNull();
      assertThat(((Label) o.find("#titleLabel")).getText()).isEqualTo("Límites y continuidad");
      assertThat(shortcuts.isVisible()).isEqualTo(bp.isAtLeast(Breakpoint.LG));
      assertThat(o.find("#rateButton").isVisible()).isEqualTo(bp.isAtLeast(Breakpoint.MD));
      assertThat(o.find("#moreButton").isVisible()).isEqualTo(!bp.isAtLeast(Breakpoint.MD));

      if (bp.isAtLeast(Breakpoint.LG)) {
        assertThat(tabs.isVisible()).isFalse();
        assertThat(studyCol.getBoundsInParent().getMinY())
            .isEqualTo(transcriptCol.getBoundsInParent().getMinY());
        double ratio =
            transcriptCol.getBoundsInParent().getWidth() / studyCol.getBoundsInParent().getWidth();
        assertThat(ratio)
            .isCloseTo(bp == Breakpoint.XXL ? 3.0 : 2.0, org.assertj.core.data.Offset.offset(0.25));
      } else if (bp == Breakpoint.MD) {
        assertThat(tabs.isVisible()).isFalse();
        assertThat(studyCol.getBoundsInParent().getMinY())
            .isGreaterThan(transcriptCol.getBoundsInParent().getMaxY() - 1);
        assertThat(o.find("#collapseButton").isVisible()).isTrue();
      } else {
        assertThat(tabs.isVisible()).isTrue();
        assertThat(transcriptCol.isVisible()).isTrue();
        assertThat(studyCol.isVisible()).isFalse();
        ((ToggleButton) o.find("#mobileNotes")).fire();
        o.layout();
        assertThat(transcriptCol.isVisible()).isFalse();
        assertThat(studyCol.isVisible()).isTrue();
        assertThat(o.state().tabProperty().get()).isEqualTo(StudyTab.NOTES);
      }
      if (transcriptCol.isVisible() && studyCol.isVisible()) {
        assertThat(transcriptCol.getBoundsInParent().intersects(studyCol.getBoundsInParent()))
            .isFalse();
      }
    });
  }

  @Test
  void opensAtTheLastPositionWithTheActiveParagraph() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      assertThat(o.state().getPositionMs()).isEqualTo(47_000);
      long active = o.state().activeSegmentIdProperty().get();
      assertThat(o.state().segment(active).orElseThrow().idx()).isEqualTo(2);
      assertThat(((Label) o.find("#positionLabel")).getText()).isEqualTo("00:47");
      assertThat(((Label) o.find("#durationLabel")).getText()).isEqualTo("52:00");
      assertThat(((WaveformView) o.find("#waveform")).peaksProperty().get().isEmpty()).isFalse();
      assertThat(o.find(".transcript-cell:active")).isNotNull();
      assertThat(o.navigatorScreen()).isEqualTo(Navigator.Screen.LESSON);
      assertThat(o.find(".nav-item:selected")).as("no sidebar item while in a lesson").isNull();
    });
  }

  @Test
  void shortcutsPlayJumpMarkAndChangeSpeed() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      o.press(KeyCode.SPACE, false);
      assertThat(o.state().playingProperty().get()).isTrue();
      o.press(KeyCode.SPACE, false);
      assertThat(o.state().playingProperty().get()).isFalse();

      o.press(KeyCode.LEFT, false);
      assertThat(o.state().getPositionMs()).isEqualTo(37_000);
      o.press(KeyCode.RIGHT, false);
      o.press(KeyCode.RIGHT, false);
      assertThat(o.state().getPositionMs()).isEqualTo(57_000);

      Segment active = o.state().activeSegment().orElseThrow();
      o.type("m"); // paragraph 2 is already an exam mark: M removes it
      assertThat(o.state().bookmarkOf(active.id())).isEmpty();
      o.type("e");
      assertThat(o.state().isExam(active.id())).isTrue();
      assertThat(((Toast) o.find(".toast")).getMessage()).contains("examen");

      o.type("]");
      o.type("]");
      assertThat(o.state().rateProperty().get()).isEqualTo(1.5);
      o.type("[");
      assertThat(o.state().rateProperty().get()).isEqualTo(1.25);
    });
  }

  @Test
  void nStartsANoteAtTheCurrentMinute() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      o.state().setTab(StudyTab.SUMMARY);
      o.type("n");
      TextArea field = (TextArea) o.find("#noteField");
      assertThat(o.state().tabProperty().get()).isEqualTo(StudyTab.NOTES);
      assertThat(((Label) o.find("#newNoteLabel")).getText()).isEqualTo("Nueva nota en 00:47");
      field.setText("Repasar límites laterales");
      ((javafx.scene.control.Button) o.find("#saveNoteButton")).fire();
      assertThat(o.state().notes()).extracting(n -> n.text()).contains("Repasar límites laterales");
      assertThat(o.state().notes().stream().filter(n -> n.atMs() == 47_000)).hasSize(1);
      assertThat(((ToggleButton) o.find("#tabNotes")).getText()).isEqualTo("Notas (3)");
      // While typing, letters are text, not shortcuts.
      field.requestFocus();
      int marks = o.state().bookmarks().size();
      o.type("m");
      assertThat(o.state().bookmarks()).hasSize(marks);
    });
  }

  @Test
  void searchFiltersParagraphsWithoutAccents() throws Exception {
    Open o = Fx.call(() -> open(1300));
    Fx.run(() -> {
      o.press(KeyCode.F, true);
      assertThat(o.scene().getFocusOwner()).isSameAs(o.find("#searchField"));
      ((TextField) o.find("#searchField")).setText("limite");
    });
    Thread.sleep(600); // the controller waits 200 ms for typing to stop
    Fx.run(() -> {
      assertThat(((TranscriptListView) o.find("#transcript")).getItems())
          .extracting(Segment::idx)
          .containsExactly(0, 2, 3, 4);
      assertThat(((Label) o.find("#matchLabel")).getText()).isEqualTo("4 resultados");
      o.press(KeyCode.ESCAPE, false);
    });
    Thread.sleep(600);
    Fx.run(() -> assertThat(((TranscriptListView) o.find("#transcript")).getItems()).hasSize(8));
  }

  @Test
  void clickingAParagraphJumpsThereAndLeavingSavesThePosition() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      TranscriptListView list = (TranscriptListView) o.find("#transcript");
      Segment fourth = list.getItems().get(4);
      Node cell =
          list.lookupAll(".transcript-cell").stream()
              .filter(c -> ((javafx.scene.control.ListCell<?>) c).getItem() == fourth)
              .findFirst()
              .orElseThrow();
      Event.fireEvent(
          cell,
          new javafx.scene.input.MouseEvent(
              javafx.scene.input.MouseEvent.MOUSE_CLICKED,
              5,
              5,
              5,
              5,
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
              true,
              null));
      assertThat(o.state().getPositionMs()).isEqualTo(fourth.startMs());
      assertThat(o.state().activeSegmentIdProperty().get()).isEqualTo(fourth.id());

      o.ctx().navigator().goHome();
      o.layout();
      long lesson = DemoData.readyLesson(o.ctx());
      assertThat(o.ctx().lessons().findById(lesson).orElseThrow().lastPositionMs())
          .isEqualTo(fourth.startMs());
      assertThat(o.find("#heroRow")).isNotNull();
    });
  }

  @Test
  void bookmarksShowInTheSummaryTabAndTheExamTag() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      assertThat(o.state().bookmarks())
          .extracting(b -> b.tag())
          .containsExactly(BookmarkTag.EXAM, BookmarkTag.MARK);
      assertThat(o.find(".transcript-cell:exam")).isNotNull();
      ((ToggleButton) o.find("#tabSummary")).fire();
      o.layout();
      assertThat(o.find("#summaryPane").isVisible()).isTrue();
      assertThat(o.find("#notesPane").isVisible()).isFalse();
    });
  }

  @Test
  void sidebarCountsLessonsPerSubject() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      assertThat(o.scene().getRoot().lookupAll(".subject-count"))
          .extracting(n -> ((Label) n).getText())
          .containsOnly("1");
    });
  }

  @Test
  void theClassCanBeRenamedEditedAndDeletedFromItsScreen() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      assertThat(o.find("#lessonMenu").isVisible()).isTrue();
      long id = o.state().getLessonId();

      dev.voxnote.controller.LessonControllerAccess.rename(o.ctx().navigator(), "Límites (repaso)");
      o.layout();
      assertThat(((Label) o.find("#titleLabel")).getText()).isEqualTo("Límites (repaso)");
      assertThat(o.ctx().home().recent())
          .anySatisfy(c -> {
            assertThat(c.id()).isEqualTo(id);
            assertThat(c.title()).isEqualTo("Límites (repaso)");
          });

      int before = o.state().segments().size();
      Segment first = o.state().segments().getFirst();
      dev.voxnote.controller.LessonControllerAccess.addBelow(
          o.ctx().navigator(), first, "Párrafo que faltó.");
      o.layout();
      assertThat(o.state().segments()).hasSize(before + 1);
      assertThat(o.state().segments().get(1).text()).isEqualTo("Párrafo que faltó.");
      TranscriptListView list = (TranscriptListView) o.find("#transcript");
      assertThat(list.getItems()).hasSize(before + 1);
      assertThat(o.scene().getRoot().lookupAll(".segment-more-button")).isNotEmpty();

      dev.voxnote.controller.LessonControllerAccess.delete(o.ctx().navigator());
      assertThat(o.navigatorScreen()).isEqualTo(Navigator.Screen.HOME);
      assertThat(o.ctx().home().recent()).noneMatch(c -> c.id() == id);
    });
  }
}
