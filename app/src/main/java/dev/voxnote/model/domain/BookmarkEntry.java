package dev.voxnote.model.domain;

/**
 * A bookmark with what the Marcadores screen shows next to it (ROADMAP §10.5): its class, subject
 * and the paragraph it points at.
 */
public record BookmarkEntry(
    Bookmark bookmark,
    String lessonTitle,
    long subjectId,
    String subjectName,
    String subjectColor,
    String text) {}
