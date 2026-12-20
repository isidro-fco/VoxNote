package dev.voxnote.model.service;

import dev.voxnote.model.domain.Note;
import dev.voxnote.model.repository.NoteRepository;
import java.util.List;

/** The student's notes, each anchored to a minute of the lesson. */
public final class NoteService {

  /** Longest note accepted, in characters. */
  public static final int MAX_LENGTH = 2000;

  private final NoteRepository notes;

  public NoteService(NoteRepository notes) {
    this.notes = notes;
  }

  public List<Note> list(long lessonId) {
    return notes.findByLesson(lessonId);
  }

  public Note add(long lessonId, long atMs, String text) {
    return notes.insert(lessonId, Math.max(0, atMs), clean(text));
  }

  public Note update(long noteId, String text) {
    notes.updateText(noteId, clean(text));
    return notes.findById(noteId).orElseThrow();
  }

  public void delete(long noteId) {
    notes.delete(noteId);
  }

  static String clean(String text) {
    String t = text == null ? "" : text.strip();
    if (t.isEmpty()) {
      throw new IllegalArgumentException("La nota está vacía.");
    }
    if (t.length() > MAX_LENGTH) {
      throw new IllegalArgumentException(
          "La nota es muy larga (máximo " + MAX_LENGTH + " caracteres).");
    }
    return t;
  }
}
