package dev.voxnote.model.export;

/** What a lesson can be exported as (ROADMAP §9.6). */
public enum ExportFormat {
  PDF("PDF de apuntes", "pdf"),
  DOCX("Word (DOCX)", "docx"),
  TXT("Texto (TXT)", "txt"),
  SRT("Subtítulos (SRT)", "srt");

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
}
