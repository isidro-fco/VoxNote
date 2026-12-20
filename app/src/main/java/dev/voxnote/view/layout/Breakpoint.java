package dev.voxnote.view.layout;

/** Bootstrap 5 breakpoints, measured against the window (scene) width. See ROADMAP §10.8. */
public enum Breakpoint {
  XS(0, Double.POSITIVE_INFINITY),
  SM(576, 540),
  MD(768, 720),
  LG(992, 960),
  XL(1200, 1140),
  XXL(1400, 1320);

  private final double minWidth;
  private final double containerMaxWidth;

  Breakpoint(double minWidth, double containerMaxWidth) {
    this.minWidth = minWidth;
    this.containerMaxWidth = containerMaxWidth;
  }

  /** Smallest window width (inclusive) at which this breakpoint applies. */
  public double minWidth() {
    return minWidth;
  }

  /** Max width of a non-fluid {@link BsContainer}, like Bootstrap's {@code .container}. */
  public double containerMaxWidth() {
    return containerMaxWidth;
  }

  /** Style class placed on the scene root, e.g. {@code bp-lg}. */
  public String styleClass() {
    return "bp-" + name().toLowerCase(java.util.Locale.ROOT);
  }

  public boolean isAtLeast(Breakpoint other) {
    return compareTo(other) >= 0;
  }

  public boolean isBelow(Breakpoint other) {
    return compareTo(other) < 0;
  }

  /** Returns the breakpoint for a window width. Negative or NaN widths map to {@link #XS}. */
  public static Breakpoint forWidth(double width) {
    Breakpoint result = XS;
    for (Breakpoint bp : values()) {
      if (width >= bp.minWidth) {
        result = bp;
      }
    }
    return result;
  }

  /**
   * Parses names such as {@code "md"} or {@code "LG"}. Lets FXML attributes like {@code
   * hideBelow="md"} work.
   */
  public static Breakpoint valueOfName(String name) {
    return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
  }
}
