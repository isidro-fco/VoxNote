package dev.voxnote.controller;

import dev.voxnote.model.domain.ComputeDevice;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.DeviceMode;
import dev.voxnote.model.domain.ModelInfo;
import dev.voxnote.model.domain.PrecisionTier;
import dev.voxnote.model.service.ModelService;
import dev.voxnote.model.state.AppState;
import dev.voxnote.model.state.ModelsState;
import dev.voxnote.model.state.ModelsState.Entry;
import dev.voxnote.model.state.ModelsState.Phase;
import dev.voxnote.view.control.TierCard;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.stream.IntStream;
import javafx.application.Platform;
import javafx.collections.MapChangeListener;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.StringConverter;

/** Configuración: precision levels, model downloads, device and threads (ROADMAP §8.3–§8.4). */
public final class SettingsController {

  /** Asks the user to confirm; replaced in tests, where no dialog can be shown. */
  @FunctionalInterface
  public interface Confirmer {
    boolean ask(Window owner, String title, String header, String body, String confirmText);
  }

  private static final Map<PrecisionTier, String> DESCRIPTIONS =
      Map.of(
          PrecisionTier.FAST, "Para repasar rápido o en equipos con poca memoria.",
          PrecisionTier.BALANCED, "El equilibrio entre velocidad y precisión para tus clases.",
          PrecisionTier.MAX, "La más precisa. Tarda más y usa más memoria.");

  private final ModelsState state;
  private final ModelService service;
  private final AppState app;
  private final Confirmer confirmer;
  private boolean syncing;
  private boolean probed;

  @FXML private TierCard fastCard;
  @FXML private TierCard balancedCard;
  @FXML private TierCard maxCard;
  @FXML private TierCard llmCard;
  @FXML private Label vadLabel;
  @FXML private Button installFileButton;
  @FXML private ToggleGroup deviceGroup;
  @FXML private RadioButton deviceAuto;
  @FXML private RadioButton deviceGpu;
  @FXML private RadioButton deviceCpu;
  @FXML private ChoiceBox<Integer> threadsChoice;
  @FXML private Button probeButton;
  @FXML private VBox deviceList;

  /** Window-wide shortcuts and what they do (ROADMAP §9.8). */
  static final String[][] SHORTCUTS = {
    {"Espacio", "Reproducir o pausar · en vivo, marcar el momento"},
    {"← / →", "Atrás o adelante 10 s"},
    {"M", "Marcar el párrafo activo"},
    {"E", "Marcar «Viene en el examen»"},
    {"N", "Nueva nota en el minuto actual"},
    {"[ / ]", "Bajar o subir la velocidad"},
    {"Ctrl+F", "Buscar en la clase"},
    {"Ctrl+Shift+F", "Buscar en todas las clases"},
    {"Ctrl+O", "Importar archivos"},
    {"Ctrl+R", "Grabar en vivo"},
  };

  private final dev.voxnote.model.service.DataFolderService folders;

  /** Picks a folder; replaced in tests. */
  public interface FolderChooser {
    java.util.Optional<java.nio.file.Path> choose(
        javafx.stage.Window owner, java.nio.file.Path initial);
  }

  private FolderChooser folderChooser =
      (owner, initial) -> {
        javafx.stage.DirectoryChooser chooser = new javafx.stage.DirectoryChooser();
        chooser.setTitle("Elige dónde guardar tus clases y modelos");
        java.io.File parent = initial.toFile().getParentFile();
        if (parent != null && parent.isDirectory()) {
          chooser.setInitialDirectory(parent);
        }
        return java.util.Optional.ofNullable(chooser.showDialog(owner)).map(java.io.File::toPath);
      };

  @FXML private Label dataFolder;
  @FXML private Label movePending;
  @FXML private Button cancelMoveButton;
  @FXML private Label dataUsage;
  @FXML private VBox shortcutList;
  @FXML private Label aboutTitle;
  @FXML private VBox licenseList;

  @FXML private Label linkToolVersion;
  @FXML private Button linkToolUpdate;
  private dev.voxnote.model.service.LinkImportService links;
  private dev.voxnote.model.state.LinkToolState linkTool;

