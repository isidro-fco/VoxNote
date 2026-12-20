package dev.voxnote.model.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * How a lesson's transcript was translated (table translation, ADR-020).
 *
 * @param language target language, e.g. es
 * @param sourceLanguage language of the transcript when known, or null
 * @param promptVersion e.g. translate.v1
 */
public record Translation(
    long lessonId,
    String language,
    String sourceLanguage,
    String modelId,
    String promptVersion,
    Instant createdAt) {

  public Translation {
    Objects.requireNonNull(language, "language");
    Objects.requireNonNull(modelId, "modelId");
    Objects.requireNonNull(promptVersion, "promptVersion");
  }
}
