package dev.voxnote.controller;

import dev.voxnote.model.export.ExportFormat;
import java.nio.file.Path;

/** Exposes the lesson screen's export to tests in other packages. */
public final class LessonControllerAccess {

  private LessonControllerAccess() {}

  /** Renames the open class as if typed in the dialog. */
  public static void rename(Navigator navigator, String title) {
    navigator.lessonController().doRename(title);
  }

  /** Adds a paragraph below {@code after}, as if typed in the dialog. */
  public static void addBelow(
      Navigator navigator, dev.voxnote.model.domain.Segment after, String text) {
    navigator.lessonController().doAddBelow(after, text);
  }

  /** Deletes the open class, as if confirmed. */
  public static void delete(Navigator navigator) {
    navigator.lessonController().doDelete();
  }

  /** Exports the open lesson as if the user chose {@code target} in the save dialog. */
  public static void export(Navigator navigator, ExportFormat format, Path target) {
    LessonController c = navigator.lessonController();
    c.setSaveDialog((owner, f, suggested) -> target);
    c.export(format);
  }
}