  /** The link downloader panel (ADR-020). */
  public void setLinks(
      dev.voxnote.model.service.LinkImportService service,
      dev.voxnote.model.state.LinkToolState state) {
    this.links = service;
    this.linkTool = state;
  }

  /** Label of the link downloader's version. Package-private for tests. */
  static String linkToolText(boolean busy, boolean installed, String version, String runtime) {
    if (installed) {
      return "Versión "
          + version
          + (runtime == null || runtime.isBlank()
              ? " · Falta Deno: los videos de YouTube pueden fallar"
              : " · " + runtime);
    }
    return busy ? "Revisando…" : "No se encontró. Vuelve a instalar VoxNote para importar enlaces.";
  }

  private void bindLinkTool() {
    if (linkTool == null) {
      linkToolVersion.setText("");
      linkToolUpdate.setDisable(true);
      return;
    }
    linkToolVersion
        .textProperty()
        .bind(
            javafx.beans.binding.Bindings.createStringBinding(
                () ->
                    linkToolText(
                        linkTool.busyProperty().get(),
                        linkTool.installedProperty().get(),
                        linkTool.versionProperty().get(),
                        linkTool.runtimeProperty().get()),
                linkTool.busyProperty(),
                linkTool.installedProperty(),
                linkTool.versionProperty(),
                linkTool.runtimeProperty()));
    linkToolUpdate.disableProperty().bind(linkTool.busyProperty());
    linkToolUpdate
        .textProperty()
        .bind(
            javafx.beans.binding.Bindings.when(linkTool.busyProperty())
                .then("Actualizando…")
                .otherwise("Actualizar descargador"));
  }

  @FXML
  private void onUpdateLinkTool() {
    if (links != null) {
      links.updateTool(linkTool, app::toast);
    }
  }

  public SettingsController(
      ModelsState state,
      ModelService service,
      AppState app,
      Confirmer confirmer,
      dev.voxnote.model.service.DataFolderService folders) {
    this.folders = folders;
    this.state = state;
    this.service = service;
    this.app = app;
    this.confirmer = confirmer;
  }

  private void bindAbout() {
    dataFolder.setText(folders.current().toString());
    showPendingMove();
    for (String[] s : SHORTCUTS) {
      Label key = new Label(s[0]);
      key.getStyleClass().add("kbd");
      Label what = new Label(s[1]);
      what.getStyleClass().add("card-text");
      what.setWrapText(true);
      HBox row = new HBox(10, key, what);
      row.getStyleClass().add("shortcut-row");
      shortcutList.getChildren().add(row);
    }
    aboutTitle.setText("VoxNote " + dev.voxnote.model.AppInfo.VERSION);
    for (String[] l : dev.voxnote.model.AppInfo.LICENSES) {
      Label line = new Label(l[0] + " · " + l[1]);
      line.getStyleClass().add("tier-details");
      licenseList.getChildren().add(line);
    }
  }

  private void showDataUsage() {
    dataUsage.setText("Calculando el espacio usado…");
    Thread.ofVirtual()
        .name("voxnote-usage")
        .start(() -> {
          dev.voxnote.model.AppInfo.Usage u = folders.usage();
          String text =
              "Modelos: "
                  + dev.voxnote.model.DiskSpace.human(u.models())
                  + " · audio de tus clases: "
                  + dev.voxnote.model.DiskSpace.human(u.media());
          javafx.application.Platform.runLater(() -> dataUsage.setText(text));
        });
  }

  @FXML
  private void onOpenDataFolder() {
    Thread.ofVirtual()
        .name("voxnote-open-folder")
        .start(() -> {
          try {
            folders.openInFileManager();
          } catch (Exception e) {
            app.toast("No se pudo abrir la carpeta: " + folders.current());
          }
        });
  }

