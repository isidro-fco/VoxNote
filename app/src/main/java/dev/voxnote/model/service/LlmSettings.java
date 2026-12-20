package dev.voxnote.model.service;

import dev.voxnote.model.domain.Device;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * How the study AI runs: which model, on which devices (in order of preference), threads (0 lets
 * the engine choose) and context size (ROADMAP §8.2: 8192 tokens).
 */
public record LlmSettings(
    String modelId, Path model, List<Device> devices, int threads, int contextTokens) {

  public static final int DEFAULT_CONTEXT = 8192;

  public LlmSettings {
    Objects.requireNonNull(modelId, "modelId");
    Objects.requireNonNull(model, "model");
    devices = List.copyOf(devices);
  }
}
