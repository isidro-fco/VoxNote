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
    FOLDER("M3 5h7l2 2h9v12H3z"),
    PLAY("M7 4v16l13-8z"),
    PAUSE("M6 4h4v16H6zm8 0h4v16h-4z"),
    BACK("M11 6v12l-8-6zm9 0v12l-8-6z"),
    FORWARD("M4 6v12l8-6zm9 0v12l8-6z"),
    BOOKMARK_OUTLINE("M6 3h12v18l-6-5-6 5zm2 2v11.7l4-3.3 4 3.3V5z"),
    NOTE("M5 3h10l4 4v14H5zm2 2v14h10V8h-3V5zm2 6h6v2H9zm0 4h6v2H9z"),
    TRASH("M9 3h6v2h5v2H4V5h5zM6 9h12l-1 12H7zm4 2v8h1v-8zm3 0v8h1v-8z"),
    EXPORT("M11 3h2v10.2l3.6-3.6 1.4 1.4-6 6-6-6 1.4-1.4 3.6 3.6zM4 19h16v2H4z"),
    CHEVRON_RIGHT("M9 5l7 7-7 7-1.4-1.4 5.6-5.6-5.6-5.6z"),
    MORE(
        "M5 10a2 2 0 1 1 0 4a2 2 0 1 1 0-4zm7 0a2 2 0 1 1 0 4a2 2 0 1 1 0-4zm7 0a2 2 0 1 1 0 4a2 2 0 1 1 0-4z"),
    CHECK("M9 16.2 4.8 12l-1.4 1.4L9 19 21 7l-1.4-1.4z"),
    REVIEW("M4 5h16v12H8l-4 4zm4 4v2h8V9zm0 4v2h5v-2z"),
    LINK("M2 8h9v2H4v4h7v2H2zm11 0h9v8h-9v-2h7v-4h-7zM7 11h10v2H7z"),
    TRANSLATE(
        "M3 4h11v2h-4.1a12 12 0 0 1-2.4 5.3l2.2 2.2-1.4 1.4-2.1-2.1A11 11 0 0 1 3 15l-.6-1.9A9 9"
            + " 0 0 0 5 11.6 12 12 0 0 1 3.6 9h2.1a10 10 0 0 0 .9 1.5A10 10 0 0 0 7.9 6H3zm13"
            + " 6h2l4 10h-2.1l-.9-2.3h-4l-.9 2.3H12zm1 2.7-1.3 3.2h2.6z");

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
