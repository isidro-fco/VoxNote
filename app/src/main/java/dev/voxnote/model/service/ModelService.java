package dev.voxnote.model.service;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.catalog.ModelCatalog;
import dev.voxnote.model.catalog.ModelException;
import dev.voxnote.model.catalog.ModelManager;
import dev.voxnote.model.domain.ComputeDevice;
import dev.voxnote.model.domain.DeviceMode;
import dev.voxnote.model.domain.ModelInfo;
import dev.voxnote.model.domain.ModelKind;
import dev.voxnote.model.domain.PrecisionTier;
import dev.voxnote.model.repository.MemorySettingRepository;
import dev.voxnote.model.repository.SettingRepository;
import dev.voxnote.model.state.FxDispatcher;
import dev.voxnote.model.state.ModelsState;
import dev.voxnote.model.state.ModelsState.Entry;
import dev.voxnote.model.state.ModelsState.Phase;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Models and transcription preferences (ROADMAP §8.3, §8.4, §9.1): downloads and installs catalog
 * models, remembers the precision level, device and threads, and builds the {@link AsrSettings}
 * each transcription uses.
 */
public final class ModelService {

  static final String KEY_TIER = "asr.tier";
  static final String KEY_DEVICE = "asr.device";
  static final String KEY_THREADS = "asr.threads";

  /** Context of the study AI in tokens; no UI, for machines with little memory. */
  static final String KEY_LLM_CONTEXT = "llm.context";

  private static final Logger LOG = LoggerFactory.getLogger(ModelService.class);
  private static final List<PrecisionTier> FALLBACK_ORDER =
      List.of(PrecisionTier.BALANCED, PrecisionTier.FAST, PrecisionTier.MAX);

  /**
   * Greedy decoding (beam 1): in the Phase 3 benchmark beam 5 cost 7–95 % more time with no better
   * WER on small and large-v3-turbo (ADR-014).
   */
  static final int BEAM_SIZE = 1;

  /** Progress updates are coalesced to this step so the UI thread is not flooded. */
  private static final double STEP = 0.005;

  private final ModelManager manager;
  private final ModelCatalog catalog;
  private final SettingRepository settings;
  private final ModelsState state;
  private final Supplier<List<ComputeDevice>> probe;
  private final Executor downloads;
  private final Executor background;
  private final Consumer<String> notices;

  /** Stop flags of queued or running downloads, by model id; the value says "discard". */
  private final Map<String, Stop> running = new ConcurrentHashMap<>();

  private record Stop(AtomicBoolean requested, AtomicBoolean discard) {}

  /**
   * @param probe asks the engine for its devices (may start it); runs on {@code background}
   * @param downloads runs downloads and verifications, one at a time
   * @param notices short messages for the user (toasts)
   */
  public ModelService(
      ModelManager manager,
      SettingRepository settings,
      ModelsState state,
      Supplier<List<ComputeDevice>> probe,
      Executor downloads,
      Executor background,
      Consumer<String> notices) {
    this.manager = manager;
    this.catalog = manager.catalog();
    this.settings = settings;
    this.state = state;
    this.probe = probe;
    this.downloads = downloads;
    this.background = background;
    this.notices = notices;
  }

  /**
   * The settings of the best installed speech model under {@code paths}, for tools and integration
   * tests that run without the app (no database, no network).
   */
  public static AsrSettings installed(AppPaths paths) {
    ModelManager manager =
        new ModelManager(
            paths,
            ModelCatalog.bundled(),
            (url, from) -> {
              throw new ModelException("Sin red");
            });
    return new ModelService(
            manager,
            new MemorySettingRepository(),
            new ModelsState(FxDispatcher.direct()),
            List::of,
            Runnable::run,
            Runnable::run,
            msg -> {})
        .asrSettings();
  }

  public ModelCatalog catalog() {
    return catalog;
  }

  /** Publishes every model's status and the preferences; verifies hand-copied files. */
  public void refresh() {
    for (ModelInfo m : catalog.all()) {
      if (running.containsKey(m.id())) {
        continue;
      }
      if (manager.isInstalled(m)) {
        state.put(new Entry(m, Phase.INSTALLED, 1, ""));
      } else if (manager.needsVerification(m)) {
        queueVerification(m);
      } else {
        state.put(idle(m, ""));
      }
    }
    state.setPreferences(tier(), deviceMode(), threads());
  }

  private Entry idle(ModelInfo m, String error) {
    long partial = manager.partialBytes(m);
    return partial > 0
        ? new Entry(m, Phase.PAUSED, (double) partial / m.sizeBytes(), error)
        : new Entry(m, error.isEmpty() ? Phase.NOT_INSTALLED : Phase.FAILED, 0, error);
  }

