package dev.voxnote.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Design rules that can be checked statically (ROADMAP §10.2, §10.8). */
class StyleRulesTest {

  private static final Path RESOURCES = Path.of("src/main/resources/dev/voxnote");
  private static final Pattern PURE_WHITE =
      Pattern.compile(
          "(?i)#fff\\b|#ffffff\\b|\\bwhite\\b|rgb\\(\\s*255\\s*,\\s*255\\s*,\\s*255\\s*\\)");

  @Test
  void noPureWhiteInStylesheetsOrFxml() throws IOException {
    for (Path file : files("css", ".css")) {
      assertThat(PURE_WHITE.matcher(Files.readString(file)).find())
          .as("pure white in %s", file)
          .isFalse();
    }
    for (Path file : files("fxml", ".fxml")) {
      assertThat(PURE_WHITE.matcher(Files.readString(file)).find())
          .as("pure white in %s", file)
          .isFalse();
    }
  }

  @Test
  void screensUseTheBootstrapGridWithoutFixedColumnWidths() throws IOException {
    for (Path file : files("fxml", ".fxml")) {
      String fxml = Files.readString(file);
      if (file.getFileName().toString().equals("main.fxml")) {
        continue; // the window shell; its screens come through fx:include
      }
      assertThat(fxml).as("%s must use BsContainer/BsRow/BsCol", file).contains("<BsRow");
      assertThat(Pattern.compile("<BsCol[^>]*prefWidth=").matcher(fxml).find())
          .as("fixed width on a column in %s", file)
          .isFalse();
    }
  }

  @Test
  void tokensDefineTheWholePalette() throws IOException {
    String tokens = Files.readString(RESOURCES.resolve("css/tokens.css"));
    for (String token :
        List.of(
            "-vx-ginger: #E8A774",
            "-vx-tabby: #C9773F",
            "-vx-cinnamon: #A9541F",
            "-vx-cinnamon-dark: #8A4317",
            "-vx-ginger-light: #F0B07E",
            "-vx-chocolate: #43281A",
            "-vx-chocolate-2: #5C3B28",
            "-vx-ink: #2E1F16",
            "-vx-ink-2: #4A372B",
            "-vx-muted: #6E5848",
            "-vx-cream: #F8EEE2",
            "-vx-ivory: #FFFAF3",
            "-vx-peach: #FCE3C8",
            "-vx-sand: #E9D5C0",
            "-vx-sage: #B5C4A1",
            "-vx-sage-dark: #4F6A43",
            "-vx-nose: #D99A93",
            "-vx-rec: #E5675B",
            "-vx-exam-bg: #FEF3C7",
            "-vx-exam-fg: #92400E")) {
      assertThat(tokens).contains(token);
    }
  }

  private static List<Path> files(String dir, String extension) throws IOException {
    try (Stream<Path> stream = Files.list(RESOURCES.resolve(dir))) {
      return stream.filter(p -> p.toString().endsWith(extension)).toList();
    }
  }
}
