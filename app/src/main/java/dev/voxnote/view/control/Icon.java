package dev.voxnote.view.control;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.FillRule;
import javafx.scene.shape.SVGPath;

/**
 * A monochrome icon drawn from a 24×24 SVG path. Colour it from CSS with {@code -fx-fill} on the
 * {@code .icon-shape} child, or let it inherit through the {@code icon} style class.
 *
 * <pre>{@code <Icon glyph="HOME" size="18"/>}</pre>
 */
public class Icon extends StackPane {

  /** Glyphs used by VoxNote. Paths are original, on a 24×24 grid. */
  public enum Glyph {
    HOME("M3 11 12 3l9 8v10h-7v-6h-4v6H3z"),
    BOOKMARK("M6 3h12v18l-6-5-6 5z"),
    SEARCH(
        "M10 3a7 7 0 1 1 0 14a7 7 0 1 1 0-14zm0 2a5 5 0 1 0 0 10a5 5 0 1 0 0-10z"
            + "m4.6 10.2 1.4-1.4 5.5 5.5-1.4 1.4z"),
    SETTINGS(
        "M4 6h9v2H4zm13 0h3v2h-3zm-3-2h3v6h-3zM4 16h3v2H4zm7 0h9v2h-9zM7 14h3v6H7z"
            + "M4 11h3v2H4zm7 0h9v2h-9z"),
    PLUS("M11 4h2v7h7v2h-7v7h-2v-7H4v-2h7z"),
    MENU("M3 6h18v2H3zm0 5h18v2H3zm0 5h18v2H3z"),
    MIC(
        "M9 3h6v9a3 3 0 0 1-6 0zM5 11h2a5 5 0 0 0 10 0h2a7 7 0 0 1-6 6.9V21h-2v-3.1A7 7 0 0 1"
            + " 5 11z"),
    LOCK("M7 10V8a5 5 0 0 1 10 0v2h2v11H5V10zm2 0h6V8a3 3 0 0 0-6 0z"),
    FOLDER("M3 5h7l2 2h9v12H3z");

    private final String path;

    Glyph(String path) {
      this.path = path;
    }

    public String path() {
      return path;
    }
  }

  private final SVGPath shape = new SVGPath();
  private final ObjectProperty<Glyph> glyph = new SimpleObjectProperty<>(this, "glyph");
  private final DoubleProperty size = new SimpleDoubleProperty(this, "size", 18);

  public Icon() {
    getStyleClass().add("icon");
    shape.getStyleClass().add("icon-shape");
    shape.setFillRule(FillRule.EVEN_ODD);
    getChildren().add(shape);
    glyph.addListener((obs, old, g) -> shape.setContent(g == null ? "" : g.path()));
    size.addListener(obs -> rescale());
    setMouseTransparent(true);
    rescale();
  }

  public Icon(Glyph glyph, double size) {
    this();
    setGlyph(glyph);
    setSize(size);
  }

  public ObjectProperty<Glyph> glyphProperty() {
    return glyph;
  }

  public Glyph getGlyph() {
    return glyph.get();
  }

  public void setGlyph(Glyph value) {
    glyph.set(value);
  }

  public DoubleProperty sizeProperty() {
    return size;
  }

  public double getSize() {
    return size.get();
  }

  public void setSize(double value) {
    size.set(value);
  }

  private void rescale() {
    double s = getSize() / 24.0;
    shape.setScaleX(s);
    shape.setScaleY(s);
    setMinSize(getSize(), getSize());
    setPrefSize(getSize(), getSize());
    setMaxSize(getSize(), getSize());
  }
}
