package dev.voxnote.model.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.voxnote.model.domain.ComputeDevice;
import dev.voxnote.model.domain.Device;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Speech-to-text through {@code voxnote-asr}. */
public final class AsrClient {

  private static final Logger LOG = LoggerFactory.getLogger(AsrClient.class);

  /** Receives streaming results. Called on the engine's reader thread. */
  public interface Listener {
    void onProgress(double ratio);

    void onSegment(int idx, long startMs, long endMs, String text);
  }

  /** The model in use and the device it runs on. */
  public record Loaded(Path model, Device device, String deviceName, boolean fellBack) {}

  /** How a transcription ended. */
  public record Result(boolean canceled, int segments, String detectedLanguage, double rtf) {}

  /** A running transcription. */
  public static final class Transcription {
    private final CompletableFuture<Result> result;
    private final Runnable canceller;

    Transcription(CompletableFuture<Result> result, Runnable canceller) {
      this.result = result;
      this.canceller = canceller;
    }

    public CompletableFuture<Result> result() {
      return result;
    }

    /** Stops whisper; the segments already emitted are kept and the result says canceled. */
    public void cancel() {
      canceller.run();
    }
  }

  /** Options of a transcription (contracts/ipc/commands/transcribe). */
  public record Options(String language, boolean vad, Path vadModel, int beamSize) {
    public static Options defaults(String language) {
      return new Options(language, true, null, 5);
    }
  }

  private final EngineSupervisor supervisor;
  private EngineClient loadedOn;
  private Loaded loaded;

  public AsrClient(EngineSupervisor supervisor) {
    this.supervisor = supervisor;
  }

  /**
   * Loads {@code model} on the first device of {@code preference} that works. Devices that answer
   * DEVICE_UNAVAILABLE or OUT_OF_MEMORY are skipped (automatic fallback, ROADMAP §7.5). Reuses the
   * loaded model when nothing changed and the engine did not restart.
   */
  public Loaded load(Path model, List<Device> preference, int threads) {
    return load(model, preference, threads, 0);
  }

  /**
   * Like {@link #load(Path, List, int)}, on the graphics card {@code gpuIndex} when VULKAN is
   * tried. {@code threads <= 0} lets the engine choose (ROADMAP §8.1).
   */
  public synchronized Loaded load(Path model, List<Device> preference, int threads, int gpuIndex) {
    EngineClient client = supervisor.client();
    if (loaded != null
        && loadedOn == client
        && loaded.model().equals(model)
        && preference.contains(loaded.device())) {
      return loaded;
    }
    EngineException last = null;
    for (int i = 0; i < preference.size(); i++) {
      Device device = preference.get(i);
      ObjectNode cmd = EngineClient.command("load_model");
      cmd.put("model_path", model.toAbsolutePath().toString());
      cmd.put("device", device.name());
      ObjectNode options = cmd.putObject("options");
      if (threads > 0) {
        options.put("threads", threads);
      }
      if (device == Device.VULKAN) {
        options.put("gpu_index", gpuIndex);
      }
      try {
        EngineEvent e = await(client.send(cmd));
        loaded = new Loaded(model, device, e.text("device_name"), i > 0);
        loadedOn = client;
        return loaded;
      } catch (EngineException e) {
        last = e;
        boolean tryNext =
            e.code() == EngineException.Code.DEVICE_UNAVAILABLE
                || e.code() == EngineException.Code.OUT_OF_MEMORY;
        if (!tryNext) {
          throw e;
        }
        LOG.info("{} unavailable for {}: {}", device, model.getFileName(), e.getMessage());
      }
    }
    throw Objects.requireNonNull(last, "empty device preference");
  }

