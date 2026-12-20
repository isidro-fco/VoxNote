package dev.voxnote.model.domain;

import java.util.List;

/** Which device transcribes, as chosen in Configuración (ROADMAP §8.3). */
public enum DeviceMode {
  /** The device policy decides: graphics card, then processor. */
  AUTO("auto"),
  /** Forced graphics card; if it fails the user is told and the processor is used. */
  GPU("gpu"),
  /** Processor only. */
  CPU("cpu");

  private final String id;

  DeviceMode(String id) {
    this.id = id;
  }

  public String id() {
    return id;
  }

  /** Devices to try, in order, for transcribing a file. NPU arrives in Phase 5. */
  public List<Device> asrPreference() {
    return switch (this) {
      case AUTO, GPU -> List.of(Device.VULKAN, Device.CPU);
      case CPU -> List.of(Device.CPU);
    };
  }

  public static DeviceMode fromId(String id) {
    for (DeviceMode m : values()) {
      if (m.id.equals(id)) {
        return m;
      }
    }
    return AUTO;
  }
}
