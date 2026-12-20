package dev.voxnote.model.service;

import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.SegmentRepository;
import dev.voxnote.model.repository.SubjectRepository;
import dev.voxnote.model.state.LessonCard;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Read-only queries for the screens: recent lessons and transcripts. */
public final class LibraryService {

  private final SubjectRepository subjects;
  private final LessonRepository lessons;
  private final SegmentRepository segments;

  public LibraryService(
      SubjectRepository subjects, LessonRepository lessons, SegmentRepository segments) {
    this.subjects = subjects;
    this.lessons = lessons;
    this.segments = segments;
  }

  public List<LessonCard> recent(int limit) {
    Map<Long, Subject> byId =
        subjects.findAll().stream().collect(Collectors.toMap(Subject::id, Function.identity()));
    return lessons.findRecent(limit).stream()
        .map((Lesson l) -> {
          Subject s = byId.get(l.subjectId());
          return new LessonCard(
              l.id(),
              l.title(),
              s == null ? "" : s.name(),
              s == null ? Subject.PALETTE.getFirst() : s.color(),
              l.status(),
              l.durationMs(),
              l.lastPositionMs());
        })
        .toList();
  }

  public List<Segment> transcript(long lessonId) {
    return segments.findByLesson(lessonId);
  }

  public Map<Long, Integer> lessonCounts() {
    return lessons.countBySubject();
  }

  public List<Subject> subjects() {
    return subjects.findAll();
  }
}
