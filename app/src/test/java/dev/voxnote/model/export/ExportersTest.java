package dev.voxnote.model.export;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Note;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Summary;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

/** PDF, DOCX, TXT and SRT of one lesson (ROADMAP §9.6). */
class ExportersTest {

  static final Instant WHEN = Instant.parse("2026-12-20T16:30:00Z");

  static ExportData data(int paragraphs) {
    Lesson lesson =
        new Lesson(
            7,
            1,
            "Clase 12 · Normalización",
            null,
            "/x/audio.m4a",
            "",
            754_000,
            "es",
            "es",
            "whisper-small",
            Device.CPU,
            LessonStatus.READY,
            0,
            WHEN,
            WHEN,
            null,
            null);
    List<Segment> segments = new java.util.ArrayList<>();
    segments.add(new Segment(1, 7, 0, 0, 4_200, "Bueno, hoy vamos a ver normalización.", false));
    segments.add(
        new Segment(
            2,
            7,
            1,
            4_200,
            14_000,
            "La primera forma normal pide que cada columna tenga valores atómicos: nada de listas"
                + " dentro de una celda & nada de <grupos> repetidos.",
            false));
    for (int i = 2; i < paragraphs; i++) {
      segments.add(
          new Segment(
              i + 1,
              7,
              i,
              i * 10_000L,
              i * 10_000L + 9_000,
              "Párrafo " + i + " sobre dependencias funcionales y claves candidatas en la tabla.",
              false));
    }
    Summary summary =
        new Summary(
            List.of(new Summary.TimedText("La 1FN exige valores atómicos.", 4_200)),
            List.of(new Summary.Term("Atómico", "Que no se puede dividir.", 4_200)),
            List.of(new Summary.TimedText("Leer el capítulo 7.", 0)));
    return new ExportData(
        lesson,
        "Bases de datos",
        segments,
        Optional.of(summary),
        List.of(new Note(1, 7, 4_200, "Preguntar por la 3FN", WHEN, WHEN)),
        List.of(new Bookmark(1, 7, 2L, 4_200, BookmarkTag.EXAM, WHEN)),
        ZoneId.of("America/Mexico_City"));
  }

  private static byte[] write(Exporter e, ExportData d) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    e.write(d, out);
    return out.toByteArray();
  }

  @Test
  void txtIsOnlyTheText() throws IOException {
    String txt = new String(write(new TxtExporter(), data(2)), StandardCharsets.UTF_8);
    String nl = System.lineSeparator();
    assertThat(txt)
        .startsWith("Bueno, hoy vamos a ver normalización." + nl + nl + "La primera forma")
        .doesNotContain("00:")
        .endsWith("repetidos." + nl);
  }

  @Test
  void srtHasNumberedCuesOfTwoShortLinesWithinTheParagraphTimes() throws IOException {
    String srt = new String(write(new SrtExporter(), data(2)), StandardCharsets.UTF_8);
    assertThat(srt).startsWith("1\r\n00:00:00,000 --> 00:00:04,200\r\nBueno, hoy vamos a ver");
    String[] cues = srt.split("\r\n\r\n");
    assertThat(cues.length).isGreaterThanOrEqualTo(3); // the long paragraph splits
    for (String cue : cues) {
      String[] lines = cue.split("\r\n");
      assertThat(lines.length).isBetween(3, 4); // number, times, 1–2 lines
      for (int i = 2; i < lines.length; i++) {
        assertThat(lines[i].length()).isLessThanOrEqualTo(SrtExporter.LINE);
      }
    }
    assertThat(cues[cues.length - 1]).contains("--> 00:00:14,000");
    assertThat(SrtExporter.stamp(3_723_456)).isEqualTo("01:02:03,456");
    // A 300 ms paragraph is stretched to be readable, up to where the next one starts.
    ExportData d = data(2);
    ExportData quick =
        new ExportData(
            d.lesson(),
            d.subjectName(),
            List.of(
                new Segment(1, 7, 0, 1_000, 1_300, "Sí.", false),
                new Segment(2, 7, 1, 1_500, 2_000, "Bien.", false),
                new Segment(3, 7, 2, 9_000, 9_100, "Fin.", false)),
            Optional.empty(),
            List.of(),
            List.of(),
            d.zone());
    String q = new String(write(new SrtExporter(), quick), StandardCharsets.UTF_8);
    assertThat(q)
        .contains("00:00:01,000 --> 00:00:01,500")
        .contains("00:00:01,500 --> 00:00:02,300")
        .contains("00:00:09,000 --> 00:00:09,800");
  }

  @Test
  void docxIsAValidPackageWithMinuteHeadings() throws IOException {
    byte[] docx = write(new DocxExporter(), data(40)); // 40 paragraphs: 0 to 6:30
    Map<String, String> parts = new HashMap<>();
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(docx))) {
      ZipEntry e;
      while ((e = zip.getNextEntry()) != null) {
        parts.put(e.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
      }
    }
    assertThat(parts)
        .containsKeys(
            "[Content_Types].xml",
            "_rels/.rels",
            "word/document.xml",
            "word/styles.xml",
            "word/_rels/document.xml.rels",
            "docProps/core.xml");
    String doc = parts.get("word/document.xml");
    assertThat(doc)
        .contains("Clase 12 · Normalización")
        .contains("Minuto 00:00 – 05:00")
        .contains("Minuto 05:00 – 10:00")
        .contains("nada de &lt;grupos&gt; repetidos")
        .contains("&amp; nada")
        .contains(">00:04  <");
    // Every part is well-formed XML.
    for (Map.Entry<String, String> p : parts.entrySet()) {
      try {
        javax.xml.parsers.DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(new ByteArrayInputStream(p.getValue().getBytes(StandardCharsets.UTF_8)));
      } catch (Exception ex) {
        throw new AssertionError(p.getKey() + " is not well-formed: " + ex.getMessage(), ex);
      }
    }
    // Same lesson, same bytes.
    assertThat(write(new DocxExporter(), data(40))).isEqualTo(docx);
  }

  @Test
  void pdfHasCoverSummaryNotesBookmarksAndTranscriptAcrossPages() throws IOException {
    byte[] pdf = write(new PdfExporter(), data(120));
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      assertThat(doc.getNumberOfPages()).isGreaterThan(1);
      assertThat(doc.getDocumentInformation().getTitle()).isEqualTo("Clase 12 · Normalización");
      String text = new PDFTextStripper().getText(doc);
      assertThat(text)
          .contains("BASES DE DATOS")
          .contains("Clase 12 · Normalización")
          .contains("20 de diciembre de 2026")
          .contains("Resumen")
          .contains("La 1FN exige valores atómicos.")
          .contains("Atómico: Que no se puede dividir.")
          .contains("Leer el capítulo 7.")
          .contains("Preguntar por la 3FN")
          .contains("Viene en el examen: La primera forma normal")
          .contains("Transcripción")
          .contains("19:50")
          .contains("Párrafo 119")
          .contains("página 2");
    }
  }

  @Test
  void pdfSkipsCharactersTheFontLacks() throws IOException {
    ExportData d = data(2);
    ExportData odd =
        new ExportData(
            d.lesson(),
            d.subjectName(),
            List.of(new Segment(1, 7, 0, 0, 1000, "Hola 🐱 mundo\tcon tab", false)),
            Optional.empty(),
            List.of(),
            List.of(),
            d.zone());
    try (PDDocument doc = Loader.loadPDF(write(new PdfExporter(), odd))) {
      assertThat(new PDFTextStripper().getText(doc)).contains("Hola").contains("mundo");
    }
  }
}
