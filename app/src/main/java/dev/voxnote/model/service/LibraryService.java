package dev.voxnote.model.service;

import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.repository.BookmarkRepository;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.SegmentRepository;
import dev.voxnote.model.repository.SubjectRepository;
import dev.voxnote.model.state.ExamReminder;
import dev.voxnote.model.state.LessonCard;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Read-only queries for the screens: recent lessons and transcripts. */
public final class LibraryService {

  private final SubjectRepository subjects;
  private final LessonRepository lessons;
  private final SegmentRepository segments;
  private final BookmarkRepository bookmarks;

  public LibraryService(
      SubjectRepository subjects,
      LessonRepository lessons,
      SegmentRepository segments,
      BookmarkRepository bookmarks) {
    this.subjects = subjects;
    this.lessons = lessons;
    this.segments = segments;
    this.bookmarks = bookmarks;
  }

  /** Lessons with exam marks, the most recently marked first (the notice in Inicio). */
  public List<ExamReminder> examReminders() {
    Map<Long, String> subjectNames =
        subjects.findAll().stream().collect(Collectors.toMap(Subject::id, Subject::name));
    List<ExamReminder> out = new java.util.ArrayList<>();
    bookmarks
        .countExamMarksByLesson()
        .forEach((lessonId, marks) ->
            lessons
                .findById(lessonId)
                .ifPresent(l ->
                    out.add(
                        new ExamReminder(
                            l.id(),
                            l.title(),
                            subjectNames.getOrDefault(l.subjectId(), ""),
                            marks))));
    return out;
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
              l.lastPositionMs(),
              LessonCard.isDownloading(l));
        })
        .toList();
  }

  /** Every lesson of a subject, newest first (the Materia screen). */
  public List<LessonCard> bySubject(long subjectId) {
    Optional<Subject> s = subjects.findById(subjectId);
    String name = s.map(Subject::name).orElse("");
    String color = s.map(Subject::color).orElse(Subject.PALETTE.getFirst());
    return lessons.findBySubject(subjectId).stream()
        .sorted(Comparator.comparing(Lesson::createdAt).thenComparing(Lesson::id).reversed())
        .map(l ->
            new LessonCard(
                l.id(),
                l.title(),
                name,
                color,
                l.status(),
                l.durationMs(),
                l.lastPositionMs(),
                LessonCard.isDownloading(l)))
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
