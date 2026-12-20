package dev.voxnote.model.state;

import dev.voxnote.model.domain.LessonStatus;

/** What a lesson card on Home shows. */
public record LessonCard(
    long id,
    String title,
    String subjectName,
    String subjectColor,
    LessonStatus status,
    long durationMs,
    long lastPositionMs) {}
