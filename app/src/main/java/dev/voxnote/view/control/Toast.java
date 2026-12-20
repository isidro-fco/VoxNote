package dev.voxnote.view.control;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.util.Duration;

/** A short confirmation at the bottom center (ROADMAP §10.6): shown for 2.4 s, then fades. */
public final class Toast extends HBox {

  public static final Duration SHOWN = Duration.millis(2400);

  private final Label text = new Label();
  private final SequentialTransition life;

  public Toast() {
    getStyleClass().add("toast");
    text.getStyleClass().add("toast-text");
    Icon check = new Icon(Icon.Glyph.CHECK, 16);
    getChildren().addAll(check, text);
    setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
    setMouseTransparent(true);
    setVisible(false);
    FadeTransition out = new FadeTransition(Duration.millis(220), this);
    out.setFromValue(1);
    out.setToValue(0);
    life = new SequentialTransition(new PauseTransition(SHOWN), out);
    life.setOnFinished(e -> setVisible(false));
  }

  /** Shows {@code message}; a blank message hides the toast. */
  public void show(String message) {
    life.stop();
    if (message == null || message.isBlank()) {
      setVisible(false);
      return;
    }
    text.setText(message);
    setAccessibleText(message);
    setOpacity(1);
    setVisible(true);
    life.playFromStart();
  }

  public String getMessage() {
    return isVisible() ? text.getText() : "";
  }
}
