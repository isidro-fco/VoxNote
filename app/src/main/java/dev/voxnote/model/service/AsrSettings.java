package dev.voxnote.model.service;

import dev.voxnote.model.domain.Device;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * How to transcribe: which model, on which devices (in order of preference) and with what options.
 * Comes from the settings screen and the model manager.
 *
 * @param threads processor threads; 0 lets the engine choose (ROADMAP §8.1)
 * @param vadModel Silero VAD model, or null to transcribe without VAD
 * @param gpuIndex which graphics card, when VULKAN is tried
 */
public record AsrSettings(
    String modelId,
    Path model,
    List<Device> devices,
    int threads,
    Path vadModel,
    int beamSize,
    int gpuIndex) {

  public AsrSettings(
      String modelId, Path model, List<Device> devices, int threads, Path vadModel, int beamSize) {
    this(modelId, model, devices, threads, vadModel, beamSize, 0);
  }

  public AsrSettings {
    Objects.requireNonNull(modelId, "modelId");
    Objects.requireNonNull(model, "model");
    devices = List.copyOf(devices);
    if (devices.isEmpty()) {
      throw new IllegalArgumentException("devices must not be empty");
    }
  }
}
