package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.testing.Fx;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the main window at the six responsive test widths into {@code build/screens/} for the
 * design review (ROADMAP §10.8).
 */
class ScreenshotsTest {

  private static final Path OUT = Path.of("build/screens");

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void mainWindow(int width) throws Exception {
    Path file =
        Fx.call(
            () -> {
              try {
                Scene scene = VoxNoteApp.createMainScene(AppContext.create(), width, 800);
                scene.getRoot().applyCss();
                scene.getRoot().layout();
                return write(scene.snapshot(null), "main-" + width + ".png");
              } catch (IOException e) {
                throw new UncheckedIOException(e);
              }
            });
    assertThat(file).exists();
  }

  private static Path write(WritableImage image, String name) throws IOException {
    int w = (int) image.getWidth();
    int h = (int) image.getHeight();
    BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    PixelReader reader = image.getPixelReader();
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        out.setRGB(x, y, reader.getArgb(x, y));
      }
    }
    Files.createDirectories(OUT);
    Path file = OUT.resolve(name);
    ImageIO.write(out, "png", file.toFile());
    return file;
  }
}
