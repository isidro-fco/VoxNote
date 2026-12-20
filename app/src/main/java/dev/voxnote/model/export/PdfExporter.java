package dev.voxnote.model.export;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.Note;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Summary;
import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

/**
 * "PDF de apuntes" (ROADMAP §9.6): cover with subject, class and date; summary, terms and homework;
 * notes; bookmarks; and the transcript with its minutes. Letter size, the app's fonts embedded.
 */
public final class PdfExporter implements Exporter {

  private static final float MARGIN = 56;
  private static final float WIDTH = PDRectangle.LETTER.getWidth() - 2 * MARGIN;
  private static final float MINUTE_COLUMN = 48;

  static final Color INK = new Color(0x2E1F16);
  static final Color MUTED = new Color(0x6E5848);
  static final Color CINNAMON = new Color(0xA9541F);
  static final Color SAGE = new Color(0x4F6A43);
  static final Color EXAM = new Color(0x92400E);
  static final Color SAND = new Color(0xE9D5C0);

  @Override
  public void write(ExportData data, OutputStream out) throws IOException {
    try (PDDocument doc = new PDDocument()) {
      Writer w = new Writer(doc);
      info(doc, data);
      cover(w, data);
      data.summary().ifPresent(s -> summary(w, s));
      if (!data.notes().isEmpty()) {
        w.heading("Mis notas");
        for (Note n : data.notes()) {
          w.timed(n.atMs(), n.text(), w.regular, INK);
        }
      }
      if (!data.bookmarks().isEmpty()) {
        w.heading("Marcadores");
        for (Bookmark b : data.bookmarks()) {
          String text = ExportData.label(b.tag()) + ": " + data.textAt(b);
          w.timed(b.atMs(), text, w.regular, b.tag() == BookmarkTag.EXAM ? EXAM : INK);
        }
      }
      w.heading("Transcripción");
      for (Segment s : data.segments()) {
        w.timed(s.startMs(), s.text().strip(), w.regular, INK);
      }
      w.finish();
      doc.save(out);
    }
  }

  private static void info(PDDocument doc, ExportData data) {
    PDDocumentInformation info = doc.getDocumentInformation();
    info.setTitle(data.lesson().title());
    info.setSubject(data.subjectName());
    info.setCreator("VoxNote");
    // Fixed dates (the class's own) keep the same lesson giving the same file.
    Calendar when = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
    when.setTimeInMillis(data.when().toEpochMilli());
    info.setCreationDate(when);
    info.setModificationDate(when);
  }

  private static void cover(Writer w, ExportData data) {
    w.line(data.subjectName().toUpperCase(java.util.Locale.ROOT), w.bold, 10, CINNAMON, 0);
    w.space(6);
    w.paragraph(data.lesson().title(), w.bold, 24, INK, 0, 30);
    w.space(4);
    String meta =
        data.date()
            + (data.lesson().durationMs() > 0
                ? " · " + ExportData.time(data.lesson().durationMs()) + " de audio"
                : "");
    w.line(meta, w.regular, 11, MUTED, 0);
    w.space(10);
    w.rule();
  }

  private static void summary(Writer w, Summary s) {
    w.heading("Resumen");
    for (Summary.TimedText p : s.points()) {
      w.timed(p.atMs(), p.text(), w.regular, INK);
    }
    if (!s.terms().isEmpty()) {
      w.heading("Términos");
      for (Summary.Term t : s.terms()) {
        w.timed(t.atMs(), t.term() + ": " + t.definition(), w.regular, INK);
      }
    }
    if (!s.homework().isEmpty()) {
      w.heading("Tareas y avisos");
      for (Summary.TimedText h : s.homework()) {
        w.timed(h.atMs(), h.text(), w.regular, INK);
      }
    }
  }

  /** A tiny flowing-text layout: lines go down the page and a new page starts when full. */
  private static final class Writer {
    final PDDocument doc;
    final PDFont regular;
    final PDFont bold;
    final PDFont mono;
    PDPage page;
    PDPageContentStream content;
    float y;
    int pages;

    Writer(PDDocument doc) {
      this.doc = doc;
      this.regular = font(doc, "PlusJakartaSans-Regular.ttf");
      this.bold = font(doc, "PlusJakartaSans-Bold.ttf");
      this.mono = font(doc, "JetBrainsMono-Medium.ttf");
      newPage();
    }

