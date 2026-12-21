package dev.voxnote.model.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.voxnote.model.domain.Device;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Study AI through {@code voxnote-llm}: JSON output constrained by a JSON Schema (ROADMAP §8.2).
 * The engine is closed a while after its last use to free its memory (§7.5: 60 s).
 */
public final class LlmClient implements AutoCloseable {

  private static final Logger LOG = LoggerFactory.getLogger(LlmClient.class);

  /** The model in use and the device it runs on. */
  public record Loaded(Path model, Device device, String deviceName, boolean fellBack) {}

  /** A finished generation. */
  public record Generation(JsonNode json, int tokens, int promptTokens, long ms) {}

  /** A running generation. */
  public static final class Pending {
    private final CompletableFuture<Generation> result;
    private final Runnable canceller;

    Pending(CompletableFuture<Generation> result, Runnable canceller) {
      this.result = result;
      this.canceller = canceller;
    }

    /** Completes with the generation, or exceptionally ({@link EngineException}). */
    public CompletableFuture<Generation> result() {
      return result;
    }

    public void cancel() {
      canceller.run();
    }
  }

  private final EngineSupervisor supervisor;
  private final Duration idleShutdown;
  private final ScheduledExecutorService timer =
      Executors.newSingleThreadScheduledExecutor(
          Thread.ofPlatform().daemon().name("voxnote-llm-idle").factory());
  private ScheduledFuture<?> idleTask;
  private EngineClient loadedOn;
  private Loaded loaded;
  private int contextTokens;

  public LlmClient(EngineSupervisor supervisor, Duration idleShutdown) {
    this.supervisor = supervisor;
    this.idleShutdown = idleShutdown;
  }

  /**
   * Loads {@code model} on the first device of {@code preference} that works; DEVICE_UNAVAILABLE
   * and OUT_OF_MEMORY move on to the next one (ROADMAP §7.5).
   */
  public synchronized Loaded load(
      Path model, List<Device> preference, int threads, int contextTokens) {
    cancelIdle();
    EngineClient client = supervisor.client();
    if (loaded != null
        && loadedOn == client
        && loaded.model().equals(model)
        && this.contextTokens == contextTokens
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
      options.put("context_tokens", contextTokens);
      try {
        EngineEvent e = await(client.send(cmd));
        loaded = new Loaded(model, device, e.text("device_name"), i > 0);
        loadedOn = client;
        this.contextTokens = contextTokens;
        return loaded;
      } catch (EngineException e) {
        last = e;
        if (e.code() != EngineException.Code.DEVICE_UNAVAILABLE
            && e.code() != EngineException.Code.OUT_OF_MEMORY) {
          throw e;
        }
        LOG.info("{} unavailable for {}: {}", device, model.getFileName(), e.getMessage());
      }
    }
    throw Objects.requireNonNull(last, "empty device preference");
  }

  /** Starts a generation with the loaded model. */
  public Pending generate(String prompt, JsonNode jsonSchema, int maxTokens, double temperature) {
    return generate(prompt, jsonSchema, maxTokens, temperature, e -> {});
  }

  /**
   * Starts a generation; {@code onEvent} gets its streaming events on the reader thread: "progress"
   * (share of the prompt read) and "token" (a piece of the answer).
   */
  public synchronized Pending generate(
      String prompt,
      JsonNode jsonSchema,
      int maxTokens,
      double temperature,
      java.util.function.Consumer<EngineEvent> onEvent) {
    if (loaded == null || loadedOn != supervisor.client()) {
      throw new EngineException(
          EngineException.Code.MODEL_NOT_FOUND, "Primero carga un modelo", false);
    }
    cancelIdle();
    EngineClient client = loadedOn;
    ObjectNode cmd = EngineClient.command("generate");
    String id = cmd.path("id").asText();
    cmd.put("prompt", prompt);
    cmd.set("json_schema", jsonSchema);
    cmd.put("max_tokens", maxTokens);
    cmd.put("temperature", temperature);
    CompletableFuture<Generation> result =
        client
            .send(cmd, onEvent)
            .thenApply(e -> {
              if ("canceled".equals(e.event())) {
                throw new EngineException(EngineException.Code.CANCELED, "Cancelado", false);
              }
              return new Generation(
                  e.body().path("json"),
                  (int) e.longValue("tokens"),
                  (int) e.longValue("prompt_tokens"),
                  e.longValue("ms"));
            });
    Runnable cancel =
        () -> {
          ObjectNode c = EngineClient.command("cancel");
          c.put("target_id", id);
          client.sendNoReply(c);
        };
    return new Pending(result, cancel);
  }

  /** Blocking variant of {@link #generate}. */
  public Generation generateNow(
      String prompt, JsonNode jsonSchema, int maxTokens, double temperature) {
    return await(generate(prompt, jsonSchema, maxTokens, temperature).result());
  }

  /** Closes the engine after the idle delay unless it is used again before. */
  public synchronized void releaseLater() {
    cancelIdle();
    idleTask = timer.schedule(this::releaseNow, idleShutdown.toMillis(), TimeUnit.MILLISECONDS);
  }

  /** Frees the model's memory now by stopping the engine. */
  public synchronized void releaseNow() {
    cancelIdle();
    loaded = null;
    loadedOn = null;
    supervisor.stop();
  }

  private void cancelIdle() {
    if (idleTask != null) {
      idleTask.cancel(false);
      idleTask = null;
    }
  }

  @Override
  public void close() {
    timer.shutdownNow();
  }

  private static <T> T await(CompletableFuture<T> future) {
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
