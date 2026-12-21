package dev.voxnote.model.export;

/** What a lesson can be exported as (ROADMAP §9.6). */
public enum ExportFormat {
  PDF("PDF de apuntes", "pdf"),
  DOCX("Word (DOCX)", "docx"),
  TXT("Texto (TXT)", "txt"),
  SRT("Subtítulos (SRT)", "srt"),
  /** The transcript translated to Spanish (ADR-020). */
  TXT_SPANISH("Texto en español (TXT)", "txt"),
  /** Subtitles translated to Spanish (ADR-020). */
  SRT_SPANISH("Subtítulos en español (SRT)", "srt");

  private final String label;
  private final String extension;

  ExportFormat(String label, String extension) {
    this.label = label;
    this.extension = extension;
  }

  public String label() {
    return label;
  }

  public String extension() {
    return extension;
  }

  /** Whether it uses the Spanish translation instead of the original text. */
  public boolean translated() {
    return this == TXT_SPANISH || this == SRT_SPANISH;
  }
}
