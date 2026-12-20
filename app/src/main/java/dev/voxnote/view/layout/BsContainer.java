package dev.voxnote.view.layout;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.layout.Pane;

/**
 * Bootstrap {@code .container}: stacks its children vertically, centred, with side padding.
 *
 * <p>Non-fluid containers cap their width at {@link Breakpoint#containerMaxWidth()}; fluid ones
 * ({@code fluid="true"}) use all the available width.
 */
public class BsContainer extends Pane {

  private final BooleanProperty fluid = new SimpleBooleanProperty(this, "fluid", false);
  private final DoubleProperty spacing =
      new SimpleDoubleProperty(this, "spacing", BsRow.DEFAULT_GUTTER);

  public BsContainer() {
    getStyleClass().add("bs-container");
    setPadding(new Insets(0, BsRow.DEFAULT_GUTTER / 2, 0, BsRow.DEFAULT_GUTTER / 2));
    fluid.addListener(obs -> requestLayout());
    spacing.addListener(obs -> requestLayout());
  }

  public BsContainer(Node... children) {
    this();
    getChildren().addAll(children);
  }

  public BooleanProperty fluidProperty() {
    return fluid;
  }

  public boolean isFluid() {
    return fluid.get();
  }

  public void setFluid(boolean value) {
    fluid.set(value);
  }

  /** Vertical space between children (rows). */
  public DoubleProperty spacingProperty() {
    return spacing;
  }

  public double getSpacing() {
    return spacing.get();
  }

  public void setSpacing(double value) {
    spacing.set(value);
  }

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
  protected double computePrefHeight(double width) {
    Insets in = getInsets();
    double w = contentWidth(width < 0 ? getWidth() : width);
    double total = 0;
    int count = 0;
    for (Node child : getManagedChildren()) {
      total += child.prefHeight(w);
      count++;
    }
    return in.getTop() + total + Math.max(0, count - 1) * getSpacing() + in.getBottom();
  }

  @Override
  protected double computeMinHeight(double width) {
    return computePrefHeight(width);
  }

  @Override
  protected void layoutChildren() {
    Insets in = getInsets();
    double w = contentWidth(getWidth());
    double x = in.getLeft() + (getWidth() - in.getLeft() - in.getRight() - w) / 2;
    double y = in.getTop();
    for (Node child : getManagedChildren()) {
      double h = child.prefHeight(w);
      child.resizeRelocate(snapPositionX(x), snapPositionY(y), snapSizeX(w), snapSizeY(h));
      y += h + getSpacing();
    }
  }

  /** Width available to the children once padding and the max width are applied. */
  double contentWidth(double width) {
    Insets in = getInsets();
    double available = Math.max(0, width - in.getLeft() - in.getRight());
    if (isFluid()) {
      return available;
    }
    double max = Responsive.breakpointOf(this).containerMaxWidth() - in.getLeft() - in.getRight();
    return Math.min(available, max);
  }
}
