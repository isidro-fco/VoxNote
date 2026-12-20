package dev.voxnote.model.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * A recorded class. {@code audioPath} is empty until the audio has been prepared.
 *
 * @param durationMs 0 until the audio has been prepared
 * @param sourceUrl the link it was downloaded from, or null (ADR-020)
 * @param translateTo language to translate the transcript to when it ends (es), or null
 */
public record Lesson(
    long id,
    long subjectId,
    String title,
    String sourcePath,
    String audioPath,
    String peaksPath,
    long durationMs,
    String language,
    String detectedLanguage,
    String modelId,
    Device device,
    LessonStatus status,
    long lastPositionMs,
    Instant recordedAt,
    Instant createdAt,
    String sourceUrl,
    String translateTo) {

  public Lesson {
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(audioPath, "audioPath");
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(createdAt, "createdAt");
  }

  public Lesson withStatus(LessonStatus newStatus) {
    return new Lesson(
        id,
        subjectId,
        title,
        sourcePath,
        audioPath,
        peaksPath,
        durationMs,
        language,
        detectedLanguage,
        modelId,
        device,
        newStatus,
        lastPositionMs,
        recordedAt,
        createdAt,
        sourceUrl,
        translateTo);
  }

  /** Whether the lesson came from a link. */
  public boolean fromLink() {
    return sourceUrl != null && !sourceUrl.isBlank();
  }
}