  @FXML
  private void onChangeDataFolder() {
    javafx.stage.Window owner =
        dataFolder.getScene() == null ? null : dataFolder.getScene().getWindow();
    folderChooser
        .choose(owner, folders.current())
        .ifPresent(chosen -> {
          try {
            java.nio.file.Path target = folders.requestMove(chosen);
            showPendingMove();
            app.toast("Listo: cierra VoxNote y ábrelo de nuevo para mover tus datos a " + target);
          } catch (dev.voxnote.model.DataFolder.RejectedException e) {
            app.toast(e.getMessage());
          }
        });
  }

  @FXML
  private void onCancelMove() {
    try {
      folders.cancelMove();
      app.toast("Tus datos se quedan donde están.");
    } catch (java.io.IOException e) {
      app.toast("No se pudo cancelar el cambio: " + e.getMessage());
    }
    showPendingMove();
  }

  private void showPendingMove() {
    java.util.Optional<java.nio.file.Path> pending = folders.pending();
    movePending.setText(
        pending.map(p -> "Se moverán a " + p + " la próxima vez que abras VoxNote.").orElse(""));
    movePending.setVisible(pending.isPresent());
    movePending.setManaged(pending.isPresent());
    cancelMoveButton.setVisible(pending.isPresent());
    cancelMoveButton.setManaged(pending.isPresent());
  }

  /** For tests: replaces the folder dialog. */
  public void setFolderChooser(FolderChooser chooser) {
    this.folderChooser = chooser;
  }

  @FXML
  private void initialize() {
    bindAbout();
    for (PrecisionTier tier : PrecisionTier.values()) {
      TierCard card = card(tier);
      card.setTitle(tier.label());
      card.setDescription(DESCRIPTIONS.get(tier));
      card.setRecommended(tier == service.catalog().recommendedTier());
      card.setOnPrimary(e -> onPrimary(tier));
      card.setOnSecondary(e -> onSecondary(tier));
    }
    llmCard.setTitle("Resumen y repaso");
    llmCard.setDescription(
        "Genera los puntos clave, los términos y las preguntas de repaso de cada clase, sin"
            + " salir de tu equipo.");
    llmCard.setOnPrimary(e -> onLlmPrimary());
    llmCard.setOnSecondary(e -> onLlmSecondary());
    state.entries().addListener((MapChangeListener<String, Entry>) c -> render());
    state.tierProperty().addListener((obs, was, is) -> render());

    // Device and threads
    deviceAuto.setUserData(DeviceMode.AUTO);
    deviceGpu.setUserData(DeviceMode.GPU);
    deviceCpu.setUserData(DeviceMode.CPU);
    deviceGroup
        .selectedToggleProperty()
        .addListener((obs, was, is) -> {
          if (!syncing && is != null) {
            service.setDeviceMode((DeviceMode) is.getUserData());
          }
        });
    state.deviceModeProperty().addListener((obs, was, is) -> syncDevice());

    int max = Math.max(1, state.maxThreadsProperty().get());
    threadsChoice.getItems().setAll(IntStream.rangeClosed(0, max).boxed().toList());
    threadsChoice.setConverter(
        new StringConverter<>() {
          @Override
          public String toString(Integer n) {
            return n == null || n == 0 ? "Automático" : n.toString();
          }

          @Override
          public Integer fromString(String s) {
            return "Automático".equals(s) ? 0 : Integer.valueOf(s);
          }
        });
    threadsChoice.setAccessibleText("Hilos del procesador");
    threadsChoice
        .valueProperty()
        .addListener((obs, was, is) -> {
          if (!syncing && is != null) {
            service.setThreads(is);
          }
        });
    state.threadsProperty().addListener((obs, was, is) -> syncThreads());

    state
        .devices()
        .addListener((javafx.collections.ListChangeListener<ComputeDevice>) c -> renderDevices());
    state.devicesMessageProperty().addListener((obs, was, is) -> renderDevices());
    state.probingProperty().addListener((obs, was, is) -> renderDevices());

    syncDevice();
    syncThreads();
    render();
    renderDevices();
  }

  /** Called by the navigator each time the screen is shown. */
  void onShown() {
    showDataUsage();
    bindLinkTool();
    if (links != null) {
      links.refreshTool(linkTool);
    }
    service.refresh();
    if (!probed) {
      probed = true;
      service.probeDevices();
    }
  }

