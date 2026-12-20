package dev.voxnote.view.control;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.testing.Fx;
import dev.voxnote.testing.Png;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Locale;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Renders the logo variants and app icon sizes into build/logo (ROADMAP §10.1). */
class CatLogoTest {

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  @Test
  void rendersEveryVariantAndIconSize() throws Exception {
    Fx.run(() -> {
      SnapshotParameters params = new SnapshotParameters();
      params.setFill(Color.TRANSPARENT);
      try {
        for (CatLogo.Variant variant : CatLogo.Variant.values()) {
          for (int size : new int[] {16, 32, 48, 256}) {
            WritableImage image = new CatLogo(variant, size).snapshot(params, null);
            assertThat(image.getWidth()).isEqualTo(size);
            String name =
                "voxnote-" + variant.name().toLowerCase(Locale.ROOT) + "-" + size + ".png";
            Png.write(image, Path.of("build/logo", name));
          }
        }
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    });
  }

  @Test
  void svgUsesOnlyPaletteColours() {
    String svg = CatLogo.toSvg(CatLogo.Variant.ON_CHOCOLATE, true);
    assertThat(svg).startsWith("<svg").contains("#43281A").contains("#E8A774");
    assertThat(svg.toUpperCase(Locale.ROOT)).doesNotContain("#FFFFFF");
  }
}
