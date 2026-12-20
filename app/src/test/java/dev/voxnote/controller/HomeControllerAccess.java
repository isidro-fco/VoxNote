package dev.voxnote.controller;

import dev.voxnote.model.state.ExamReminder;
import java.util.List;

/** Exposes package-private helpers of the home controller to tests in other packages. */
public final class HomeControllerAccess {

  private HomeControllerAccess() {}

  public static String examMessage(List<ExamReminder> exams) {
    return HomeController.examMessage(exams);
  }

  /** Starts a recording as if the dialog was accepted. */
  public static void record(Navigator navigator, String subject, String language) {
    navigator.withHome(
        h -> h.doRecord(new dev.voxnote.view.dialog.ImportDialog.Choice(subject, language)));
  }
}
