package dev.voxnote.view.control;

import dev.voxnote.model.domain.TextMatch;
import java.util.List;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

/**
 * Wrapping text with some words highlighted (the words of a search). Its parts have the style
 * classes {@code hl} and {@code hl-mark}, so the container's class decides size and colors.
 */
public final class HighlightText extends TextFlow {

  private String text = "";

  public HighlightText(String styleClass) {
    getStyleClass().add(styleClass);
    setMaxWidth(Double.MAX_VALUE);
  }

  /** Shows {@code value} with {@code marks} (in order, not overlapping) highlighted. */
  public void set(String value, List<TextMatch.Range> marks) {
    text = value == null ? "" : value;
    getChildren().clear();
    int at = 0;
    for (TextMatch.Range r : marks) {
      if (r.start() > at) {
        getChildren().add(part(text.substring(at, r.start()), false));
      }
      getChildren().add(part(text.substring(r.start(), r.end()), true));
      at = r.end();
    }
    if (at < text.length() || text.isEmpty()) {
      getChildren().add(part(text.substring(at), false));
    }
    setAccessibleText(text);
  }

  public String getText() {
    return text;
  }

  /** How many words are highlighted. */
  public long markCount() {
    return getChildren().stream().filter(n -> n.getStyleClass().contains("hl-mark")).count();
  }

  private static Text part(String s, boolean marked) {
    Text t = new Text(s);
    t.getStyleClass().add(marked ? "hl-mark" : "hl");
    return t;
  }
}
