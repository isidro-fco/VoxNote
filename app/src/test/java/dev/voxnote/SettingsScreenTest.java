package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.controller.Navigator;
import dev.voxnote.model.domain.DeviceMode;
import dev.voxnote.model.domain.PrecisionTier;
import dev.voxnote.model.state.ModelsState.Phase;
import dev.voxnote.testing.Fx;
import dev.voxnote.testing.Wait;
import dev.voxnote.view.control.TierCard;
import dev.voxnote.view.layout.Breakpoint;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Configuración at the six test widths and its model and device behaviour (ROADMAP §8.3–§8.4). */
class SettingsScreenTest {

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  record Open(AppContext ctx, Scene scene, List<String> asked) {
    Node find(String selector) {
      return scene.lookup(selector);
    }

    TierCard card(String id) {
      return (TierCard) find("#" + id);
    }

    void layout() {
      scene.getRoot().applyCss();
      scene.getRoot().layout();
    }
  }

  /** Opens Configuración with Rápida installed and Balanceada paused; dialogs answer yes. */
  static Open open(int width) {
    AppContext ctx = DemoData.filled();
    DemoData.installModels(ctx);
    List<String> asked = new ArrayList<>();
    ctx.setConfirmer((owner, title, header, body, ok) -> {
      asked.add(header + "\n" + body);
      return true;
    });
    try {
      Scene scene = VoxNoteApp.createMainScene(ctx, width, 800);
      ctx.navigator().open(Navigator.Screen.SETTINGS);
      Open o = new Open(ctx, scene, asked);
      o.layout();
      o.layout();
      return o;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void tierCardsFollowTheBreakpoint(int width) throws Exception {
    Fx.run(() -> {
      Open o = open(width);
      Breakpoint bp = Breakpoint.forWidth(width);
      Node fast = o.card("fastCard").getParent();
      Node balanced = o.card("balancedCard").getParent();
      Node max = o.card("maxCard").getParent();
      if (bp.isAtLeast(Breakpoint.MD)) {
        assertThat(balanced.getBoundsInParent().getMinY())
            .isEqualTo(fast.getBoundsInParent().getMinY());
        assertThat(max.getBoundsInParent().getMinX())
            .isGreaterThan(balanced.getBoundsInParent().getMaxX() - 1);
      } else {
        assertThat(balanced.getBoundsInParent().getMinY())
            .isGreaterThan(fast.getBoundsInParent().getMaxY() - 1);
      }
      assertThat(fast.getBoundsInParent().intersects(balanced.getBoundsInParent())).isFalse();
      assertThat(o.ctx().navigator().getCurrent()).isEqualTo(Navigator.Screen.SETTINGS);
      if (bp.isAtLeast(Breakpoint.MD)) {
        assertThat(o.find(".nav-item:selected")).as("Configuración in the sidebar").isNotNull();
      }
    });
  }

  @Test
  void showsWhatIsInstalledInUseAndPaused() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      TierCard fast = o.card("fastCard");
      TierCard balanced = o.card("balancedCard");
      TierCard max = o.card("maxCard");

      assertThat(fast.selectedProperty().get()).isTrue();
      assertThat(fast.statusText()).startsWith("Instalado · tus clases");
      assertThat(fast.primaryButton().isVisible()).isFalse();
      assertThat(balanced.statusText()).isEqualTo("En pausa: 42 % descargado");
      assertThat(balanced.primaryButton().getText()).isEqualTo("Reanudar");
      assertThat(max.statusText()).isEqualTo("No instalado");
      assertThat(max.primaryButton().getText()).isEqualTo("Descargar");
      assertThat(((Label) o.find("#vadLabel")).getText()).contains("instalada");
    });
  }

  @Test
  void downloadAsksFirstWithSizeAndLicense() throws Exception {
    Open o = Fx.call(() -> open(1300));
    Fx.run(() -> o.card("maxCard").primaryButton().fire());

    assertThat(o.asked()).hasSize(1);
    assertThat(o.asked().getFirst())
        .contains("Máxima")
        .contains("Whisper large-v3-turbo — 547 MB, licencia MIT")
        .contains("huggingface.co");
    // The demo has no network: the download fails and the card says so.
    Wait.until(
        Duration.ofSeconds(10),
        () -> {
          var e = o.ctx().modelsState().entries().get("whisper-large-v3-turbo-q5_0");
          return e != null && e.phase() == Phase.FAILED;
        });
    Fx.run(() -> {
      TierCard max = o.card("maxCard");
      assertThat(max.statusText()).contains("Sin red");
      assertThat(max.primaryButton().getText()).isEqualTo("Reintentar");
    });
  }

  @Test
  void devicesThreadsAndLevelAreSaved() throws Exception {
    Open o = Fx.call(() -> open(1300));
    Wait.until(Duration.ofSeconds(10), () -> o.ctx().modelsState().devices().size() == 2);
    Fx.run(() -> {
      ((RadioButton) o.find("#deviceCpu")).fire();
      @SuppressWarnings("unchecked")
      ChoiceBox<Integer> threads = (ChoiceBox<Integer>) o.find("#threadsChoice");
      threads.setValue(2);
      assertThat(o.ctx().models().deviceMode()).isEqualTo(DeviceMode.CPU);
      assertThat(o.ctx().models().threads()).isEqualTo(2);
      assertThat(o.ctx().models().asrSettings().devices())
          .containsExactly(dev.voxnote.model.domain.Device.CPU);

      VBox devices = (VBox) o.find("#deviceList");
      assertThat(devices.getChildren())
          .extracting(n -> ((Label) n).getText())
          .anySatisfy(t -> assertThat(t).contains("Tarjeta gráfica: Intel(R) Arc(TM) 130T GPU"));
      assertThat(o.ctx().models().tier()).isEqualTo(PrecisionTier.FAST);
    });
  }

  @Test
  void removingALevelAsksAndFallsBack() throws Exception {
    Fx.run(() -> {
      Open o = open(1300);
      // Make Balanceada installed too, then switch to it and remove Rápida.
      DemoData.installTier(o.ctx(), PrecisionTier.BALANCED);
      o.ctx().models().refresh();
      TierCard balanced = o.card("balancedCard");
      assertThat(balanced.primaryButton().getText()).isEqualTo("Usar este nivel");
      balanced.primaryButton().fire();
      assertThat(o.ctx().models().tier()).isEqualTo(PrecisionTier.BALANCED);
      assertThat(balanced.selectedProperty().get()).isTrue();

      TierCard fast = o.card("fastCard");
      assertThat(fast.secondaryButton().getText()).isEqualTo("Quitar");
      fast.secondaryButton().fire();
      assertThat(o.asked().getLast()).contains("¿Quitar el nivel Rápida?");
      assertThat(fast.statusText()).isEqualTo("No instalado");
    });
  }

  @Test
  void theStudyModelDownloadsAfterConfirmingAndCanBeRemoved() throws Exception {
    Open o = Fx.call(() -> open(1300));
    Fx.run(() -> {
      TierCard llm = o.card("llmCard");
      assertThat(llm.isVisible()).isTrue();
      assertThat(llm.statusText()).isEqualTo("No instalado");
      assertThat(((Label) llm.lookup(".tier-details")).getText())
          .contains("Qwen3 4B Instruct", "2.3 GB", "Apache-2.0", "3.1 GB de memoria");
      llm.primaryButton().fire();
      assertThat(o.asked().getLast())
          .contains("¿Descargar el modelo de resumen y repaso?", "2.3 GB", "huggingface.co");
    });
    // No network in tests: the download fails and offers to retry.
    Wait.until(
        Duration.ofSeconds(10),
        () ->
            o.ctx().modelsState().entries().values().stream()
                .anyMatch(e -> e.info().id().startsWith("qwen") && e.phase() == Phase.FAILED));
    Fx.run(() -> {
      assertThat(o.card("llmCard").primaryButton().getText()).isEqualTo("Reintentar");
      assertThat(o.card("llmCard").statusText()).contains("Sin red");
    });

    DemoData.installLlm(o.ctx());
    Wait.until(
        Duration.ofSeconds(10),
        () ->
            o.ctx().modelsState().entries().values().stream()
                .anyMatch(e -> e.info().id().startsWith("qwen") && e.installed()));
    Fx.run(() -> {
      TierCard llm = o.card("llmCard");
      assertThat(llm.statusText()).startsWith("Instalado");
      assertThat(llm.secondaryButton().getText()).isEqualTo("Quitar");
      assertThat(o.ctx().studyState().statusProperty().get())
          .isNotEqualTo(dev.voxnote.model.state.StudyState.Status.UNAVAILABLE);
      llm.secondaryButton().fire();
      assertThat(o.asked().getLast()).contains("Los resúmenes que ya tienes se conservan");
    });
    Wait.until(
        Duration.ofSeconds(10),
        () ->
            o.ctx().modelsState().entries().values().stream()
                .anyMatch(e -> e.info().id().startsWith("qwen") && !e.installed()));
  }

  @Test
  void changingTheDataFolderIsRecordedForTheNextStartAndCanBeCancelled() throws Exception {
    java.nio.file.Path target =
        java.nio.file.Files.createTempDirectory("voxnote-move").resolve("nueva");
    Open o =
        Fx.call(() -> {
          AppContext ctx = DemoData.filled();
          ctx.setFolderChooser((owner, initial) -> java.util.Optional.of(target));
          try {
            Scene scene = VoxNoteApp.createMainScene(ctx, 1300, 800);
            ctx.navigator().open(Navigator.Screen.SETTINGS);
            Open open = new Open(ctx, scene, new ArrayList<>());
            open.layout();
            return open;
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
    Fx.run(() -> {
      assertThat(o.find("#movePending").isVisible()).isFalse();
      ((javafx.scene.control.Button) o.find("#changeFolderButton")).fire();
      o.layout();
      assertThat(((Label) o.find("#movePending")).getText())
          .isEqualTo("Se moverán a " + target + " la próxima vez que abras VoxNote.");
      assertThat(o.find("#cancelMoveButton").isVisible()).isTrue();
      assertThat(o.ctx().app().toastProperty().get()).contains("cierra VoxNote");
      ((javafx.scene.control.Button) o.find("#cancelMoveButton")).fire();
      assertThat(o.find("#movePending").isVisible()).isFalse();
    });
    assertThat(dev.voxnote.model.DataFolder.pending(Fx.call(() -> o.ctx().paths()))).isEmpty();
  }
}