  private TierCard card(PrecisionTier tier) {
    return switch (tier) {
      case FAST -> fastCard;
      case BALANCED -> balancedCard;
      case MAX -> maxCard;
    };
  }

  // --- precision levels ---

  private void render() {
    for (PrecisionTier tier : PrecisionTier.values()) {
      service.catalog().asr(tier).ifPresent(m -> renderCard(card(tier), tier, m));
    }
    service
        .llmModel()
        .ifPresentOrElse(
            m ->
                renderModel(
                    llmCard,
                    m,
                    true,
                    "Instalado · las clases nuevas se resumen solas al terminar de transcribirse",
                    null),
            () -> {
              llmCard.setVisible(false);
              llmCard.setManaged(false);
            });
    service
        .catalog()
        .vad()
        .ifPresent(v -> {
          Entry e = state.entries().get(v.id());
          boolean installed = e != null && e.installed();
          vadLabel.setText(
              "Detección de voz ("
                  + v.name()
                  + ", "
                  + size(v.sizeBytes())
                  + "): "
                  + (installed
                      ? "instalada; salta los silencios."
                      : "se descarga junto con el primer nivel."));
        });
  }

  private void renderCard(TierCard card, PrecisionTier tier, ModelInfo m) {
    Entry e = state.entries().getOrDefault(m.id(), new Entry(m, Phase.NOT_INSTALLED, 0, ""));
    boolean inUse = e.installed() && state.tierProperty().get() == tier;
    renderModel(
        card,
        m,
        inUse,
        inUse ? "Instalado · tus clases se transcriben con este nivel" : "Instalado",
        inUse ? null : "Usar este nivel");
  }

  /**
   * One model's card by download phase.
   *
   * @param useLabel primary action once installed, or null for none
   */
  private void renderModel(
      TierCard card, ModelInfo m, boolean inUse, String installedText, String useLabel) {
    Entry e = state.entries().getOrDefault(m.id(), new Entry(m, Phase.NOT_INSTALLED, 0, ""));
    card.setSelected(inUse && e.installed());
    card.setDetails(
        m.name()
            + " · "
            + size(m.sizeBytes())
            + " · Licencia "
            + m.license()
            + (m.ramMb() > 0
                ? " · usa unos " + size(m.ramMb() * 1024L * 1024L) + " de memoria"
                : ""));
    switch (e.phase()) {
      case NOT_INSTALLED -> {
        card.setStatus("No instalado", false);
        card.setProgress(-1);
        card.setPrimary("Descargar", true);
        card.setSecondary(null);
      }
      case QUEUED -> {
        card.setStatus("En espera…", false);
        card.setProgress(e.progress());
        card.setPrimary("Pausar", true);
        card.setSecondary("Cancelar");
      }
      case DOWNLOADING -> {
        card.setStatus(
            "Descargando… "
                + percent(e.progress())
                + " ("
                + size((long) (e.progress() * m.sizeBytes()))
                + " de "
                + size(m.sizeBytes())
                + ")",
            false);
        card.setProgress(e.progress());
        card.setPrimary("Pausar", true);
        card.setSecondary("Cancelar");
      }
      case PAUSED -> {
        card.setStatus("En pausa: " + percent(e.progress()) + " descargado", false);
        card.setProgress(e.progress());
        card.setPrimary("Reanudar", true);
        card.setSecondary("Cancelar");
      }
      case VERIFYING -> {
        card.setStatus("Verificando el archivo… " + percent(e.progress()), false);
        card.setProgress(e.progress());
        card.setPrimary("Verificando", false);
        card.setSecondary(null);
      }
      case INSTALLED -> {
        card.setStatus(installedText, false);
        card.setProgress(-1);
        card.setPrimary(useLabel, true);
        card.setSecondary(useLabel == null && card != llmCard ? null : "Quitar");
      }
      case FAILED -> {
        card.setStatus(e.error(), true);
        card.setProgress(-1);
        card.setPrimary("Reintentar", true);
        card.setSecondary(null);
      }
    }
  }

