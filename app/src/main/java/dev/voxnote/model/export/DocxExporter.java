package dev.voxnote.model.export;

import dev.voxnote.model.domain.Segment;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The full transcript as an editable Word document, with a heading every five minutes and the
 * minute of each paragraph (ROADMAP §9.6). Written as plain Office Open XML (ADR-017): a handful of
 * fixed parts, no extra library.
 */
public final class DocxExporter implements Exporter {

  /** A heading every 5 minutes keeps long classes easy to scan in Word's navigation pane. */
  static final long SECTION_MS = 5 * 60_000;

  @Override
  public void write(ExportData data, OutputStream out) throws IOException {
    ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8);
    // Fixed entry times: the same lesson always gives the same bytes.
    put(zip, "[Content_Types].xml", CONTENT_TYPES);
    put(zip, "_rels/.rels", RELS);
    put(zip, "word/_rels/document.xml.rels", DOC_RELS);
    put(zip, "word/styles.xml", STYLES);
    put(zip, "docProps/core.xml", core(data));
    put(zip, "word/document.xml", document(data));
    zip.finish();
  }

  private static void put(ZipOutputStream zip, String name, String xml) throws IOException {
    ZipEntry e = new ZipEntry(name);
    e.setTime(315_532_800_000L); // 1980-01-01, the zip epoch
    zip.putNextEntry(e);
    zip.write(xml.getBytes(StandardCharsets.UTF_8));
    zip.closeEntry();
  }

  static String document(ExportData data) {
    StringBuilder body = new StringBuilder();
    body.append(paragraph("Title", run(data.lesson().title())));
    String meta =
        data.subjectName()
            + " · "
            + data.date()
            + (data.lesson().durationMs() > 0
                ? " · " + ExportData.time(data.lesson().durationMs())
                : "");
    body.append(paragraph("Subtitle", run(meta)));
    long section = -1;
    for (Segment s : data.segments()) {
      long at = s.startMs() / SECTION_MS;
      if (at != section) {
        section = at;
        body.append(
            paragraph(
                "Heading2",
                run(
                    "Minuto "
                        + ExportData.time(at * SECTION_MS)
                        + " – "
                        + ExportData.time((at + 1) * SECTION_MS))));
      }
      body.append(
          paragraph(
              null,
              "<w:r><w:rPr><w:rStyle w:val=\"Minute\"/></w:rPr><w:t xml:space=\"preserve\">"
                  + ExportData.time(s.startMs())
                  + "  </w:t></w:r>"
                  + run(s.text().strip())));
    }
    return """
    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">\
    <w:body>%s<w:sectPr><w:pgSz w:w="12240" w:h="15840"/>\
    <w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440" w:header="708" \
    w:footer="708" w:gutter="0"/></w:sectPr></w:body></w:document>\
    """
        .formatted(body);
  }

  private static String paragraph(String style, String runs) {
    String props = style == null ? "" : "<w:pPr><w:pStyle w:val=\"" + style + "\"/></w:pPr>";
    return "<w:p>" + props + runs + "</w:p>";
  }

  private static String run(String text) {
    return "<w:r><w:t xml:space=\"preserve\">" + escape(text) + "</w:t></w:r>";
  }

  /** XML text; control characters Word refuses are dropped. */
  static String escape(String text) {
    StringBuilder b = new StringBuilder(text.length());
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      switch (c) {
        case '&' -> b.append("&amp;");
        case '<' -> b.append("&lt;");
        case '>' -> b.append("&gt;");
        case '"' -> b.append("&quot;");
        default -> {
          if (c >= 0x20 || c == '\t') {
            b.append(c);
          }
        }
      }
    }
    return b.toString();
  }

  private static String core(ExportData data) {
    String when = Instant.ofEpochSecond(data.when().getEpochSecond()).toString();
    return """
    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
    <cp:coreProperties \
    xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" \
    xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" \
    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">\
    <dc:title>%s</dc:title><dc:subject>%s</dc:subject><dc:creator>VoxNote</dc:creator>\
    <dc:language>es-MX</dc:language>\
    <dcterms:created xsi:type="dcterms:W3CDTF">%s</dcterms:created></cp:coreProperties>\
    """
        .formatted(escape(data.lesson().title()), escape(data.subjectName()), when);
  }

  private static final String CONTENT_TYPES =
      """
      <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">\
      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>\
      <Default Extension="xml" ContentType="application/xml"/>\
      <Override PartName="/word/document.xml" \
      ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>\
      <Override PartName="/word/styles.xml" \
      ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>\
      <Override PartName="/docProps/core.xml" \
      ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>\
      """;

  private static final String RELS =
      """
      <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">\
      <Relationship Id="rId1" \
      Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" \
      Target="word/document.xml"/>\
      <Relationship Id="rId2" \
      Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" \
      Target="docProps/core.xml"/></Relationships>\
      """;

  private static final String DOC_RELS =
      """
      <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">\
      <Relationship Id="rId1" \
      Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" \
      Target="styles.xml"/></Relationships>\
      """;

  /** Calibri-free styles: Word substitutes fonts it lacks, so only sizes and colors matter. */
  private static final String STYLES =
      """
      <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">\
      <w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Plus Jakarta Sans" \
      w:hAnsi="Plus Jakarta Sans" w:cs="Plus Jakarta Sans"/><w:sz w:val="22"/>\
      <w:lang w:val="es-MX"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr>\
      <w:spacing w:after="160" w:line="300" w:lineRule="auto"/></w:pPr></w:pPrDefault>\
      </w:docDefaults>\
      <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/>\
      <w:qFormat/></w:style>\
      <w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/>\
      <w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/>\
      <w:pPr><w:spacing w:after="80"/></w:pPr><w:rPr><w:b/><w:color w:val="2E1F16"/>\
      <w:sz w:val="44"/></w:rPr></w:style>\
      <w:style w:type="paragraph" w:styleId="Subtitle"><w:name w:val="Subtitle"/>\
      <w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/>\
      <w:pPr><w:spacing w:after="360"/></w:pPr><w:rPr><w:color w:val="6E5848"/></w:rPr></w:style>\
      <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/>\
      <w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/>\
      <w:pPr><w:keepNext/><w:spacing w:before="320" w:after="120"/><w:outlineLvl w:val="1"/>\
      </w:pPr><w:rPr><w:b/><w:color w:val="A9541F"/><w:sz w:val="28"/></w:rPr></w:style>\
      <w:style w:type="character" w:styleId="Minute"><w:name w:val="Minuto"/>\
      <w:rPr><w:b/><w:color w:val="4F6A43"/><w:sz w:val="20"/></w:rPr></w:style>\
      </w:styles>\
      """;
}