  /** Starts transcribing a 16 kHz mono WAV with the loaded model. */
  public synchronized Transcription transcribe(Path wav, Options options, Listener listener) {
    if (loaded == null || loadedOn != supervisor.client()) {
      throw new EngineException(
          EngineException.Code.MODEL_NOT_FOUND, "Primero carga un modelo", false);
    }
    EngineClient client = loadedOn;
    ObjectNode cmd = EngineClient.command("transcribe");
    String id = cmd.path("id").asText();
    cmd.put("wav_path", wav.toAbsolutePath().toString()); // the engine runs in its own folder
    if (options.language() == null) {
      cmd.putNull("language");
    } else {
      cmd.put("language", options.language());
    }
    cmd.put("vad", options.vad());
    if (options.vadModel() != null) {
      cmd.put("vad_model_path", options.vadModel().toAbsolutePath().toString());
    }
    cmd.put("beam_size", options.beamSize());

    CompletableFuture<Result> result =
        client
            .send(
                cmd,
                e -> {
                  switch (e.event()) {
                    case "progress" -> listener.onProgress(e.doubleValue("ratio"));
                    case "segment" ->
                        listener.onSegment(
                            (int) e.longValue("idx"),
                            e.longValue("start_ms"),
                            e.longValue("end_ms"),
                            e.text("text"));
                    default -> {}
                  }
                })
            .thenApply(e ->
                "canceled".equals(e.event())
                    ? new Result(true, 0, null, 0)
                    : new Result(
                        false,
                        (int) e.longValue("segments"),
                        e.text("detected_language"),
                        e.doubleValue("rtf")));
    Runnable cancel =
        () -> {
          ObjectNode c = EngineClient.command("cancel");
          c.put("target_id", id);
          client.sendNoReply(c);
        };
    return new Transcription(result, cancel);
  }

  /** A transcribed live phrase segment, already placed in the recording. */
  public record LiveSegment(long startMs, long endMs, String text, boolean partial) {}

  /**
   * Transcribes one live phrase (command {@code live_chunk}, ROADMAP §9.4).
   *
   * @param offsetMs where the phrase starts in the recording
   * @param complete false for a partial update of a phrase still in progress
   */
  public synchronized CompletableFuture<List<LiveSegment>> liveChunk(
      Path wav, long offsetMs, boolean complete, String language) {
    if (loaded == null || loadedOn != supervisor.client()) {
      throw new EngineException(
          EngineException.Code.MODEL_NOT_FOUND, "Primero carga un modelo", false);
    }
    ObjectNode cmd = EngineClient.command("live_chunk");
    cmd.put("wav_path", wav.toAbsolutePath().toString());
    cmd.put("offset_ms", offsetMs);
    cmd.put("final", complete);
    if (language == null) {
      cmd.putNull("language");
    } else {
      cmd.put("language", language);
    }
    List<LiveSegment> out = new java.util.concurrent.CopyOnWriteArrayList<>();
    return loadedOn
        .send(
            cmd,
            e -> {
              if ("segment".equals(e.event())) {
                out.add(
                    new LiveSegment(
                        e.longValue("start_ms"),
                        e.longValue("end_ms"),
                        e.text("text"),
                        e.body().path("partial").asBoolean(false)));
              }
            })
        .thenApply(e -> List.copyOf(out));
  }

  /** The devices the engine can use (command {@code probe}); starts the engine if needed. */
  public List<ComputeDevice> probe() {
    EngineEvent e = await(supervisor.client().send(EngineClient.command("probe")));
    List<ComputeDevice> devices = new ArrayList<>();
    for (JsonNode d : e.body().path("devices")) {
      devices.add(
          new ComputeDevice(
              Device.valueOf(d.path("type").asText()),
              d.path("name").asText(),
              d.hasNonNull("memory_mb") ? d.get("memory_mb").asLong() : null,
              d.hasNonNull("index") ? d.get("index").asInt() : null));
    }
    return devices;
  }

  /** Frees the model's memory. */
  public synchronized void unload() {
    if (loaded != null && loadedOn != null && loadedOn.isAlive()) {
      await(loadedOn.send(EngineClient.command("unload")));
    }
    loaded = null;
    loadedOn = null;
  }

  private static EngineEvent await(CompletableFuture<EngineEvent> future) {
    try {
      return future.get();
    } catch (ExecutionException e) {
      throw EngineSupervisor.unwrap(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new EngineException(EngineException.Code.CANCELED, "Interrumpido", true, e);
    }
  }
}
