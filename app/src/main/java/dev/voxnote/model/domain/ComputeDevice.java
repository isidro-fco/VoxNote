package dev.voxnote.model.domain;

import java.util.Objects;

/**
 * A device an engine can use, as reported by {@code probe} (contracts deviceInfo).
 *
 * @param memoryMb device memory, or null when unknown
 * @param index position among the devices of its type, or null
 */
public record ComputeDevice(Device type, String name, Long memoryMb, Integer index) {
  public ComputeDevice {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(name, "name");
  }
}
