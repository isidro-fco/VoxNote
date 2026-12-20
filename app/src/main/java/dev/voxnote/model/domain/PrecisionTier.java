package dev.voxnote.model.domain;

/** Transcription precision levels shown in the UI (ROADMAP §8.4). */
public enum PrecisionTier {
  FAST("fast", "Rápida"),
  BALANCED("balanced", "Balanceada"),
  MAX("max", "Máxima");

  private final String id;
  private final String label;

  PrecisionTier(String id, String label) {
    this.id = id;
    this.label = label;
  }

  /** The value used in models.json and in the settings table. */
  public String id() {
    return id;
  }

  public String label() {
    return label;
  }

  public static PrecisionTier fromId(String id) {
    for (PrecisionTier t : values()) {
      if (t.id.equals(id)) {
        return t;
      }
    }
    throw new IllegalArgumentException("Unknown precision tier: " + id);
  }
}
