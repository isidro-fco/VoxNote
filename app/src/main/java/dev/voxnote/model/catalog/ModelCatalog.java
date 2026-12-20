package dev.voxnote.model.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.ModelInfo;
import dev.voxnote.model.domain.ModelKind;
import dev.voxnote.model.domain.PrecisionTier;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The model catalog bundled with the app ({@code dev/voxnote/models/models.json}, ROADMAP §8.4).
 * Its schema is contracts/models/catalog.schema.json; the contract tests validate the bundled file.
 */
public final class ModelCatalog {

  private static final String RESOURCE = "/dev/voxnote/models/models.json";

  private final int version;
  private final List<ModelInfo> models;

  public ModelCatalog(int version, List<ModelInfo> models) {
    this.version = version;
    this.models = List.copyOf(models);
  }

  /** The catalog shipped inside the app. */
  public static ModelCatalog bundled() {
    try (InputStream in = ModelCatalog.class.getResourceAsStream(RESOURCE)) {
      if (in == null) {
        throw new IllegalStateException("Missing " + RESOURCE);
      }
      return parse(in);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public static ModelCatalog parse(InputStream json) throws IOException {
    JsonNode root = new ObjectMapper().readTree(json);
    List<ModelInfo> list = new ArrayList<>();
    for (JsonNode m : root.path("models")) {
      List<Device> devices = new ArrayList<>();
      m.path("devices").forEach(d -> devices.add(Device.valueOf(d.asText())));
      list.add(
          new ModelInfo(
              m.path("id").asText(),
              ModelKind.valueOf(m.path("kind").asText().toUpperCase(Locale.ROOT)),
              m.hasNonNull("tier") ? PrecisionTier.fromId(m.get("tier").asText()) : null,
              m.path("name").asText(),
              m.path("file").asText(),
              URI.create(m.path("url").asText()),
              m.path("sha256").asText(),
              m.path("size_bytes").asLong(),
              m.path("ram_mb").asInt(0),
              m.path("license").asText(),
              URI.create(m.path("license_url").asText()),
              devices,
              m.path("default").asBoolean(false)));
    }
    return new ModelCatalog(root.path("catalog_version").asInt(), list);
  }

  public int version() {
    return version;
  }

  public List<ModelInfo> all() {
    return models;
  }

  public Optional<ModelInfo> byId(String id) {
    return models.stream().filter(m -> m.id().equals(id)).findFirst();
  }

  /** The speech model of a precision level. */
  public Optional<ModelInfo> asr(PrecisionTier tier) {
    return models.stream().filter(m -> m.kind() == ModelKind.ASR && m.tier() == tier).findFirst();
  }

  /** The voice activity model, if the catalog has one. */
  public Optional<ModelInfo> vad() {
    return models.stream().filter(m -> m.kind() == ModelKind.VAD).findFirst();
  }

  /** The precision level recommended on first run. */
  public PrecisionTier recommendedTier() {
    return models.stream()
        .filter(m -> m.kind() == ModelKind.ASR && m.recommended())
        .map(ModelInfo::tier)
        .findFirst()
        .orElse(PrecisionTier.BALANCED);
  }
}
