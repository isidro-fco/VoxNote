package dev.voxnote.model.engine;

import static dev.voxnote.model.engine.FakeEngineProcess.error;
import static dev.voxnote.model.engine.FakeEngineProcess.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.voxnote.model.domain.Device;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** EngineClient, EngineSupervisor and AsrClient against a simulated engine (ROADMAP §14). */
class EngineIntegrationTest {

  private static final Path RECORDING =
      Path.of(System.getProperty("voxnote.contracts", "../contracts"))
          .resolve("examples/ipc/transcription.jsonl");

  @Test
  void replaysTheRecordedConversation() throws Exception {
    FakeEngineProcess fake = FakeEngineProcess.fromRecording(RECORDING);
    try (EngineSupervisor sup = supervisor(() -> fake)) {
      AsrClient asr = new AsrClient(sup);
      AsrClient.Loaded loaded = asr.load(Path.of("/models/small.bin"), List.of(Device.VULKAN), 6);
      assertThat(loaded.device()).isEqualTo(Device.VULKAN);
      assertThat(loaded.deviceName()).contains("Arc");
      assertThat(sup.readyEvent().text("engine")).isEqualTo("asr");

      List<String> texts = new CopyOnWriteArrayList<>();
      List<Double> progress = new CopyOnWriteArrayList<>();
      AsrClient.Result result =
          asr.transcribe(
                  Path.of("/tmp/12.wav"),
                  AsrClient.Options.defaults("es"),
                  listener(texts, progress))
              .result()
              .get(5, TimeUnit.SECONDS);

      assertThat(result.canceled()).isFalse();
      assertThat(result.segments()).isEqualTo(412);
      assertThat(result.detectedLanguage()).isEqualTo("es");
      assertThat(texts).containsExactly("La primera forma normal pide…");
      assertThat(progress).containsExactly(0.24);
    }
  }

  @Test
  void fallsBackToTheNextDeviceWhenOneIsUnavailable() {
    FakeEngineProcess fake = basicEngine();
    fake.on(
        "load_model",
        c ->
            "VULKAN".equals(c.path("device").asText())
                ? List.of(error(c, "DEVICE_UNAVAILABLE", "sin Vulkan"))
                : List.of(
                    event(c, "model_loaded", "{\"device\":\"CPU\",\"device_name\":\"Test CPU\"}")));
    try (EngineSupervisor sup = supervisor(() -> fake)) {
      AsrClient.Loaded loaded =
          new AsrClient(sup).load(Path.of("m.bin"), List.of(Device.VULKAN, Device.CPU), 4);
      assertThat(loaded.device()).isEqualTo(Device.CPU);
      assertThat(loaded.fellBack()).isTrue();
    }
  }

  @Test
  void otherLoadErrorsAreNotRetriedOnAnotherDevice() {
    FakeEngineProcess fake = basicEngine();
    fake.on("load_model", c -> List.of(error(c, "MODEL_NOT_FOUND", "no existe")));
    try (EngineSupervisor sup = supervisor(() -> fake)) {
      assertThatThrownBy(() ->
              new AsrClient(sup).load(Path.of("m.bin"), List.of(Device.VULKAN, Device.CPU), 4))
          .isInstanceOf(EngineException.class)
          .extracting(e -> ((EngineException) e).code())
          .isEqualTo(EngineException.Code.MODEL_NOT_FOUND);
      assertThat(fake.received())
          .filteredOn(c -> c.path("cmd").asText().equals("load_model"))
          .hasSize(1);
    }
  }

  @Test
  void cancelStopsTheTranscriptionAndKeepsWhatArrived() throws Exception {
    FakeEngineProcess fake = loadedEngine();
    AtomicReference<String> transcribeId = new AtomicReference<>();
    fake.on(
        "transcribe",
        c -> {
          transcribeId.set(c.path("id").asText());
          return List.of(
              event(c, "segment", "{\"idx\":0,\"start_ms\":0,\"end_ms\":4000,\"text\":\"Hola\"}"));
        });
    fake.on(
        "cancel",
        c -> {
          String target = c.path("target_id").asText();
          return List.of(
              "{\"v\":1,\"id\":\""
                  + target
                  + "\",\"event\":\"canceled\",\"target_id\":\""
                  + target
                  + "\"}");
        });
    try (EngineSupervisor sup = supervisor(() -> fake)) {
      AsrClient asr = new AsrClient(sup);
      asr.load(Path.of("m.bin"), List.of(Device.CPU), 2);
      List<String> texts = new CopyOnWriteArrayList<>();
      AsrClient.Transcription t =
          asr.transcribe(
              Path.of("a.wav"),
              AsrClient.Options.defaults(null),
              listener(texts, new ArrayList<>()));
      t.cancel();
      AsrClient.Result result = t.result().get(5, TimeUnit.SECONDS);
      assertThat(result.canceled()).isTrue();
      assertThat(texts).containsExactly("Hola");
      assertThat(fake.received().getLast().path("target_id").asText())
          .isEqualTo(transcribeId.get());
      assertThat(fake.received().get(2).path("language").isNull()).isTrue();
    }
  }

