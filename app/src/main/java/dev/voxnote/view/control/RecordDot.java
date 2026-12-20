package dev.voxnote.view.control;

import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.layout.Region;
import javafx.util.Duration;

/**
 * The red "recording" dot. It pulses while {@link #activeProperty()} is true, unless the system
 * asks for reduced motion (ROADMAP §10.5), in which case it stays lit.
 */
public final class RecordDot extends Region {

  private final BooleanProperty active = new SimpleBooleanProperty(this, "active", false);
  private final FadeTransition pulse = new FadeTransition(Duration.millis(900), this);

  public RecordDot() {
    getStyleClass().add("record-dot");
    setMinSize(12, 12);
    setPrefSize(12, 12);
    setMaxSize(12, 12);
    pulse.setFromValue(1);
    pulse.setToValue(0.35);
    pulse.setAutoReverse(true);
    pulse.setCycleCount(Animation.INDEFINITE);
    active.addListener((obs, was, is) -> update());
    sceneProperty().addListener((obs, was, is) -> update());
  }

  public BooleanProperty activeProperty() {
    return active;
  }

  public void setActive(boolean value) {
    active.set(value);
  }

  /** Whether the dot is animating now (false with reduced motion). */
  public boolean isPulsing() {
    return pulse.getStatus() == Animation.Status.RUNNING;
  }

  private void update() {
    boolean animate = active.get() && getScene() != null && !reducedMotion();
    if (animate) {
      pulse.play();
    } else {
      pulse.stop();
      setOpacity(active.get() ? 1 : 0.5);
    }
  }

  private static boolean reducedMotion() {
    try {
      return Platform.getPreferences().isReducedMotion();
    } catch (RuntimeException e) {
      return false;
    }
  }
}
