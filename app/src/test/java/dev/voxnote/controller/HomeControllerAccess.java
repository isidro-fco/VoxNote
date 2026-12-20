package dev.voxnote.controller;

import dev.voxnote.model.state.ExamReminder;
import java.util.List;

/** Exposes package-private helpers of the home controller to tests in other packages. */
public final class HomeControllerAccess {

  private HomeControllerAccess() {}

  public static String examMessage(List<ExamReminder> exams) {
    return HomeController.examMessage(exams);
  }
}
