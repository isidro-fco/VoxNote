package dev.voxnote.view.layout;

import java.util.Objects;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;

/**
 * Watches a scene's width, publishes the current {@link Breakpoint} and keeps the matching {@code
 * bp-*} style class on the scene root.
 *
 * <p>Install once per window with {@link #install(Scene)}. Layout nodes ({@link BsRow}, {@link
 * BsContainer}) read the breakpoint through {@link #breakpointOf(Node)}, so they also work in a
 * scene without an installed {@code Responsive} (as in tests).
 */
public final class Responsive {

  private static final String KEY = Responsive.class.getName();

  private final Scene scene;
  private final ReadOnlyObjectWrapper<Breakpoint> currentBreakpoint;

  private Responsive(Scene scene) {
    this.scene = scene;
    this.currentBreakpoint = new ReadOnlyObjectWrapper<>(this, "currentBreakpoint");
    update();
    scene.widthProperty().addListener((obs, oldW, newW) -> update());
    scene
        .rootProperty()
        .addListener((obs, oldRoot, newRoot) -> {
          if (oldRoot != null) {
            removeBreakpointClasses(oldRoot);
          }
          applyTo(newRoot, currentBreakpoint.get());
        });
  }

  /** Installs (or returns the already installed) {@code Responsive} for {@code scene}. */
  public static Responsive install(Scene scene) {
    Objects.requireNonNull(scene, "scene");
    Object existing = scene.getProperties().get(KEY);
    if (existing instanceof Responsive responsive) {
      return responsive;
    }
    Responsive responsive = new Responsive(scene);
    scene.getProperties().put(KEY, responsive);
    return responsive;
  }

  /**
   * Breakpoint that applies to {@code node}: from its scene's width when it is in a scene with a
   * positive width, otherwise from the node's own width.
   */
  public static Breakpoint breakpointOf(Node node) {
    Scene scene = node.getScene();
    if (scene != null && scene.getWidth() > 0) {
      return Breakpoint.forWidth(scene.getWidth());
    }
    return Breakpoint.forWidth(node.getLayoutBounds().getWidth());
  }

  public ReadOnlyObjectProperty<Breakpoint> currentBreakpointProperty() {
    return currentBreakpoint.getReadOnlyProperty();
  }

  public Breakpoint getCurrentBreakpoint() {
    return currentBreakpoint.get();
  }

  /** Re-applies {@link BsVisibility} rules to the whole scene, e.g. after swapping a view. */
  public void refresh() {
    applyTo(scene.getRoot(), currentBreakpoint.get());
  }

  private void update() {
    Breakpoint bp = Breakpoint.forWidth(scene.getWidth());
    if (bp != currentBreakpoint.get()) {
      currentBreakpoint.set(bp);
      applyTo(scene.getRoot(), bp);
    }
  }

  private static void applyTo(Parent root, Breakpoint bp) {
    if (root == null || bp == null) {
      return;
    }
    removeBreakpointClasses(root);
    root.getStyleClass().add(bp.styleClass());
    BsVisibility.applyTree(root, bp);
  }

  private static void removeBreakpointClasses(Parent root) {
    for (Breakpoint each : Breakpoint.values()) {
      root.getStyleClass().remove(each.styleClass());
    }
  }
}
