package dev.voxnote.model.service;

import dev.voxnote.model.domain.Device;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * How to transcribe: which model, on which devices (in order of preference) and with what options.
 * Comes from the settings screen and the model manager.
 *
 * @param vadModel Silero VAD model, or null to transcribe without VAD
 */
public record AsrSettings(
    String modelId, Path model, List<Device> devices, int threads, Path vadModel, int beamSize) {

  public AsrSettings {
    Objects.requireNonNull(modelId, "modelId");
    Objects.requireNonNull(model, "model");
    devices = List.copyOf(devices);
    if (devices.isEmpty()) {
      throw new IllegalArgumentException("devices must not be empty");
    }
  }
}