  private void queueVerification(ModelInfo m) {
    Stop stop = new Stop(new AtomicBoolean(), new AtomicBoolean());
    if (running.putIfAbsent(m.id(), stop) != null) {
      return;
    }
    state.put(new Entry(m, Phase.QUEUED, 0, ""));
    downloads.execute(() -> {
      try {
        state.put(new Entry(m, Phase.VERIFYING, 0, ""));
        manager.verify(m, progress(m, Phase.VERIFYING));
        state.put(new Entry(m, Phase.INSTALLED, 1, ""));
      } catch (IOException e) {
        LOG.warn("Verification of {} failed: {}", m.id(), e.getMessage());
        state.put(new Entry(m, Phase.FAILED, 0, e.getMessage()));
      } finally {
        running.remove(m.id());
      }
    });
  }

  // --- preferences ---

  /**
   * The precision level in use: the saved one; on first run the best installed level, or the
   * recommended one when nothing is installed.
   */
  public PrecisionTier tier() {
    Optional<PrecisionTier> saved =
        settings
            .get(KEY_TIER)
            .flatMap(id -> {
              try {
                return Optional.of(PrecisionTier.fromId(id));
              } catch (IllegalArgumentException e) {
                return Optional.empty();
              }
            });
    return saved.or(this::bestInstalledTier).orElse(catalog.recommendedTier());
  }

  private Optional<PrecisionTier> bestInstalledTier() {
    return FALLBACK_ORDER.stream()
        .filter(t -> catalog.asr(t).map(this::usable).orElse(false))
        .findFirst();
  }

  /** Installed, or copied by hand with the right size (verified before use). */
  private boolean usable(ModelInfo m) {
    return manager.isInstalled(m) || manager.needsVerification(m);
  }

  public DeviceMode deviceMode() {
    return settings.get(KEY_DEVICE).map(DeviceMode::fromId).orElse(DeviceMode.AUTO);
  }

  /** Processor threads; 0 = automatic. */
  public int threads() {
    return settings.get(KEY_THREADS).map(ModelService::parseThreads).orElse(0);
  }

