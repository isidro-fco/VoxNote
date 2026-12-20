package dev.voxnote.model.service;

import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.repository.SubjectRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Subjects: create, rename, recolor, delete, list (ROADMAP §5.6). */
public final class SubjectService {

  public static final int MAX_NAME = 60;

  private final SubjectRepository subjects;

  public SubjectService(SubjectRepository subjects) {
    this.subjects = subjects;
  }

  public List<Subject> list() {
    return subjects.findAll();
  }

  /** Creates a subject with the first palette colour not in use yet. */
  public Subject create(String name) {
    String clean = validName(name, 0);
    Set<String> used = new HashSet<>();
    List<Subject> all = subjects.findAll();
    all.forEach(s -> used.add(s.color().toUpperCase(Locale.ROOT)));
    String color =
        Subject.PALETTE.stream()
            .filter(c -> !used.contains(c))
            .findFirst()
            .orElse(Subject.PALETTE.get(all.size() % Subject.PALETTE.size()));
    return subjects.create(clean, color);
  }

  /** The subject named {@code name} (ignoring case), creating it if needed. */
  public Subject findOrCreate(String name) {
    String clean = name == null ? "" : name.strip();
    return list().stream()
        .filter(s -> s.name().equalsIgnoreCase(clean))
        .findFirst()
        .orElseGet(() -> create(clean));
  }

  public void rename(long id, String name) {
    subjects.rename(id, validName(name, id));
  }

  public void recolor(long id, String color) {
    if (!Subject.PALETTE.contains(color.toUpperCase(Locale.ROOT))) {
      throw new IllegalArgumentException("Ese color no está en la paleta");
    }
    subjects.recolor(id, color.toUpperCase(Locale.ROOT));
  }

  /** Deletes the subject with all its lessons. */
  public void delete(long id) {
    subjects.delete(id);
  }

  private String validName(String name, long exceptId) {
    String clean = name == null ? "" : name.strip().replaceAll("\\s+", " ");
    if (clean.isEmpty()) {
      throw new IllegalArgumentException("Escribe un nombre para la materia");
    }
    if (clean.length() > MAX_NAME) {
      throw new IllegalArgumentException("El nombre puede tener hasta " + MAX_NAME + " caracteres");
    }
    boolean taken =
        subjects.findAll().stream()
            .anyMatch(s -> s.id() != exceptId && s.name().equalsIgnoreCase(clean));
    if (taken) {
      throw new IllegalArgumentException("Ya tienes una materia llamada “" + clean + "”");
    }
    return clean;
  }
}
