package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.controller.Navigator;
import dev.voxnote.model.state.TranslationState;
import dev.voxnote.testing.Fx;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Translated transcripts on the lesson screen and links on Home (ADR-020). */
class TranslationScreenTest {

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  private static LessonScreenTest.Open openEnglish(int width) {
    AppContext ctx = DemoData.filled();
    long id = DemoData.englishLesson(ctx);
    try {
      Scene scene = VoxNoteApp.createMainScene(ctx, width, 800);
      ctx.navigator().openLesson(id);
      LessonScreenTest.Open o = new LessonScreenTest.Open(ctx, scene, ctx.lessonState());
      o.layout();
      o.layout();
      return o;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static boolean shown(LessonScreenTest.Open o, String id) {
    Node n = o.find(id);
    return n.isVisible() && n.isManaged();
  }

  private static List<String> cellTexts(LessonScreenTest.Open o, String styleClass) {
    return o.find("#transcript").lookupAll("." + styleClass).stream()
        .filter(Node::isVisible)
        .filter(n -> n.getParent() != null && n.getParent().isVisible())
        .map(n -> ((Label) n).getText())
        .filter(t -> !t.isBlank())
        .toList();
  }

  @Test
  void aClassInSpanishHasNoTranslationBar() throws Exception {
    Fx.run(() -> {
      LessonScreenTest.Open o = LessonScreenTest.open(1300);
      assertThat(shown(o, "#translationBar")).isFalse();
    });
  }

  @Test
  void aTranslatedClassOpensInSpanishAndCanShowBoth() throws Exception {
    Fx.run(() -> {
      LessonScreenTest.Open o = openEnglish(1300);
      TranslationState t = o.ctx().translationState();
      assertThat(shown(o, "#translationBar")).isTrue();
      assertThat(shown(o, "#translationViews")).isTrue();
      assertThat(t.statusProperty().get()).isEqualTo(TranslationState.Status.PARTIAL);
      assertThat(((ToggleButton) o.find("#viewSpanish")).isSelected()).isTrue();
      assertThat(((Label) o.find("#translationLabel")).getText())
          .isEqualTo("Falta traducir 1 párrafo.");
      assertThat(((Button) o.find("#translationAction")).getText())
          .isEqualTo("Traducir lo que falta");
      assertThat(cellTexts(o, "transcript-text"))
          .contains(
              "Hoy vamos a hablar del presente perfecto y de cuándo lo usamos.",
              // the missing one stays in English
              "For homework, write five sentences about your own experiences.");

      ((ToggleButton) o.find("#viewBoth")).fire();
      o.layout();
      assertThat(t.viewProperty().get()).isEqualTo(TranslationState.View.BOTH);
      assertThat(cellTexts(o, "transcript-text"))
          .contains("Today we are going to talk about the present perfect and when we use it.");
      assertThat(cellTexts(o, "transcript-translation"))
          .contains("Lo usamos para experiencias: he visitado la Ciudad de México tres veces.");

      ((ToggleButton) o.find("#viewOriginal")).fire();
      o.layout();
      assertThat(cellTexts(o, "transcript-translation")).isEmpty();
      // Clicking the selected view again keeps one chosen.
      ((ToggleButton) o.find("#viewOriginal")).fire();
      assertThat(((ToggleButton) o.find("#viewOriginal")).isSelected()).isTrue();
    });
  }

  @Test
  void withoutTheAiModelTheButtonSendsToSettings() throws Exception {
    Fx.run(() -> {
      LessonScreenTest.Open o = openEnglish(1300);
      long id = o.ctx().translationState().lessonIdProperty().get();
      o.ctx().translations().delete(id);
      o.ctx().navigator().openLesson(id);
      o.layout();
      TranslationState t = o.ctx().translationState();
      assertThat(t.statusProperty().get()).isEqualTo(TranslationState.Status.UNAVAILABLE);
      assertThat(shown(o, "#translationViews")).isFalse();
      assertThat(((Label) o.find("#translationLabel")).getText())
          .contains("descarga la IA de estudio");
      Button action = (Button) o.find("#translationAction");
      assertThat(action.getText()).isEqualTo("Ir a Configuración");
      action.fire();
      assertThat(o.navigatorScreen()).isEqualTo(Navigator.Screen.SETTINGS);
    });
  }

  @Test
  void onPhonesTheBarWrapsInsideTheTranscript() throws Exception {
    Fx.run(() -> {
      LessonScreenTest.Open o = openEnglish(560);
      Node bar = o.find("#translationBar");
      assertThat(shown(o, "#translationBar")).isTrue();
      assertThat(bar.getBoundsInParent().getWidth())
          .isLessThanOrEqualTo(o.find("#transcript").getBoundsInParent().getWidth() + 1);
    });
  }

  @Test
  void homeAsksForARealLink() throws Exception {
    Fx.run(() -> {
      AppContext ctx = DemoData.filled();
      try {
        Scene scene = VoxNoteApp.createMainScene(ctx, 1300, 800);
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        TextField field = (TextField) scene.lookup("#linkField");
        assertThat(field).isNotNull();
        field.setText("mi clase de ayer");
        ((Button) scene.lookup("#linkButton")).fire();
        assertThat(ctx.home().messageProperty().get())
            .isEqualTo("Pega un enlace que empiece con https://, por ejemplo de YouTube.");
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    });
  }
}
