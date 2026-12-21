package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.controller.Navigator;
import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.state.StudyState;
import dev.voxnote.model.state.StudyTab;
import dev.voxnote.testing.Fx;
import dev.voxnote.view.control.SummaryView;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The Resumen and Repaso tabs of the lesson screen (ROADMAP §9.3, §10.5). */
class StudyScreenTest {

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  private static String text(LessonScreenTest.Open o, String id) {
    return ((Label) o.find(id)).getText();
  }

  private static boolean shown(LessonScreenTest.Open o, String id) {
    Node n = o.find(id);
    return n.isVisible() && n.isManaged();
  }

  @Test
  void summaryShowsPointsTermsAndHomeworkAndJumpsToTheirMinute() throws Exception {
    Fx.run(() -> {
      LessonScreenTest.Open o = LessonScreenTest.open(1300);
      ((ToggleButton) o.find("#tabSummary")).fire();
      o.layout();
      assertThat(o.state().tabProperty().get()).isEqualTo(StudyTab.SUMMARY);
      assertThat(shown(o, "#summaryStatus")).isFalse();
      SummaryView view = (SummaryView) o.find("#summaryView");
      assertThat(view.getChildren()).hasSize(3); // points, terms, homework
      assertThat(view.lookupAll(".summary-row")).hasSize(5 + 2 + 1);
      assertThat(view.lookupAll(".summary-text"))
          .extracting(n -> ((Label) n).getText())
          .contains(
              "3. El límite existe solo si los límites laterales coinciden.", "Límite lateral");

      Button minute =
          view.lookupAll(".time-link").stream()
              .map(Button.class::cast)
              .filter(b -> b.getText().equals("02:27"))
              .findFirst()
              .orElseThrow();
      minute.fire();
      assertThat(o.state().getPositionMs()).isEqualTo(147_000);
    });
  }

  @Test
  void reviewGoesCardByCardAndCountsTheAnswers() throws Exception {
    LessonScreenTest.Open o = Fx.call(() -> LessonScreenTest.open(1300));
    Fx.run(() -> {
      ((Button) o.find("#reviewButton")).fire();
      o.layout();
      assertThat(o.state().tabProperty().get()).isEqualTo(StudyTab.REVIEW);
      assertThat(shown(o, "#reviewCard")).isTrue();
      assertThat(text(o, "#reviewCounter")).isEqualTo("PREGUNTA 1 DE 3");
      assertThat(text(o, "#reviewQuestion")).startsWith("¿Qué condición");
      assertThat(shown(o, "#reviewAnswer")).isFalse();
      assertThat(shown(o, "#reviewKnown")).isFalse();

      ((Button) o.find("#reviewMinute")).fire();
      assertThat(o.state().getPositionMs()).isEqualTo(42_000);

      ((Button) o.find("#reviewReveal")).fire();
      assertThat(shown(o, "#reviewAnswer")).isTrue();
      assertThat(text(o, "#reviewAnswer")).startsWith("Tienen que coincidir");
      ((Button) o.find("#reviewKnown")).fire();

      assertThat(text(o, "#reviewCounter")).isEqualTo("PREGUNTA 2 DE 3");
      assertThat(shown(o, "#reviewAnswer")).isFalse();
      ((Button) o.find("#reviewReveal")).fire();
      ((Button) o.find("#reviewAgain")).fire();
      ((Button) o.find("#reviewReveal")).fire();
      ((Button) o.find("#reviewKnown")).fire();

      assertThat(shown(o, "#reviewResult")).isTrue();
      assertThat(text(o, "#reviewScore")).isEqualTo("Sabías 2 de 3");
      assertThat(text(o, "#reviewScoreText")).isEqualTo("Te queda 1 pregunta por repasar.");

      ((Button) o.find("#reviewRetryMissed")).fire();
      assertThat(text(o, "#reviewCounter")).isEqualTo("PREGUNTA 1 DE 1");
      assertThat(text(o, "#reviewQuestion")).startsWith("¿Cuándo es continua");
    });
    var cards = o.ctx().study().findQuiz(DemoData.readyLesson(o.ctx()));
    assertThat(cards).extracting(QuizItem::timesKnown).containsExactly(1, 0, 1);
    assertThat(cards).extracting(QuizItem::timesAgain).containsExactly(0, 1, 0);
  }

  @Test
  void onPhonesRepasarClaseOpensTheReviewTab() throws Exception {
    Fx.run(() -> {
      LessonScreenTest.Open o = LessonScreenTest.open(560);
      ((Button) o.find("#reviewButton")).fire();
      o.layout();
      assertThat(((ToggleButton) o.find("#mobileReview")).isSelected()).isTrue();
      assertThat(o.find("#studyCol").isVisible()).isTrue();
      assertThat(o.find("#transcriptCol").isVisible()).isFalse();
      assertThat(shown(o, "#reviewCard")).isTrue();
    });
  }

