package dev.voxnote.view;

import dev.voxnote.view.control.CatLogo;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import org.kordamp.bootstrapfx.BootstrapFX;

/** Loads the bundled fonts and applies VoxNote's stylesheets (ROADMAP §10). */
public final class Theme {

  /** Stylesheets in load order: Bootstrap first, then the cat theme on top. */
  static final List<String> STYLESHEETS =
      List.of("tokens.css", "bootstrap-theme.css", "components.css", "screens.css");

  private static final List<String> FONTS =
      List.of(
          "PlusJakartaSans-Regular.ttf",
          "PlusJakartaSans-Medium.ttf",
          "PlusJakartaSans-SemiBold.ttf",
          "PlusJakartaSans-Bold.ttf",
          "PlusJakartaSans-ExtraBold.ttf",
          "JetBrainsMono-Medium.ttf",
          "JetBrainsMono-Bold.ttf");

  private static boolean fontsLoaded;

  private Theme() {}

  /** Registers the bundled fonts once. Safe to call repeatedly. */
  public static synchronized void loadFonts() {
    if (fontsLoaded) {
      return;
    }
    for (String file : FONTS) {
      URL url = resource("fonts/" + file);
      Font.loadFont(url.toExternalForm(), 13);
    }
    fontsLoaded = true;
  }

  /** Adds BootstrapFX and the VoxNote stylesheets to {@code scene}, in order. */
  public static void apply(Scene scene) {
    List<String> sheets = new ArrayList<>();
    sheets.add(BootstrapFX.bootstrapFXStylesheet());
    for (String name : STYLESHEETS) {
      sheets.add(resource("css/" + name).toExternalForm());
    }
    scene.getStylesheets().setAll(sheets);
  }

  /** Window icons rendered from the cat logo. Must run on the JavaFX thread. */
  public static List<Image> appIcons() {
    List<Image> icons = new ArrayList<>();
    SnapshotParameters params = new SnapshotParameters();
    params.setFill(Color.TRANSPARENT);
    for (int size : new int[] {16, 32, 48, 256}) {
      CatLogo logo = new CatLogo(CatLogo.Variant.ON_CHOCOLATE, size);
      icons.add(logo.snapshot(params, null));
    }
    return icons;
  }

  private static URL resource(String path) {
    return Objects.requireNonNull(
        Theme.class.getResource("/dev/voxnote/" + path), () -> "Missing resource " + path);
  }
}
