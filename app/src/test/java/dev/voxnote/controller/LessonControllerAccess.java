package dev.voxnote.controller;

import dev.voxnote.model.export.ExportFormat;
import java.nio.file.Path;

/** Exposes the lesson screen's export to tests in other packages. */
public final class LessonControllerAccess {

  private LessonControllerAccess() {}

  /** Exports the open lesson as if the user chose {@code target} in the save dialog. */
  public static void export(Navigator navigator, ExportFormat format, Path target) {
    LessonController c = navigator.lessonController();
    c.setSaveDialog((owner, f, suggested) -> target);
    c.export(format);
  }
}
