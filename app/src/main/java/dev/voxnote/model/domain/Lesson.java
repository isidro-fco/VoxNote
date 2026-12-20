package dev.voxnote.model.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * A recorded class. {@code audioPath} is empty until the audio has been prepared.
 *
 * @param durationMs 0 until the audio has been prepared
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
    Instant createdAt) {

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
        createdAt);
  }
}
