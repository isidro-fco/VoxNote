package dev.voxnote.view.control;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javafx.beans.NamedArg;
import javafx.scene.Group;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/**
 * VoxNote's logo: the head of Issi's tabby cat, with sound waves for whiskers (ROADMAP §10.1).
 *
 * <p>The drawing is defined once, on a 64×64 grid, and is used both for the JavaFX node and for the
 * SVG files in {@code docs/design/logo/} ({@link #toSvg(Variant, boolean)}).
 */
public class CatLogo extends Region {

  /** Colour variants of the logo. */
  public enum Variant {
    /** Colour on chocolate: the app icon. */
    ON_CHOCOLATE,
    /** Colour on ivory. */
    ON_IVORY,
    /** Ivory on cinnamon. */
    MONO
  }

  private enum Role {
    BACKGROUND,
    FUR,
    STRIPE,
    INNER_EAR,
    MUZZLE,
    NOSE,
    EYE,
    PUPIL,
    BROW,
    MOUTH,
    WAVE
  }

  private record Part(Role role, String path, double strokeWidth) {
    boolean stroked() {
      return strokeWidth > 0;
    }
  }

  private static final double GRID = 64;

  private static final List<Part> PARTS =
      List.of(
          // Ears
          fill(Role.FUR, "M13 26 L17 7 L29 17 Z"),
          fill(Role.FUR, "M51 26 L47 7 L35 17 Z"),
          fill(Role.INNER_EAR, "M17 20 L19 12 L25 17 Z"),
          fill(Role.INNER_EAR, "M47 20 L45 12 L39 17 Z"),
          // Head
          fill(Role.FUR, ellipse(32, 34, 19, 17)),
          // Forehead stripes
          fill(Role.STRIPE, "M30.4 17.2 L32 25 L33.6 17.2 Z"),
          fill(Role.STRIPE, "M25.2 18.8 L27.9 24.6 L28.8 18.1 Z"),
          fill(Role.STRIPE, "M38.8 18.8 L36.1 24.6 L35.2 18.1 Z"),
          // Cheek stripes
          fill(Role.STRIPE, "M13.4 32.6 L20.5 34 L13.7 35.8 Z"),
          fill(Role.STRIPE, "M50.6 32.6 L43.5 34 L50.3 35.8 Z"),
          // Two-lobed muzzle
          fill(Role.MUZZLE, ellipse(28.4, 40.2, 5.2, 4.2)),
          fill(Role.MUZZLE, ellipse(35.6, 40.2, 5.2, 4.2)),
          // Almond eyes and pupils
          fill(Role.EYE, "M20.6 30.2 Q24.8 26.4 28.6 29.6 Q24.8 32.4 20.6 30.2 Z"),
          fill(Role.EYE, "M43.4 30.2 Q39.2 26.4 35.4 29.6 Q39.2 32.4 43.4 30.2 Z"),
          fill(Role.PUPIL, ellipse(25.1, 29.7, 1.0, 1.9)),
          fill(Role.PUPIL, ellipse(38.9, 29.7, 1.0, 1.9)),
          // The characteristic frown
          stroke(Role.BROW, "M20.2 26.2 L27.6 27.6", 1.5),
          stroke(Role.BROW, "M43.8 26.2 L36.4 27.6", 1.5),
          // Nose and mouth
          fill(Role.NOSE, "M29.4 35.4 L34.6 35.4 L32 38.6 Z"),
          stroke(Role.MOUTH, "M32 38.6 L32 40.2 M32 40.2 Q30.2 42.2 28.4 40.9", 1.0),
          stroke(Role.MOUTH, "M32 40.2 Q33.8 42.2 35.6 40.9", 1.0),
          // Whiskers as sound waves
          stroke(Role.WAVE, "M10.6 34.2 Q8.2 38 10.6 41.8", 1.8),
          stroke(Role.WAVE, "M6.8 31.6 Q2.8 38 6.8 44.4", 1.8),
          stroke(Role.WAVE, "M53.4 34.2 Q55.8 38 53.4 41.8", 1.8),
          stroke(Role.WAVE, "M57.2 31.6 Q61.2 38 57.2 44.4", 1.8));

  private static final Map<Variant, Map<Role, String>> PALETTES = new EnumMap<>(Variant.class);