  private Phase phaseOf(PrecisionTier tier) {
    return service
        .catalog()
        .asr(tier)
        .map(m -> state.entries().get(m.id()))
        .map(Entry::phase)
        .orElse(Phase.NOT_INSTALLED);
  }

  private void onPrimary(PrecisionTier tier) {
    switch (phaseOf(tier)) {
      case NOT_INSTALLED, FAILED, PAUSED -> confirmDownload(tier);
      case QUEUED, DOWNLOADING -> service.pause(tier);
      case INSTALLED -> {
        try {
          service.selectTier(tier);
          app.toast("Ahora se transcribe con el nivel " + tier.label() + ".");
        } catch (IllegalStateException ex) {
          app.toast(ex.getMessage());
        }
      }
      case VERIFYING -> {}
    }
  }

  private void onSecondary(PrecisionTier tier) {
    switch (phaseOf(tier)) {
      case QUEUED, DOWNLOADING, PAUSED -> service.cancel(tier);
      case INSTALLED -> {
        ModelInfo m = service.catalog().asr(tier).orElseThrow();
        boolean ok =
            confirmer.ask(
                window(),
                "Quitar modelo",
                "¿Quitar el nivel " + tier.label() + "?",
                "Se borra "
                    + m.name()
                    + " ("
                    + size(m.sizeBytes())
                    + ") de tu equipo. Tus clases no cambian y puedes volver a descargarlo.",
                "Quitar");
        if (ok) {
          try {
            service.remove(tier);
            app.toast("Se quitó el nivel " + tier.label() + ".");
          } catch (IOException ex) {
            app.toast("No se pudo quitar: " + ex.getMessage());
          }
        }
      }
      default -> {}
    }
  }

  // --- study AI model ---

  private Phase llmPhase() {
    return service
        .llmModel()
        .map(m -> state.entries().get(m.id()))
        .map(Entry::phase)
        .orElse(Phase.NOT_INSTALLED);
  }

  private void onLlmPrimary() {
    switch (llmPhase()) {
      case NOT_INSTALLED, FAILED, PAUSED -> {
        ModelInfo m = service.llmModel().orElseThrow();
        if (confirmer.ask(
            window(),
            "Descargar modelo",
            "¿Descargar el modelo de resumen y repaso?",
            "Se descargará:\n• "
                + m.name()
                + " — "
                + size(m.sizeBytes())
                + ", licencia "
                + m.license()
                + "\n\nDesde "
                + m.url().getHost()
                + ". Puedes pausar y reanudar la descarga. Después los resúmenes se generan sin"
                + " internet, en tu equipo.",
            "Descargar")) {
          service.downloadLlm();
        }
      }
      case QUEUED, DOWNLOADING -> service.pauseLlm();
      default -> {}
    }
  }

  private void onLlmSecondary() {
    switch (llmPhase()) {
      case QUEUED, DOWNLOADING, PAUSED -> service.cancelLlm();
      case INSTALLED -> {
        ModelInfo m = service.llmModel().orElseThrow();
        if (confirmer.ask(
            window(),
            "Quitar modelo",
            "¿Quitar el modelo de resumen y repaso?",
            "Se borra "
                + m.name()
                + " ("
                + size(m.sizeBytes())
                + ") de tu equipo. Los resúmenes que ya tienes se conservan.",
            "Quitar")) {
          try {
            service.removeLlm();
            app.toast("Se quitó el modelo de resumen y repaso.");
          } catch (IOException ex) {
            app.toast("No se pudo quitar: " + ex.getMessage());
          }
        }
      }
      default -> {}
    }
  }

  private void confirmDownload(PrecisionTier tier) {
    List<ModelInfo> plan = service.downloadPlan(tier);
    if (plan.isEmpty()) {
      service.refresh();
      return;
    }
    StringBuilder body = new StringBuilder("Se descargará:\n");
    long total = 0;
    for (ModelInfo m : plan) {
      body.append("• ")
          .append(m.name())
          .append(" — ")
          .append(size(m.sizeBytes()))
          .append(", licencia ")
          .append(m.license())
          .append('\n');
      total += m.sizeBytes();
    }
    body.append("\nTotal: ")
        .append(size(total))
        .append(", desde ")
        .append(plan.getFirst().url().getHost())
        .append(". Puedes pausar y reanudar la descarga. Después todo funciona sin internet.");
    if (confirmer.ask(
        window(),
        "Descargar modelo",
        "¿Descargar el nivel " + tier.label() + "?",
        body.toString(),
        "Descargar")) {
      service.download(tier);
    }
  }

