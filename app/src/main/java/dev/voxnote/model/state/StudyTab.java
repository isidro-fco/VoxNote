package dev.voxnote.model.state;

/** Tabs of the study panel on the lesson screen (ROADMAP §10.5). */
public enum StudyTab {
  SUMMARY("Resumen"),
  NOTES("Mis notas"),
  REVIEW("Repaso");

  private final String label;

  StudyTab(String label) {
    this.label = label;
  }

  public String label() {
    return label;
  }
}