    private static PDFont font(PDDocument doc, String file) {
      try (InputStream in = PdfExporter.class.getResourceAsStream("/dev/voxnote/fonts/" + file)) {
        if (in == null) {
          throw new IllegalStateException("Missing font " + file);
        }
        return PDType0Font.load(doc, in, true);
      } catch (IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
    }

    void newPage() {
      try {
        if (content != null) {
          footer();
          content.close();
        }
        page = new PDPage(PDRectangle.LETTER);
        doc.addPage(page);
        content = new PDPageContentStream(doc, page);
        pages++;
        y = page.getMediaBox().getHeight() - MARGIN;
      } catch (IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
    }

    private void footer() throws IOException {
      text("VoxNote · página " + pages, regular, 8, MUTED, MARGIN, MARGIN / 2);
    }

    void finish() throws IOException {
      footer();
      content.close();
      content = null;
    }

    void ensure(float height) {
      if (y - height < MARGIN) {
        newPage();
      }
    }

    void space(float points) {
      y -= points;
    }

    void rule() {
      try {
        content.setStrokingColor(SAND);
        content.setLineWidth(1);
        content.moveTo(MARGIN, y);
        content.lineTo(MARGIN + WIDTH, y);
        content.stroke();
      } catch (IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
      y -= 14;
    }

    void heading(String title) {
      ensure(60); // never a heading alone at the foot of a page
      space(14);
      line(title, bold, 15, CINNAMON, 0);
      space(6);
    }

    void line(String s, PDFont font, float size, Color color, float indent) {
      paragraph(s, font, size, color, indent, size * 1.4f);
    }

    void paragraph(String s, PDFont font, float size, Color color, float indent, float leading) {
      for (String l : wrap(s, font, size, WIDTH - indent)) {
        ensure(leading);
        y -= leading;
        try {
          text(l, font, size, color, MARGIN + indent, y + leading * 0.25f);
        } catch (IOException e) {
          throw new java.io.UncheckedIOException(e);
        }
      }
    }

    /** "12:34 text…", the minute in sage and the text hanging after it. */
    void timed(long atMs, String s, PDFont font, Color color) {
      float size = 10.5f;
      float leading = 15;
      List<String> lines = wrap(s, font, size, WIDTH - MINUTE_COLUMN);
      ensure(leading * Math.min(lines.size(), 2));
      boolean first = true;
      for (String l : lines) {
        ensure(leading);
        y -= leading;
        try {
          if (first) {
            text(ExportData.time(atMs), mono, 9, SAGE, MARGIN, y + 4);
            first = false;
          }
          text(l, font, size, color, MARGIN + MINUTE_COLUMN, y + 4);
        } catch (IOException e) {
          throw new java.io.UncheckedIOException(e);
        }
      }
      y -= 5;
    }

    private void text(String s, PDFont font, float size, Color color, float x, float baseline)
        throws IOException {
      content.beginText();
      content.setFont(font, size);
      content.setNonStrokingColor(color);
      content.newLineAtOffset(x, baseline);
      content.showText(printable(font, s));
      content.endText();
    }

    static List<String> wrap(String text, PDFont font, float size, float width) {
      List<String> lines = new ArrayList<>();
      StringBuilder line = new StringBuilder();
      for (String word : text.strip().split("\\s+")) {
        if (word.isEmpty()) {
          continue;
        }
        String candidate = line.isEmpty() ? word : line + " " + word;
        if (!line.isEmpty() && width(font, candidate, size) > width) {
          lines.add(line.toString());
          line.setLength(0);
          line.append(word);
        } else {
          line.setLength(0);
          line.append(candidate);
        }
      }
      if (!line.isEmpty()) {
        lines.add(line.toString());
      }
      return lines;
    }

    private static float width(PDFont font, String s, float size) {
      try {
        return font.getStringWidth(printable(font, s)) / 1000 * size;
      } catch (IOException e) {
        return s.length() * size * 0.55f;
      }
    }

    /** Drops characters the embedded font has no glyph for (rare symbols, emoji). */
    static String printable(PDFont font, String s) {
      StringBuilder b = new StringBuilder(s.length());
      s.codePoints()
          .forEach(cp -> {
            String c = new String(Character.toChars(cp));
            try {
              font.encode(c);
              b.append(c);
            } catch (IOException | IllegalArgumentException e) {
              b.append(cp == '\t' ? " " : "");
            }
          });
      return b.toString();
    }
  }
}
