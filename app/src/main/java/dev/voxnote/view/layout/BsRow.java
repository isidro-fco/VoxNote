package dev.voxnote.view.layout;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.layout.Pane;

/**
 * A Bootstrap row: 12 columns with a gutter. Children are normally {@link BsCol}s; any other node
 * takes the full row.
 *
 * <p>Columns are placed left to right (sorted by their {@code order}) and wrap to a new line when
 * their spans plus offsets add up to more than 12. Every column in a line is stretched to the
 * line's height, like Bootstrap's default {@code align-items: stretch}.
 *
 * <p>The breakpoint comes from the window width ({@link Responsive#breakpointOf(Node)}) unless
 * {@link #breakpointOverrideProperty()} is set.
 */
public class BsRow extends Pane {

  /** Columns per row. */
  public static final int COLUMNS = 12;

  /** Default gutter in pixels (ROADMAP §10.8). */
  public static final double DEFAULT_GUTTER = 24;

  private final DoubleProperty gutter = new SimpleDoubleProperty(this, "gutter", DEFAULT_GUTTER);
  private final DoubleProperty vgap = new SimpleDoubleProperty(this, "vgap", -1);
  private final ObjectProperty<Breakpoint> breakpointOverride =
      new SimpleObjectProperty<>(this, "breakpointOverride");

  private final InvalidationListener sceneWidthListener = this::onSceneWidthChanged;
  private Breakpoint lastBreakpoint;

  public BsRow() {
    getStyleClass().add("bs-row");
    gutter.addListener(obs -> requestLayout());
    vgap.addListener(obs -> requestLayout());
    breakpointOverride.addListener(obs -> requestLayout());
    sceneProperty()
        .addListener((obs, oldScene, newScene) -> {
          if (oldScene != null) {
            oldScene.widthProperty().removeListener(sceneWidthListener);
          }
          if (newScene != null) {
            newScene.widthProperty().addListener(sceneWidthListener);
          }
        });
  }

  public BsRow(Node... children) {
    this();
    getChildren().addAll(children);
  }

  // ---- properties ----

  public DoubleProperty gutterProperty() {
    return gutter;
  }

  public double getGutter() {
    return gutter.get();
  }

  public void setGutter(double value) {
    gutter.set(value);
  }

  /** Vertical gap between wrapped lines; negative means "same as the gutter". */
  public DoubleProperty vgapProperty() {
    return vgap;
  }

  public double getVgap() {
    return vgap.get();
  }

  public void setVgap(double value) {
    vgap.set(value);
  }

  public ObjectProperty<Breakpoint> breakpointOverrideProperty() {
    return breakpointOverride;
  }

  public Breakpoint getBreakpointOverride() {
    return breakpointOverride.get();
  }

  public void setBreakpointOverride(Breakpoint value) {
    breakpointOverride.set(value);
  }

  /** The breakpoint this row lays out for right now. */
  public Breakpoint currentBreakpoint() {
    Breakpoint forced = breakpointOverride.get();
    return forced != null ? forced : Responsive.breakpointOf(this);
  }

  // ---- layout ----

  /** Where a child goes inside the row's content area. */
  record Placement(Node node, int line, double x, double width) {}

  @Override
  public Orientation getContentBias() {
    return Orientation.HORIZONTAL;
  }

  @Override
  protected double computeMinWidth(double height) {
    Insets in = getInsets();
    return in.getLeft() + in.getRight();
  }

  @Override
  protected double computePrefWidth(double height) {
    Breakpoint bp = applyVisibility();
    double g = getGutter();
    double content = 0;
    for (Unit unit : units(columns(), bp)) {
      double pref = unit.node.prefWidth(-1);
      content = Math.max(content, (pref + g) * COLUMNS / unit.units() - g);
    }
    Insets in = getInsets();
    return in.getLeft() + content + in.getRight();
  }

  @Override
  protected double computeMinHeight(double width) {
    return computePrefHeight(width);
  }

  @Override
  protected double computePrefHeight(double width) {
    Breakpoint bp = applyVisibility();
    Insets in = getInsets();
    double w = (width < 0 ? getWidth() : width) - in.getLeft() - in.getRight();
    List<Placement> plan = plan(columns(), bp, Math.max(0, w), getGutter());
    double[] heights = lineHeights(plan);
    return in.getTop() + totalHeight(heights) + in.getBottom();
  }