  @Test
  void aCrashFailsPendingWorkAndTheNextRequestRestartsTheEngine() throws Exception {
    AtomicInteger launches = new AtomicInteger();
    List<FakeEngineProcess> engines = new ArrayList<>();
    List<EngineSupervisor.Status> statuses = new CopyOnWriteArrayList<>();
    EngineSupervisor sup =
        new EngineSupervisor(
            "voxnote-asr",
            () -> {
              launches.incrementAndGet();
              FakeEngineProcess f = loadedEngine();
              f.on("transcribe", c -> List.of()); // works forever
              engines.add(f);
              return f;
            },
            Duration.ofSeconds(2),
            Duration.ofSeconds(30),
            statuses::add);
    try (sup) {
      AsrClient asr = new AsrClient(sup);
      asr.load(Path.of("m.bin"), List.of(Device.CPU), 2);
      AsrClient.Transcription t =
          asr.transcribe(
              Path.of("a.wav"),
              AsrClient.Options.defaults("es"),
              listener(new ArrayList<>(), new ArrayList<>()));

      engines.getFirst().crash();

      assertThatThrownBy(() -> t.result().get(5, TimeUnit.SECONDS))
          .isInstanceOf(ExecutionException.class)
          .cause()
          .isInstanceOf(EngineException.class)
          .extracting(e -> ((EngineException) e).code())
          .isEqualTo(EngineException.Code.CRASHED);

      // The engine restarted lazily and the model is loaded again.
      asr.load(Path.of("m.bin"), List.of(Device.CPU), 2);
      assertThat(launches).hasValue(2);
      assertThat(sup.restarts()).isEqualTo(1);
      assertThat(engines.getLast().received())
          .extracting(c -> c.path("cmd").asText())
          .containsExactly("hello", "load_model");
      assertThat(statuses).contains(EngineSupervisor.Status.CRASHED, EngineSupervisor.Status.READY);
    }
  }

  @Test
  void anEngineThatDoesNotAnswerHelloTimesOut() {
    FakeEngineProcess silent = new FakeEngineProcess(Map.of("hello", c -> List.of()));
    EngineSupervisor sup =
        new EngineSupervisor(
            "voxnote-asr", () -> silent, Duration.ofMillis(200), Duration.ofSeconds(30), s -> {});
    assertThatThrownBy(sup::client)
        .isInstanceOf(EngineException.class)
        .extracting(e -> ((EngineException) e).code())
        .isEqualTo(EngineException.Code.TIMEOUT);
    assertThat(silent.isAlive()).isFalse();
  }

  @Test
  void aHungEngineIsKilledWhenItStopsAnsweringPings() throws Exception {
    FakeEngineProcess fake = loadedEngine();
    fake.on("transcribe", c -> List.of());
    fake.on("ping", c -> List.of()); // hung: never answers
    EngineSupervisor sup =
        new EngineSupervisor(
            "voxnote-asr", () -> fake, Duration.ofSeconds(2), Duration.ofMillis(150), s -> {});
    try (sup) {
      AsrClient asr = new AsrClient(sup);
      asr.load(Path.of("m.bin"), List.of(Device.CPU), 2);
      AsrClient.Transcription t =
          asr.transcribe(
              Path.of("a.wav"),
              AsrClient.Options.defaults("es"),
              listener(new ArrayList<>(), new ArrayList<>()));
      assertThatThrownBy(() -> t.result().get(5, TimeUnit.SECONDS))
          .hasCauseInstanceOf(EngineException.class);
      assertThat(fake.isAlive()).isFalse();
    }
  }

  // ---- helpers ----

  private static EngineSupervisor supervisor(EngineProcess.Launcher launcher) {
    return new EngineSupervisor(
        "voxnote-asr", launcher, Duration.ofSeconds(2), Duration.ofSeconds(30), s -> {});
  }

  private static FakeEngineProcess basicEngine() {
    return new FakeEngineProcess(
        Map.of(
            "hello",
            c ->
                List.of(
                    event(
                        c,
                        "ready",
                        "{\"version\":\"0.1.0\",\"engine\":\"asr\",\"backends\":[\"CPU\"]}")),
            "ping",
            c -> List.of(event(c, "pong"))));
  }

  private static FakeEngineProcess loadedEngine() {
    return basicEngine()
        .on(
            "load_model",
            c ->
                List.of(
                    event(c, "model_loaded", "{\"device\":\"CPU\",\"device_name\":\"Test CPU\"}")));
  }

  private static AsrClient.Listener listener(List<String> texts, List<Double> progress) {
    return new AsrClient.Listener() {
      @Override
      public void onProgress(double ratio) {
        progress.add(ratio);
      }

      @Override
      public void onSegment(int idx, long startMs, long endMs, String text) {
        texts.add(text);
      }
    };
  }
}
