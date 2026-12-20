package dev.voxnote.controller;

import dev.voxnote.model.domain.ComputeDevice;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.ModelInfo;
import dev.voxnote.model.service.ModelService;
import dev.voxnote.model.service.OnboardingService;
import dev.voxnote.model.service.SubjectService;
import dev.voxnote.model.state.AppState;
import dev.voxnote.model.state.ModelsState;
import dev.voxnote.view.control.Icon;
import java.io.File;
import java.util.List;
import java.util.concurrent.CompletionException;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/** Primer arranque (ROADMAP §9.1): four steps, then Inicio. */
public final class OnboardingController {

  static final int STEPS = 4;

  private final OnboardingService onboarding;
  private final ModelService models;
  private final ModelsState modelsState;
  private final SubjectService subjects;
  private final AppState app;
  private final Navigator navigator;
  private int step;

  @FXML private Label stepLabel;
  @FXML private VBox stepWelcome;
  @FXML private VBox stepDevices;
  @FXML private VBox stepModels;
  @FXML private VBox stepSubject;
  @FXML private VBox deviceList;
  @FXML private Label deviceMessage;
  @FXML private VBox modelList;
  @FXML private Button downloadButton;
  @FXML private Button fromFileButton;
  @FXML private TextField subjectField;
  @FXML private HBox dots;
  @FXML private Button backButton;
  @FXML private Button nextButton;

  public OnboardingController(
      OnboardingService onboarding,
      ModelService models,
      ModelsState modelsState,
      SubjectService subjects,
      AppState app,
      Navigator navigator) {
    this.onboarding = onboarding;
    this.models = models;
    this.modelsState = modelsState;
    this.subjects = subjects;
    this.app = app;
    this.navigator = navigator;
  }

  @FXML
  private void initialize() {
    for (int i = 0; i < STEPS; i++) {
      Region dot = new Region();
      dot.getStyleClass().add("onboarding-dot");
      dots.getChildren().add(dot);
    }
    modelsState.devices().addListener((ListChangeListener<ComputeDevice>) c -> renderDevices());
    modelsState.probingProperty().addListener((obs, was, is) -> renderDevices());
    modelsState
        .entries()
        .addListener((MapChangeListener<String, ModelsState.Entry>) c -> renderModels());
    show(0);
  }

  void onShown() {
    show(0);
  }

  int step() {
    return step;
  }

  private void show(int index) {
    step = index;
    VBox[] panes = {stepWelcome, stepDevices, stepModels, stepSubject};
    for (int i = 0; i < panes.length; i++) {
      panes[i].setVisible(i == index);
    }
    for (int i = 0; i < dots.getChildren().size(); i++) {
      dots.getChildren().get(i).pseudoClassStateChanged(ACTIVE, i <= index);
    }
    stepLabel.setText("PASO " + (index + 1) + " DE " + STEPS);
    backButton.setVisible(index > 0);
    backButton.setManaged(index > 0);
    nextButton.setText(
        index == 0 ? "Comenzar" : index == STEPS - 1 ? "Empezar a usar VoxNote" : "Siguiente");
    if (index == 1) {
      renderDevices();
    } else if (index == 2) {
      renderModels();
    } else if (index == 3) {
      subjectField.requestFocus();
    }
  }

  private static final javafx.css.PseudoClass ACTIVE =
      javafx.css.PseudoClass.getPseudoClass("active");

  @FXML
  private void onBack() {
    if (step > 0) {
      show(step - 1);
    }
  }

  @FXML
  private void onNext() {
    if (step < STEPS - 1) {
      show(step + 1);
      return;
    }
    String name = subjectField.getText() == null ? "" : subjectField.getText().strip();
    if (!name.isEmpty()) {
      try {
        subjects.findOrCreate(name);
      } catch (IllegalArgumentException e) {
        app.toast(e.getMessage());
        return;
      }
    }
    onboarding.finish();
    navigator.goHome();
    app.toast(name.isEmpty() ? "Todo listo." : "Todo listo. Ya tienes la materia «" + name + "».");
  }

  // ---- step 2: this computer ----