  private static int parseThreads(String value) {
    try {
      return Math.clamp(Integer.parseInt(value), 0, 64);
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  /** Uses a precision level from now on. It must be installed. */
  public void selectTier(PrecisionTier tier) {
    ModelInfo m = catalog.asr(tier).orElseThrow();
    if (!manager.isInstalled(m)) {
      throw new IllegalStateException(
          "Primero descarga el nivel " + tier.label() + " (" + m.name() + ").");
    }
    settings.put(KEY_TIER, tier.id());
    state.setPreferences(tier, deviceMode(), threads());
  }

  public void setDeviceMode(DeviceMode mode) {
    settings.put(KEY_DEVICE, mode.id());
    state.setPreferences(tier(), mode, threads());
  }

  public void setThreads(int count) {
    int value = Math.clamp(count, 0, 64);
    if (value == 0) {
      settings.remove(KEY_THREADS);
    } else {
      settings.put(KEY_THREADS, Integer.toString(value));
    }
    state.setPreferences(tier(), deviceMode(), value);
  }

  /**
   * What the next transcription uses. Runs on a job thread: a hand-copied model is verified here
   * before its first use.
   *
   * @throws IllegalStateException with a message for the user when no speech model is installed
   */
  public AsrSettings asrSettings() {
    PrecisionTier wanted = tier();
    List<PrecisionTier> order = new ArrayList<>();
    order.add(wanted);
    FALLBACK_ORDER.stream().filter(t -> t != wanted).forEach(order::add);
    return settingsFor(wanted, order);
  }

  /**
   * What live recording uses (ROADMAP §9.4): the chosen level, except Máxima, which is too slow to
   * keep the text within a few seconds on the processor or the graphics card; then Balanceada.
   */
  public AsrSettings liveAsrSettings() {
    PrecisionTier wanted = tier() == PrecisionTier.MAX ? PrecisionTier.BALANCED : tier();
    List<PrecisionTier> order = new ArrayList<>(List.of(wanted));
    for (PrecisionTier t : List.of(PrecisionTier.BALANCED, PrecisionTier.FAST, PrecisionTier.MAX)) {
      if (!order.contains(t)) {
        order.add(t);
      }
    }
    return settingsFor(wanted, order);
  }

  /** Máxima, to polish a live recording once it ends; empty when it is not installed. */
  public Optional<AsrSettings> polishSettings() {
    if (catalog.asr(PrecisionTier.MAX).filter(this::ensureVerified).isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(settingsFor(PrecisionTier.MAX, List.of(PrecisionTier.MAX)));
  }

  private AsrSettings settingsFor(PrecisionTier wanted, List<PrecisionTier> order) {
    for (PrecisionTier t : order) {
      Optional<ModelInfo> m = catalog.asr(t).filter(this::ensureVerified);
      if (m.isPresent()) {
        if (t != wanted) {
          LOG.info("Level {} is not installed; using {}", wanted, t);
        }
        Path vad = catalog.vad().filter(this::ensureVerified).map(manager::pathOf).orElse(null);
        return new AsrSettings(
            m.get().id(),
            manager.pathOf(m.get()),
            deviceMode().asrPreference(),
            threads(),
            vad,
            BEAM_SIZE,
            0);
      }
    }
    throw new IllegalStateException(
        "No hay un modelo de transcripción instalado. Descarga uno en Configuración.");
  }

  private boolean ensureVerified(ModelInfo m) {
    if (manager.isInstalled(m)) {
      return true;
    }
    if (!manager.needsVerification(m) || running.containsKey(m.id())) {
      return false;
    }
    try {
      manager.verify(m, (d, t) -> {});
      state.put(new Entry(m, Phase.INSTALLED, 1, ""));
      return true;
    } catch (IOException e) {
      state.put(new Entry(m, Phase.FAILED, 0, e.getMessage()));
      return false;
    }
  }

  // --- downloads ---

  /** What a download of this level brings: the speech model, plus the VAD if it is missing. */
  public List<ModelInfo> downloadPlan(PrecisionTier tier) {
    List<ModelInfo> plan = new ArrayList<>();
    catalog.vad().filter(v -> !manager.isInstalled(v)).ifPresent(plan::add);
    catalog.asr(tier).filter(m -> !manager.isInstalled(m)).ifPresent(plan::add);
    return plan;
  }

  /** Queues the download (or resume) of a level; the user already confirmed size and license. */
  public void download(PrecisionTier tier) {
    for (ModelInfo m : downloadPlan(tier)) {
      queueDownload(m);
    }
  }

  private void queueDownload(ModelInfo m) {
    Stop stop = new Stop(new AtomicBoolean(), new AtomicBoolean());
    if (running.putIfAbsent(m.id(), stop) != null) {
      return; // already queued or running
    }
    state.put(new Entry(m, Phase.QUEUED, progressOf(m), ""));
    downloads.execute(() -> runDownload(m, stop));
  }

  private double progressOf(ModelInfo m) {
    return (double) manager.partialBytes(m) / m.sizeBytes();
  }

  private void runDownload(ModelInfo m, Stop stop) {
    try {
      if (stop.requested().get()) {
        finishStopped(m, stop);
        return;
      }
      state.put(new Entry(m, Phase.DOWNLOADING, progressOf(m), ""));
      ModelManager.Outcome outcome =
          manager.download(m, progress(m, Phase.DOWNLOADING), stop.requested()::get);
      if (outcome == ModelManager.Outcome.PAUSED) {
        finishStopped(m, stop);
        return;
      }
      state.put(new Entry(m, Phase.INSTALLED, 1, ""));
      if (m.kind() == ModelKind.ASR) {
        notices.accept(m.name() + " quedó instalado.");
        // The first speech model installed becomes the level in use.
        if (settings.get(KEY_TIER).isEmpty()) {
          settings.put(KEY_TIER, m.tier().id());
        }
        state.setPreferences(tier(), deviceMode(), threads());
      } else if (m.kind() == ModelKind.LLM) {
        notices.accept(m.name() + " quedó instalado: ya puedes generar resúmenes y repasos.");
      }
    } catch (ModelException e) {
      LOG.warn("Download of {} failed: {}", m.id(), e.getMessage());
      state.put(idle(m, e.getMessage()));
    } catch (IOException e) {
      LOG.warn("Download of {} failed", m.id(), e);
      state.put(idle(m, "No se pudo descargar " + m.name() + ": " + e.getMessage()));
    } finally {
      running.remove(m.id(), stop);
    }
  }

  private void finishStopped(ModelInfo m, Stop stop) {
    if (stop.discard().get()) {
      try {
        manager.discardPartial(m);
      } catch (IOException e) {
        LOG.warn("Could not delete the partial download of {}", m.id(), e);
      }
    }
    state.put(idle(m, ""));
  }

  private ModelManager.Progress progress(ModelInfo m, Phase phase) {
    double[] last = {-1};
    return (done, total) -> {
      double ratio = total > 0 ? (double) done / total : 0;
      if (ratio - last[0] >= STEP || done == total) {
        last[0] = ratio;
        state.put(new Entry(m, phase, ratio, ""));
      }
    };
  }

  // --- study AI model (LLM) ---

  /** The study AI model of the catalog, if any. */
  public Optional<ModelInfo> llmModel() {
    return catalog.all().stream().filter(m -> m.kind() == ModelKind.LLM).findFirst();
  }

  /** Whether summaries and reviews can be generated (the LLM is installed). */
  public boolean llmInstalled() {
    return llmModel().map(manager::isInstalled).orElse(false);
  }

  /**
   * What the study AI uses, or empty when its model is not installed. Runs on a job thread: a
   * hand-copied model is verified before its first use.
   */
  public Optional<LlmSettings> llmSettings() {
    return llmModel()
        .filter(this::ensureVerified)
        .map(m ->
            new LlmSettings(
                m.id(),
                manager.pathOf(m),
                deviceMode().asrPreference(),
                threads(),
                settings
                    .get(KEY_LLM_CONTEXT)
                    .map(ModelService::parseContext)
                    .orElse(LlmSettings.DEFAULT_CONTEXT)));
  }

  private static int parseContext(String value) {
    try {
      return Math.clamp(Integer.parseInt(value), 2048, 32_768);
    } catch (NumberFormatException e) {
      return LlmSettings.DEFAULT_CONTEXT;
    }
  }

  /** Queues the download (or resume) of the study AI model; the user confirmed size and license. */
  public void downloadLlm() {
    llmModel().filter(m -> !manager.isInstalled(m)).ifPresent(this::queueDownload);
  }

  public void pauseLlm() {
    llmModel().ifPresent(m -> stop(m, false));
  }

  public void cancelLlm() {
    llmModel()
        .ifPresent(m -> {
          stop(m, true);
          if (!running.containsKey(m.id())) {
            try {
              manager.discardPartial(m);
            } catch (IOException e) {
              LOG.warn("Could not delete the partial download of {}", m.id(), e);
            }
            state.put(idle(m, ""));
          }
        });
  }

  public void removeLlm() throws IOException {
    ModelInfo m = llmModel().orElseThrow();
    manager.remove(m);
    state.put(idle(m, ""));
  }

  private void stop(ModelInfo m, boolean discard) {
    Stop stop = running.get(m.id());
    if (stop != null) {
      stop.discard().set(discard);
      stop.requested().set(true);
    }
  }

  /** Pauses a level's downloads; the partial files are kept to resume. */
  public void pause(PrecisionTier tier) {
    forEachOfTier(tier, false);
  }

  /** Stops a level's downloads and deletes what was downloaded. */
  public void cancel(PrecisionTier tier) {
    forEachOfTier(tier, true);
    catalog
        .asr(tier)
        .filter(m -> !running.containsKey(m.id()))
        .ifPresent(m -> {
          try {
            manager.discardPartial(m);
          } catch (IOException e) {
            LOG.warn("Could not delete the partial download of {}", m.id(), e);
          }
          state.put(idle(m, ""));
        });
  }

  private void forEachOfTier(PrecisionTier tier, boolean discard) {
    List<ModelInfo> models = new ArrayList<>();
    catalog.asr(tier).ifPresent(models::add);
    // The VAD rides along with the first download; stop it too if it is still going.
    catalog.vad().ifPresent(models::add);
    for (ModelInfo m : models) {
      stop(m, discard);
    }
  }

  /** Removes an installed level. The level in use cannot be removed while it is the only one. */
  public void remove(PrecisionTier tier) throws IOException {
    ModelInfo m = catalog.asr(tier).orElseThrow();
    manager.remove(m);
    if (settings.get(KEY_TIER).map(tier.id()::equals).orElse(false)) {
      settings.remove(KEY_TIER);
    }
    state.put(idle(m, ""));
    state.setPreferences(tier(), deviceMode(), threads());
  }

  /**
   * Installs a model file the user has (no internet). Completes with the installed model, or
   * exceptionally with a {@link ModelException} whose message is for the user.
   */
  public CompletableFuture<ModelInfo> installFromFile(Path file) {
    CompletableFuture<ModelInfo> result = new CompletableFuture<>();
    downloads.execute(() -> {
      try {
        ModelInfo m = manager.installFromFile(file, (d, t) -> {});
        state.put(new Entry(m, Phase.INSTALLED, 1, ""));
        if (m.kind() == ModelKind.ASR && settings.get(KEY_TIER).isEmpty()) {
          settings.put(KEY_TIER, m.tier().id());
        }
        state.setPreferences(tier(), deviceMode(), threads());
        result.complete(m);
      } catch (IOException | RuntimeException e) {
        result.completeExceptionally(e);
      }
    });
    return result;
  }

  // --- devices ---

  /** Asks the engine which devices it can use and publishes them. */
  public void probeDevices() {
    state.setProbing(true);
    background.execute(() -> {
      try {
        state.setDevices(probe.get(), "");
      } catch (RuntimeException e) {
        LOG.info("Device probe failed: {}", e.getMessage());
        state.setDevices(
            List.of(), "No se pudo consultar el motor de transcripción: " + e.getMessage());
      }
    });
  }
}