  @FXML
  private void onInstallFromFile() {
    FileChooser chooser = new FileChooser();
    chooser.setTitle("Instalar un modelo desde archivo");
    chooser
        .getExtensionFilters()
        .add(
            new FileChooser.ExtensionFilter(
                "Modelos de VoxNote (*.bin, *.gguf)", "*.bin", "*.gguf"));
    File file = chooser.showOpenDialog(window());
    if (file == null) {
      return;
    }
    installFileButton.setDisable(true);
    app.toast("Verificando " + file.getName() + "…");
    service
        .installFromFile(file.toPath())
        .whenComplete((m, error) ->
            Platform.runLater(() -> {
              installFileButton.setDisable(false);
              if (error == null) {
                app.toast(m.name() + " quedó instalado.");
              } else {
                Throwable cause = error instanceof CompletionException ? error.getCause() : error;
                app.toast(cause.getMessage());
              }
            }));
  }

  // --- device and threads ---

  private void syncDevice() {
    syncing = true;
    try {
      DeviceMode mode = state.deviceModeProperty().get();
      for (Toggle t : deviceGroup.getToggles()) {
        if (t.getUserData() == mode) {
          deviceGroup.selectToggle(t);
        }
      }
    } finally {
      syncing = false;
    }
  }

  private void syncThreads() {
    syncing = true;
    try {
      int n = state.threadsProperty().get();
      threadsChoice.setValue(threadsChoice.getItems().contains(n) ? n : 0);
    } finally {
      syncing = false;
    }
  }

  @FXML
  private void onProbe() {
    service.probeDevices();
  }

  private void renderDevices() {
    deviceList.getChildren().clear();
    probeButton.setDisable(state.probingProperty().get());
    if (state.probingProperty().get()) {
      deviceList.getChildren().add(line("Detectando…", "device-muted"));
      return;
    }
    if (!state.devicesMessageProperty().get().isEmpty()) {
      deviceList.getChildren().add(line(state.devicesMessageProperty().get(), "device-muted"));
      return;
    }
    boolean gpu = false;
    for (ComputeDevice d : state.devices()) {
      String kind =
          switch (d.type()) {
            case CPU -> "Procesador";
            case VULKAN -> "Tarjeta gráfica";
            case NPU -> "NPU";
          };
      String memory = d.memoryMb() == null ? "" : " · " + size(d.memoryMb() * 1024 * 1024);
      deviceList.getChildren().add(line("✓ " + kind + ": " + d.name() + memory, "device-ok"));
      gpu |= d.type() == Device.VULKAN;
    }
    if (!state.devices().isEmpty() && !gpu) {
      deviceList
          .getChildren()
          .add(
              line(
                  "Sin tarjeta gráfica disponible para VoxNote: se transcribe con el procesador.",
                  "device-muted"));
    }
  }

  private static Label line(String text, String style) {
    Label l = new Label(text);
    l.setWrapText(true);
    l.getStyleClass().addAll("device-line", style);
    return l;
  }

  private Window window() {
    return deviceList.getScene() == null ? null : deviceList.getScene().getWindow();
  }

  // --- formatting ---

  /** "57 MB", "1.6 GB", "0.9 MB" (decimal point, as in Mexico). */
  static String size(long bytes) {
    double mb = bytes / (1024.0 * 1024.0);
    if (mb >= 1024) {
      return String.format(Locale.ROOT, "%.1f GB", mb / 1024);
    }
    if (mb >= 10) {
      return String.format(Locale.ROOT, "%.0f MB", mb);
    }
    return String.format(Locale.ROOT, "%.1f MB", mb);
  }

  private static String percent(double ratio) {
    return Math.round(ratio * 100) + " %";
  }
}
