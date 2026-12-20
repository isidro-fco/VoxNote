package dev.voxnote.model.domain;

import java.net.URI;
import java.util.List;
import java.util.Objects;

/**
 * One entry of the model catalog (contracts/models/catalog.schema.json).
 *
 * @param tier precision level, only for {@link ModelKind#ASR}; null otherwise
 * @param ramMb approximate memory while loaded, or 0 when unknown
 * @param recommended suggested on first run
 */
public record ModelInfo(
    String id,
    ModelKind kind,
    PrecisionTier tier,
    String name,
    String file,
    URI url,
    String sha256,
    long sizeBytes,
    int ramMb,
    String license,
    URI licenseUrl,
    List<Device> devices,
    boolean recommended) {

  public ModelInfo {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(file, "file");
    Objects.requireNonNull(url, "url");
    Objects.requireNonNull(sha256, "sha256");
    devices = List.copyOf(devices);
    if (kind == ModelKind.ASR && tier == null) {
      throw new IllegalArgumentException("Speech models need a precision tier: " + id);
    }
  }
}
