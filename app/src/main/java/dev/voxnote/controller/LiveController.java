package dev.voxnote.controller;

import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.service.LiveSessionService;
import dev.voxnote.model.state.AppState;
import dev.voxnote.model.state.LiveState;
import dev.voxnote.view.control.RecordDot;
import dev.voxnote.view.control.SegmentCell;
import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

/**
 * Clase en vivo (ROADMAP §9.4): the text appears phrase by phrase; Espacio marks a moment; Detener
 * saves the class and opens it.
 */
public final class LiveController {

  private final LiveState state;
  private final LiveSessionService live;
  private final AppState app;
  private final Navigator navigator;
  private final EventHandler<KeyEvent> pressed = this::onKeyPressed;

  @FXML private ScrollPane liveScroll;
  @FXML private RecordDot recordDot;
  @FXML private Label statusLabel;
  @FXML private Label timerLabel;
  @FXML private Label titleLabel;
  @FXML private Label subjectLabel;
  @FXML private Button markButton;
  @FXML private Button stopButton;
  @FXML private ProgressBar levelBar;
  @FXML private Label deviceLabel;
  @FXML private Label messageLabel;
  @FXML private ListView<Segment> segmentList;
  @FXML private Label partialLabel;
  @FXML private CheckBox polishCheck;
  @FXML private Label polishHint;
  @FXML private Label marksLabel;

  public LiveController(
      LiveState state, LiveSessionService live, AppState app, Navigator navigator) {
    this.state = state;
    this.live = live;
    this.app = app;
    this.navigator = navigator;
  }

  @FXML
  private void initialize() {
    recordDot.activeProperty().bind(state.recordingProperty());
    statusLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () ->
                    state.savingProperty().get()
                        ? "Guardando la clase…"
                        : state.recordingProperty().get()
                            ? (state.readyProperty().get()
                                ? "Grabando"
                                : "Grabando · preparando el modelo…")
                            : "Grabación terminada",
                state.savingProperty(),
                state.recordingProperty(),
                state.readyProperty()));
    timerLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> SegmentCell.formatTime(state.elapsedMsProperty().get()),
                state.elapsedMsProperty()));
    titleLabel.textProperty().bind(state.titleProperty());
    subjectLabel.textProperty().bind(state.subjectNameProperty());
    markButton.disableProperty().bind(state.recordingProperty().not());
    stopButton.disableProperty().bind(state.recordingProperty().not());
    levelBar.progressProperty().bind(state.levelProperty());
    deviceLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> deviceText(state.deviceNameProperty().get(), state.delayMsProperty().get()),
                state.deviceNameProperty(),
                state.delayMsProperty()));
    messageLabel.textProperty().bind(state.messageProperty());
    messageLabel.visibleProperty().bind(state.messageProperty().isNotEmpty());
    messageLabel.managedProperty().bind(messageLabel.visibleProperty());

    segmentList.setItems(state.segments());
    segmentList.setCellFactory(list -> new SegmentCell());
    segmentList.setPlaceholder(
        new Label("El texto aparece aquí unos segundos después de cada frase."));
    state
        .segments()
        .addListener(
            (ListChangeListener<Segment>)
                c -> {
                  if (!state.segments().isEmpty()) {
                    segmentList.scrollTo(state.segments().size() - 1);
                  }
                });
    partialLabel.textProperty().bind(state.partialProperty());
    partialLabel.visibleProperty().bind(state.partialProperty().isNotEmpty());
    partialLabel.managedProperty().bind(partialLabel.visibleProperty());

    polishCheck.disableProperty().bind(state.polishAvailableProperty().not());
    polishHint
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () ->
                    state.polishAvailableProperty().get()
                        ? ""
                        : "Descarga el nivel Máxima en Configuración para pulir el texto.",
                state.polishAvailableProperty()));
    marksLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> {
                  int n = state.marksProperty().get();
                  return n == 0
                      ? "Sin marcas"
                      : n == 1 ? "1 momento marcado" : n + " momentos marcados";
                },
                state.marksProperty()));

    // When saving ends, open the saved class.
    state
        .savingProperty()
        .addListener((obs, was, is) -> {
          if (was && !is && navigator.getCurrent() == Navigator.Screen.LIVE) {
            long id = state.lessonIdProperty().get();
            if (id > 0) {
              if (!state.messageProperty().get().isEmpty()) {
                app.toast(state.messageProperty().get());
              }
              navigator.openLesson(id);
            }
          }
        });

    liveScroll
        .sceneProperty()
        .addListener((obs, old, scene) -> {
          if (old != null) {
            old.removeEventFilter(KeyEvent.KEY_PRESSED, pressed);
          }
          if (scene != null) {
            scene.addEventFilter(KeyEvent.KEY_PRESSED, pressed);
          }
        });
  }

  static String deviceText(String device, long delayMs) {
    if (device.isEmpty()) {
      return "Todo se procesa en tu equipo.";
    }
    String text = "Transcribiendo con " + device;
    if (delayMs >= 0) {
      text +=
          String.format(
              java.util.Locale.ROOT,
              " · el texto llegó %.1f s después de la frase",
              delayMs / 1000.0);
    }
    return text + ".";
  }

  /** Espacio marks the current moment while recording (ROADMAP §9.8). */
  private void onKeyPressed(KeyEvent e) {
    if (navigator.getCurrent() != Navigator.Screen.LIVE || liveScroll.getScene() == null) {
      return;
    }
    boolean typing = liveScroll.getScene().getFocusOwner() instanceof TextInputControl;
    if (e.getCode() == KeyCode.SPACE && !typing && !e.isShortcutDown()) {
      onMark();
      e.consume();
    }
  }

  @FXML
  private void onMark() {
    if (state.recordingProperty().get()) {
      live.mark();
      app.toast("Momento marcado en " + SegmentCell.formatTime(state.elapsedMsProperty().get()));
    }
  }

  @FXML
  private void onStop() {
    live.stop(polishCheck.isSelected() && !polishCheck.isDisabled());
  }
}
