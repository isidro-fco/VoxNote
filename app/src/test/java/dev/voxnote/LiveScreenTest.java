package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.controller.Navigator;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.state.LiveState;
import dev.voxnote.testing.Fx;
import dev.voxnote.view.control.RecordDot;
import java.io.IOException;
import java.io.UncheckedIOException;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The live recording screen and the record card in Inicio (ROADMAP §9.4, §10.5). */
class LiveScreenTest {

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
      return n.isVisible() && n.isManaged();
    }

    void layout() {
      scene.getRoot().applyCss();
      scene.getRoot().layout();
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
      Open o = new Open(ctx, VoxNoteApp.createMainScene(ctx, width, 800));
      o.layout();
      return o;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** What a recording looks like after a minute and a half: the state the service writes. */
  static void recording(AppContext ctx) {
    LiveState live = ctx.liveState();
    long id = DemoData.readyLesson(ctx);
    live.started(id, "Clase en vivo · 20 dic 2026, 10:32", "Cálculo diferencial", false);
    live.modelReady("Intel Core i3 (procesador)");
    live.tick(94_000, 0.62);
    live.addPhrase(
        java.util.List.of(
            new Segment(1, id, 0, 2_000, 9_000, "Hoy vamos a ver la regla de la cadena.", false)),
        2_100);
    live.addPhrase(
        java.util.List.of(
            new Segment(
                2,
                id,
                1,
                9_500,
                21_000,
                "Sirve para derivar funciones compuestas, como seno de x al cuadrado.",
                false)),
        2_400);
    live.setPartial("Primero identificamos la función de afuera");
    live.marked(2);
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 1300})
  void theLiveScreenShowsTextPartialMarksAndMeter(int width) throws Exception {
    Fx.run(() -> {
      Open o = open(width);
      recording(o.ctx());
      o.ctx().navigator().openLive();
      o.layout();
      assertThat(o.ctx().navigator().getCurrent()).isEqualTo(Navigator.Screen.LIVE);
      assertThat(o.text("#statusLabel")).isEqualTo("Grabando");
      assertThat(o.text("#timerLabel")).isEqualTo("01:34");
      assertThat(o.text("#subjectLabel")).isEqualTo("Cálculo diferencial");
      assertThat(((ListView<?>) o.find("#segmentList")).getItems()).hasSize(2);
      assertThat(o.shown("#partialLabel")).isTrue();
      assertThat(o.text("#marksLabel")).isEqualTo("2 momentos marcados");
      assertThat(o.text("#deviceLabel"))
          .isEqualTo(
              "Transcribiendo con Intel Core i3 (procesador) · el texto llegó 2.4 s después de la frase.");
      assertThat(((CheckBox) o.find("#polishCheck")).isDisabled()).isTrue();
      assertThat(o.text("#polishHint")).contains("Máxima");
      assertThat(((Button) o.find("#stopButton")).isDisabled()).isFalse();
      assertThat(((RecordDot) o.find("#recordDot")).activeProperty().get()).isTrue();
    });
  }

  @Test
  void spaceMarksAMomentAndCtrlRComesBackToTheRecording() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      recording(o.ctx());
      o.ctx().navigator().openLive();
      o.press(KeyCode.SPACE, false);
      assertThat(o.ctx().app().toastProperty().get()).isEqualTo("Momento marcado en 01:34");

      o.ctx().navigator().goHome();
      o.press(KeyCode.R, true);
      assertThat(o.ctx().navigator().getCurrent()).isEqualTo(Navigator.Screen.LIVE);
    });
  }

  @Test
  void theHomeCardFollowsTheRecording() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      assertThat(((Button) o.find("#recordButton")).getText()).isEqualTo("Grabar");
      assertThat(o.shown("#liveViewButton")).isFalse();
      assertThat(((RecordDot) o.find("#homeRecordDot")).isPulsing()).isFalse();

      recording(o.ctx());
      o.layout();
      assertThat(((Button) o.find("#recordButton")).getText()).isEqualTo("Detener");
      assertThat(o.text("#recordEyebrow")).isEqualTo("GRABANDO");
      assertThat(o.text("#recordTimer")).isEqualTo("01:34");
      assertThat(o.text("#recordTitle")).startsWith("Clase en vivo");
      assertThat(o.text("#recordText")).isEqualTo("Primero identificamos la función de afuera");
      assertThat(o.shown("#liveViewButton")).isTrue();
      assertThat(((RecordDot) o.find("#homeRecordDot")).isPulsing()).isTrue();

      o.ctx().liveState().stopping();
      assertThat(((Button) o.find("#recordButton")).getText()).isEqualTo("Guardando…");
      assertThat(((Button) o.find("#recordButton")).isDisabled()).isTrue();
      assertThat(((RecordDot) o.find("#homeRecordDot")).isPulsing()).isFalse();
    });
  }

  @Test
  void whenSavingEndsTheSavedClassOpens() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      recording(o.ctx());
      o.ctx().navigator().openLive();
      o.layout();
      o.ctx().liveState().stopping();
      assertThat(o.text("#statusLabel")).isEqualTo("Guardando la clase…");
      o.ctx().liveState().finished("Clase guardada.");
      assertThat(o.ctx().navigator().getCurrent()).isEqualTo(Navigator.Screen.LESSON);
      assertThat(o.ctx().app().toastProperty().get()).isEqualTo("Clase guardada.");
    });
  }

  @Test
  void withoutASpeechModelRecordingDoesNotStart() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      dev.voxnote.controller.HomeControllerAccess.record(o.ctx().navigator(), "Física", "es");
      assertThat(o.ctx().app().toastProperty().get()).containsIgnoringCase("modelo");
      assertThat(o.ctx().liveState().isActive()).isFalse();
      assertThat(o.ctx().navigator().getCurrent()).isEqualTo(Navigator.Screen.HOME);
    });
  }
}
