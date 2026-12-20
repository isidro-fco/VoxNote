package dev.voxnote.model.domain;

/** What a model does (contracts/models/catalog.schema.json, {@code kind}). */
public enum ModelKind {
  /** Speech to text (whisper). */
  ASR,
  /** Voice activity detection (Silero): lets whisper skip silence. */
  VAD,
  /** Study AI: summary and review (Phase 4). */
  LLM;

  /** Folder under {@code models/} where models of this kind are installed. */
  public String folder() {
    return name().toLowerCase(java.util.Locale.ROOT);
  }
}