  private void renderDevices() {
    List<ComputeDevice> list = List.copyOf(modelsState.devices());
    deviceList.getChildren().clear();
    if (modelsState.probingProperty().get() && list.isEmpty()) {
      deviceMessage.setText("Revisando tu equipo…");
      return;
    }
    for (ComputeDevice d : list) {
      deviceList.getChildren().add(deviceRow(d));
    }
    deviceMessage.setText(
        list.stream().anyMatch(d -> d.type() != Device.CPU)
            ? "La transcripción usará la tarjeta gráfica."
            : list.isEmpty()
                ? modelsState.devicesMessageProperty().get()
                : "No encontramos una tarjeta gráfica compatible: se usará el procesador, que también funciona, solo más lento.");
  }

  private static Node deviceRow(ComputeDevice d) {
    Icon check = new Icon(Icon.Glyph.CHECK, 18);
    check.getStyleClass().add("ok-icon");
    Label kind =
        new Label(
            switch (d.type()) {
              case CPU -> "Procesador";
              case VULKAN -> "Tarjeta gráfica";
              case NPU -> "NPU";
            });
    kind.getStyleClass().add("device-kind");
    Label name = new Label(d.name());
    name.getStyleClass().add("card-text");
    name.setWrapText(true);
    VBox text = new VBox(2, kind, name);
    HBox row = new HBox(12, check, text);
    row.getStyleClass().add("onboarding-device");
    return row;
  }

  // ---- step 3: models ----

  private void renderModels() {
    List<ModelInfo> plan = onboarding.recommended();
    modelList.getChildren().clear();
    long missing = 0;
    boolean busy = false;
    for (ModelInfo m : plan) {
      ModelsState.Entry e = modelsState.entries().get(m.id());
      modelList.getChildren().add(modelRow(m, e));
      if (e == null || !e.busy()) {
        missing += m.sizeBytes();
      }
      busy |= e != null && e.busy();
    }
    if (plan.isEmpty()) {
      Label done = new Label("Ya tienes instalados los modelos recomendados.");
      done.getStyleClass().add("card-text");
      modelList.getChildren().add(done);
    }
    downloadButton.setVisible(!plan.isEmpty());
    downloadButton.setManaged(!plan.isEmpty());
    downloadButton.setDisable(missing == 0);
    downloadButton.setText(
        missing == 0 && busy
            ? "Descargando…"
            : "Descargar (" + OnboardingService.size(missing) + ")");
  }

  private static Node modelRow(ModelInfo m, ModelsState.Entry e) {
    Label name = new Label(m.name());
    name.getStyleClass().add("device-kind");
    Label meta = new Label(OnboardingService.size(m.sizeBytes()) + " · licencia " + m.license());
    meta.getStyleClass().add("tier-details");
    VBox text = new VBox(2, name, meta);
    HBox.setHgrow(text, Priority.ALWAYS);
    HBox row = new HBox(12, text);
    row.getStyleClass().add("onboarding-device");
    if (e != null && e.busy()) {
      ProgressBar bar = new ProgressBar(e.progress());
      bar.setPrefWidth(120);
      row.getChildren().add(bar);
    } else if (e != null && !e.error().isEmpty()) {
      Label err = new Label("Falló: " + e.error());
      err.getStyleClass().add("text-danger");
      err.setWrapText(true);
      text.getChildren().add(err);
    }
    return row;
  }

  @FXML
  private void onDownload() {
    onboarding.downloadRecommended();
    renderModels();
  }

  @FXML
  private void onFromFile() {
    FileChooser chooser = new FileChooser();
    chooser.setTitle("Instalar un modelo desde archivo");
    chooser
        .getExtensionFilters()
        .add(
            new FileChooser.ExtensionFilter(
                "Modelos de VoxNote (*.bin, *.gguf)", "*.bin", "*.gguf"));
    File file = chooser.showOpenDialog(fromFileButton.getScene().getWindow());
    if (file == null) {
      return;
    }
    fromFileButton.setDisable(true);
    models
        .installFromFile(file.toPath())
        .whenComplete((m, error) ->
            Platform.runLater(() -> {
              fromFileButton.setDisable(false);
              if (error == null) {
                app.toast(m.name() + " quedó instalado.");
              } else {
                Throwable cause = error instanceof CompletionException ? error.getCause() : error;
                app.toast(cause.getMessage());
              }
              renderModels();
            }));
  }
}
