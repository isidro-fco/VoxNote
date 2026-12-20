package dev.voxnote.view.layout;

import javafx.scene.Node;
import javafx.scene.Parent;

/**
 * Hides a node <em>and takes it out of layout</em> depending on the breakpoint, like Bootstrap's
 * {@code d-none d-lg-block}.
 *
 * <ul>
 *   <li>{@code hideBelow = MD}: hidden while the breakpoint is below {@code md} (xs, sm).
 *   <li>{@code hideAbove = LG}: hidden while the breakpoint is above {@code lg} (xl, xxl).
 * </ul>
 *
 * <p>Usable from FXML as static properties: {@code <Label BsVisibility.hideBelow="md"/>}.
 */
public final class BsVisibility {

  private static final String HIDE_BELOW = "bs-hide-below";
  private static final String HIDE_ABOVE = "bs-hide-above";

  private BsVisibility() {}

  public static void setHideBelow(Node node, Breakpoint bp) {
    put(node, HIDE_BELOW, bp);
  }

  public static Breakpoint getHideBelow(Node node) {
    return (Breakpoint) node.getProperties().get(HIDE_BELOW);
  }

  public static void setHideAbove(Node node, Breakpoint bp) {
    put(node, HIDE_ABOVE, bp);
  }

  public static Breakpoint getHideAbove(Node node) {
    return (Breakpoint) node.getProperties().get(HIDE_ABOVE);
  }

  /** True when {@code node} has any visibility rule. */
  public static boolean hasRules(Node node) {
    return getHideBelow(node) != null || getHideAbove(node) != null;
  }

  /** Whether {@code node} should be shown at {@code bp} according to its rules. */
  public static boolean isShownAt(Node node, Breakpoint bp) {
    Breakpoint below = getHideBelow(node);
    Breakpoint above = getHideAbove(node);
    if (below != null && bp.isBelow(below)) {
      return false;
    }
    return above == null || bp.compareTo(above) <= 0;
  }

  /**
   * Applies the rules of {@code node} for {@code bp}. Nodes without rules are left untouched.
   *
   * @return true if the node's visibility changed
   */
  public static boolean apply(Node node, Breakpoint bp) {
    if (!hasRules(node)) {
      return false;
    }
    boolean shown = isShownAt(node, bp);
    if (node.isVisible() == shown && node.isManaged() == shown) {
      return false;
    }
    node.setVisible(shown);
    node.setManaged(shown);
    return true;
  }

  /**
   * Applies the rules to {@code root} and all its descendants, including the content of scroll
   * panes whose skin is not created yet.
   */
  public static void applyTree(Node root, Breakpoint bp) {
    apply(root, bp);
    if (root instanceof javafx.scene.control.ScrollPane scroll
        && scroll.getSkin() == null
        && scroll.getContent() != null) {
      applyTree(scroll.getContent(), bp);
    }
    if (root instanceof Parent parent) {
      for (Node child : parent.getChildrenUnmodifiable()) {
        applyTree(child, bp);
      }
    }
  }

  private static void put(Node node, String key, Breakpoint bp) {
    if (bp == null) {
      node.getProperties().remove(key);
    } else {
      node.getProperties().put(key, bp);
    }
    if (node.getParent() != null) {
      node.getParent().requestLayout();
    }
  }
}