  @Override
  protected void layoutChildren() {
    Breakpoint bp = applyVisibility();
    Insets in = getInsets();
    double w = Math.max(0, getWidth() - in.getLeft() - in.getRight());
    List<Placement> plan = plan(columns(), bp, w, getGutter());
    double[] heights = lineHeights(plan);
    double[] tops = new double[heights.length];
    double y = in.getTop();
    for (int i = 0; i < heights.length; i++) {
      tops[i] = y;
      y += heights[i] + effectiveVgap();
    }
    for (Placement p : plan) {
      // Snap both edges, not position and size separately, so columns never overflow the row.
      double left = snapPositionX(in.getLeft() + p.x());
      double right = snapPositionX(in.getLeft() + p.x() + p.width());
      double top = snapPositionY(tops[p.line()]);
      double bottom = snapPositionY(tops[p.line()] + heights[p.line()]);
      p.node().resizeRelocate(left, top, right - left, bottom - top);
    }
  }

  /**
   * Computes the placement of {@code columns} for a content width. Package-private so the grid
   * maths can be unit-tested without a scene.
   */
  static List<Placement> plan(List<Node> columns, Breakpoint bp, double width, double gutter) {
    List<Unit> units = units(columns, bp);
    double unitWidth = (width + gutter) / COLUMNS;
    List<Placement> result = new ArrayList<>(units.size());
    int line = 0;
    int start = 0;
    while (start < units.size()) {
      // Collect one line: fixed spans + offsets, auto columns need at least one unit each.
      int end = start;
      int fixed = 0;
      int autos = 0;
      while (end < units.size()) {
        Unit u = units.get(end);
        int need = u.offset + (u.auto ? 1 : u.span);
        if (end > start && fixed + autos + need > COLUMNS) {
          break;
        }
        fixed += u.offset + (u.auto ? 0 : u.span);
        autos += u.auto ? 1 : 0;
        end++;
      }
      double autoUnits = autos == 0 ? 0 : Math.max(1, (double) (COLUMNS - fixed) / autos);
      double cursor = 0;
      for (int i = start; i < end; i++) {
        Unit u = units.get(i);
        cursor += u.offset;
        double span = u.auto ? autoUnits : u.span;
        double x = cursor * unitWidth;
        double w = Math.max(0, span * unitWidth - gutter);
        result.add(new Placement(u.node, line, x, w));
        cursor += span;
      }
      line++;
      start = end;
    }
    return result;
  }

  // ---- internals ----

  private record Unit(Node node, boolean auto, int span, int offset) {
    /** Units used for preferred-width maths (autos count as their share of one). */
    double units() {
      return auto ? 1 : span;
    }
  }

  private static List<Unit> units(List<Node> columns, Breakpoint bp) {
    List<Node> sorted = new ArrayList<>(columns);
    sorted.sort(Comparator.comparingInt(n -> n instanceof BsCol c ? c.orderAt(bp) : 0));
    List<Unit> units = new ArrayList<>(sorted.size());
    for (Node node : sorted) {
      if (node instanceof BsCol col) {
        Integer span = col.spanAt(bp);
        int offset = Math.min(col.offsetAt(bp), COLUMNS - (span == null ? 1 : span));
        units.add(new Unit(node, span == null, span == null ? 0 : span, Math.max(0, offset)));
      } else {
        units.add(new Unit(node, false, COLUMNS, 0));
      }
    }
    return units;
  }

  private List<Node> columns() {
    return getManagedChildren().stream().map(Node.class::cast).toList();
  }

  private double[] lineHeights(List<Placement> plan) {
    int lines = plan.isEmpty() ? 0 : plan.getLast().line + 1;
    double[] heights = new double[lines];
    for (Placement p : plan) {
      double h = Math.max(p.node.minHeight(p.width), p.node.prefHeight(p.width));
      heights[p.line] = Math.max(heights[p.line], h);
    }
    return heights;
  }

  private double totalHeight(double[] heights) {
    double total = 0;
    for (double h : heights) {
      total += h;
    }
    return total + Math.max(0, heights.length - 1) * effectiveVgap();
  }

  private double effectiveVgap() {
    return getVgap() < 0 ? getGutter() : getVgap();
  }

  /** Applies {@link BsVisibility} to the children for the current breakpoint. */
  private Breakpoint applyVisibility() {
    Breakpoint bp = currentBreakpoint();
    for (Node child : getChildren()) {
      BsVisibility.apply(child, bp);
    }
    lastBreakpoint = bp;
    return bp;
  }

  private void onSceneWidthChanged(Observable obs) {
    Scene scene = getScene();
    if (scene != null && Breakpoint.forWidth(scene.getWidth()) != lastBreakpoint) {
      requestLayout();
    }
  }
}