  static {
    Map<Role, String> chocolate = new EnumMap<>(Role.class);
    chocolate.put(Role.BACKGROUND, "#43281A");
    chocolate.put(Role.FUR, "#E8A774");
    chocolate.put(Role.STRIPE, "#C9773F");
    chocolate.put(Role.INNER_EAR, "#D99A93");
    chocolate.put(Role.MUZZLE, "#F8EEE2");
    chocolate.put(Role.NOSE, "#D99A93");
    chocolate.put(Role.EYE, "#B5C4A1");
    chocolate.put(Role.PUPIL, "#2E1F16");
    chocolate.put(Role.BROW, "#43281A");
    chocolate.put(Role.MOUTH, "#43281A");
    chocolate.put(Role.WAVE, "#F0B07E");
    PALETTES.put(Variant.ON_CHOCOLATE, chocolate);

    Map<Role, String> ivory = new EnumMap<>(chocolate);
    ivory.put(Role.BACKGROUND, "#FFFAF3");
    ivory.put(Role.WAVE, "#A9541F");
    PALETTES.put(Variant.ON_IVORY, ivory);

    Map<Role, String> mono = new EnumMap<>(Role.class);
    for (Role role : Role.values()) {
      mono.put(role, "#A9541F");
    }
    mono.put(Role.FUR, "#FFFAF3");
    mono.put(Role.MUZZLE, "#FFFAF3");
    mono.put(Role.PUPIL, "#FFFAF3");
    mono.put(Role.WAVE, "#FFFAF3");
    PALETTES.put(Variant.MONO, mono);
  }

  private final Group drawing = new Group();
  private final double size;

  /** A logo with its background tile. */
  public CatLogo(@NamedArg("variant") Variant variant, @NamedArg("size") double size) {
    this(variant, size, true);
  }

  public CatLogo(
      @NamedArg("variant") Variant variant,
      @NamedArg("size") double size,
      @NamedArg("withBackground") boolean withBackground) {
    this.size = size;
    getStyleClass().add("cat-logo");
    Map<Role, String> palette = PALETTES.get(variant);
    if (withBackground) {
      SVGPath tile = new SVGPath();
      tile.setContent(roundedSquare());
      tile.setFill(Color.web(palette.get(Role.BACKGROUND)));
      drawing.getChildren().add(tile);
    }
    for (Part part : PARTS) {
      SVGPath shape = new SVGPath();
      shape.setContent(part.path());
      Color color = Color.web(palette.get(part.role()));
      if (part.stroked()) {
        shape.setFill(null);
        shape.setStroke(color);
        shape.setStrokeWidth(part.strokeWidth());
        shape.setStrokeLineCap(StrokeLineCap.ROUND);
        shape.setStrokeLineJoin(StrokeLineJoin.ROUND);
      } else {
        shape.setFill(color);
      }
      drawing.getChildren().add(shape);
    }
    drawing.setManaged(false);
    getChildren().add(drawing);
    setMinSize(size, size);
    setPrefSize(size, size);
    setMaxSize(size, size);
    // Give it its size up front, so a standalone logo (window icons, snapshots) is not 0×0.
    resize(size, size);
  }

  @Override
  protected void layoutChildren() {
    double scale = Math.min(getWidth(), getHeight()) / GRID;
    drawing.getTransforms().setAll(new javafx.scene.transform.Scale(scale, scale, 0, 0));
    drawing.setLayoutX(0);
    drawing.setLayoutY(0);
  }

  /** Nominal size in pixels. */
  public double getLogoSize() {
    return size;
  }

  /** The logo as a standalone SVG document. */
  public static String toSvg(Variant variant, boolean withBackground) {
    Map<Role, String> palette = PALETTES.get(variant);
    StringBuilder svg = new StringBuilder();
    svg.append(
        "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 64 64\" width=\"256\""
            + " height=\"256\">\n");
    svg.append("  <title>VoxNote</title>\n");
    if (withBackground) {
      svg.append(
          String.format(
              Locale.ROOT,
              "  <path d=\"%s\" fill=\"%s\"/>%n",
              roundedSquare(),
              palette.get(Role.BACKGROUND)));
    }
    for (Part part : PARTS) {
      String color = palette.get(part.role());
      if (part.stroked()) {
        svg.append(
            String.format(
                Locale.ROOT,
                "  <path d=\"%s\" fill=\"none\" stroke=\"%s\" stroke-width=\"%.1f\""
                    + " stroke-linecap=\"round\" stroke-linejoin=\"round\"/>%n",
                part.path(),
                color,
                part.strokeWidth()));
      } else {
        svg.append(
            String.format(Locale.ROOT, "  <path d=\"%s\" fill=\"%s\"/>%n", part.path(), color));
      }
    }
    svg.append("</svg>\n");
    return svg.toString();
  }

  private static Part fill(Role role, String path) {
    return new Part(role, path, 0);
  }

  private static Part stroke(Role role, String path, double width) {
    return new Part(role, path, width);
  }

  private static String ellipse(double cx, double cy, double rx, double ry) {
    return String.format(
        Locale.ROOT,
        "M%.2f %.2f a%.2f %.2f 0 1 0 %.2f 0 a%.2f %.2f 0 1 0 %.2f 0 Z",
        cx - rx,
        cy,
        rx,
        ry,
        2 * rx,
        rx,
        ry,
        -2 * rx);
  }

  private static String roundedSquare() {
    return "M14 0 H50 Q64 0 64 14 V50 Q64 64 50 64 H14 Q0 64 0 50 V14 Q0 0 14 0 Z";
  }
}