  @Test
  void withoutTheModelTheSummaryTabSendsToSettings() throws Exception {
    Fx.run(() -> {
      LessonScreenTest.Open o = LessonScreenTest.open(1300);
      long other =
          o.ctx().lessons().findRecent(10).stream()
              .filter(l -> l.title().equals("Tiro parabólico"))
              .findFirst()
              .orElseThrow()
              .id();
      o.ctx().navigator().openLesson(other);
      ((ToggleButton) o.find("#tabSummary")).fire();
      o.layout();
      assertThat(o.ctx().studyState().statusProperty().get())
          .isEqualTo(StudyState.Status.UNAVAILABLE);
      assertThat(shown(o, "#summaryStatus")).isTrue();
      assertThat(shown(o, "#summaryScroll")).isFalse();
      Button action = (Button) o.find("#summaryAction");
      assertThat(action.getText()).isEqualTo("Ir a Configuración");

      ((ToggleButton) o.find("#tabReview")).fire();
      assertThat(shown(o, "#reviewStart")).isFalse();
      assertThat(text(o, "#reviewIntroText")).contains("Configuración");

      action.fire();
      assertThat(o.navigatorScreen()).isEqualTo(Navigator.Screen.SETTINGS);
    });
  }

  @Test
  void progressAndFailureAreShownInTheSummaryTab() throws Exception {
    Fx.run(() -> {
      LessonScreenTest.Open o = LessonScreenTest.open(1300);
      long id = DemoData.readyLesson(o.ctx());
      StudyState study = o.ctx().studyState();
      ((ToggleButton) o.find("#tabSummary")).fire();

      study.onStudyProgress(id, 0.5, "Leyendo la clase (2 de 4)…");
      assertThat(text(o, "#summaryStatusTitle")).isEqualTo("Generando resumen…");
      assertThat(text(o, "#summaryStatusText")).isEqualTo("Leyendo la clase (2 de 4)…");
      assertThat(shown(o, "#summaryCancel")).isTrue();
      assertThat(shown(o, "#summaryAction")).isFalse();
      assertThat(shown(o, "#summaryScroll")).isTrue(); // the old summary stays readable

      study.onStudyProgress(id + 999, 0.9, "otra clase"); // ignored
      assertThat(text(o, "#summaryStatusText")).isEqualTo("Leyendo la clase (2 de 4)…");

      // It shows it is working: what the model does, the elapsed time and its last words.
      study.onStudyActivity(
          id, "Escribiendo · 120 palabras · 38 por minuto", "…la forma normal quita dependencias");
      assertThat(shown(o, "#summaryActivity")).isTrue();
      assertThat(text(o, "#summaryActivity"))
          .matches("Escribiendo · 120 palabras · 38 por minuto · 0:0\\d");
      assertThat(text(o, "#summaryPreview")).isEqualTo("«…la forma normal quita dependencias»");
      study.onStudyActivity(id + 999, "otra", "otra"); // ignored
      assertThat(text(o, "#summaryPreview")).isEqualTo("«…la forma normal quita dependencias»");

      study.onStudyFailed(id, "No se pudo generar el resumen.");
      assertThat(text(o, "#summaryStatusTitle")).isEqualTo("No se pudo actualizar el resumen");
      assertThat(shown(o, "#summaryActivity")).isFalse();
      assertThat(shown(o, "#summaryPreview")).isFalse();
      assertThat(((Button) o.find("#summaryAction")).getText()).isEqualTo("Reintentar");
      assertThat(shown(o, "#summaryAction")).isTrue();
    });
  }

  @Test
  void theExamNoticeInHomeOpensTheReview() throws Exception {
    Fx.run(() -> {
      AppContext ctx = DemoData.filled();
      javafx.scene.Scene scene;
      try {
        scene = VoxNoteApp.createMainScene(ctx, 1300, 800);
      } catch (java.io.IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
      scene.getRoot().applyCss();
      scene.getRoot().layout();
      Node notice = scene.lookup("#examNotice");
      assertThat(notice.isVisible()).isTrue();
      assertThat(((Label) scene.lookup("#examText")).getText())
          .isEqualTo("Marcaste 1 párrafo en «Límites y continuidad» (Cálculo diferencial).");

      ((Button) scene.lookup("#examButton")).fire();
      assertThat(ctx.navigator().getCurrent()).isEqualTo(Navigator.Screen.LESSON);
      assertThat(ctx.lessonState().tabProperty().get()).isEqualTo(StudyTab.REVIEW);
      assertThat(ctx.studyState().reviewingProperty().get()).isTrue();

      // Removing the mark in the lesson hides the notice when going back home.
      long id = DemoData.readyLesson(ctx);
      ctx.bookmarks().findByLesson(id).stream()
          .filter(b -> b.tag() == dev.voxnote.model.domain.BookmarkTag.EXAM)
          .forEach(b -> ctx.bookmarks().delete(b.id()));
      ctx.navigator().goHome();
      assertThat(notice.isVisible()).isFalse();
    });
  }

  @Test
  void examMessageCountsMarksAndOtherLessons() {
    var a = new dev.voxnote.model.state.ExamReminder(1, "Clase 12", "Bases de datos", 3);
    var b = new dev.voxnote.model.state.ExamReminder(2, "Tiro", "", 1);
    assertThat(dev.voxnote.controller.HomeControllerAccess.examMessage(java.util.List.of(a)))
        .isEqualTo("Marcaste 3 párrafos en «Clase 12» (Bases de datos).");
    assertThat(dev.voxnote.controller.HomeControllerAccess.examMessage(java.util.List.of(b, a)))
        .isEqualTo("Marcaste 1 párrafo en «Tiro». Otra clase también tiene marcas de examen.");
    assertThat(dev.voxnote.controller.HomeControllerAccess.examMessage(java.util.List.of(a, b, b)))
        .endsWith("Otras 2 clases también tienen marcas de examen.");
  }
}
