package dev.voxnote.view.control;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * A list row anchored to a minute (a note or a bookmark): time, optional tag, text and an optional
 * delete button. Clicking the row jumps to its minute.
 */
public final class TimedCell<T> extends ListCell<T> {

  private final ToLongFunction<T> time;
  private final Function<T, String> tag;
  private final Function<T, String> text;
  private final Label timeLabel = new Label();
  private final Label tagLabel = new Label();
  private final Label textLabel = new Label();
  private final VBox body = new VBox(4);
  private final HBox box;

  public TimedCell(
      ToLongFunction<T> time,
      Function<T, String> tag,
      Function<T, String> text,
      Consumer<T> onClick,
      Consumer<T> onDelete) {
    this.time = time;
    this.tag = tag;
    this.text = text;
    getStyleClass().add("timed-cell");
    timeLabel.getStyleClass().add("timestamp");
    timeLabel.setMinWidth(48);
    tagLabel.getStyleClass().add("exam-tag");
    textLabel.getStyleClass().add("timed-text");
    textLabel.setWrapText(true);
    HBox.setHgrow(body, Priority.ALWAYS);
    box = new HBox(10, timeLabel, body);
    box.setAlignment(Pos.TOP_LEFT);
    if (onDelete != null) {
      Button delete = new Button();
      delete.getStyleClass().addAll("btn", "icon-button");
      delete.setGraphic(new Icon(Icon.Glyph.TRASH, 14));
      delete.setAccessibleText("Borrar");
      delete.setTooltip(new Tooltip("Borrar"));
      delete.setFocusTraversable(false);
      delete.setOnAction(e -> {
        if (getItem() != null) {
          onDelete.accept(getItem());
        }
      });
      box.getChildren().add(delete);
    }
    body.prefWidthProperty()
        .bind(listViewProperty().flatMap(l -> l.widthProperty()).map(w -> w.doubleValue() - 110));
    setPrefWidth(0);
    setOnMouseClicked(e -> {
      if (getItem() != null && e.getClickCount() == 1) {
        onClick.accept(getItem());
      }
    });
  }

  @Override
  protected void updateItem(T item, boolean empty) {
    super.updateItem(item, empty);
    if (empty || item == null) {
      setGraphic(null);
      setText(null);
      return;
    }
    timeLabel.setText(SegmentCell.formatTime(time.applyAsLong(item)));
    String t = tag.apply(item);
    textLabel.setText(text.apply(item));
    if (t == null || t.isEmpty()) {
      body.getChildren().setAll(textLabel);
    } else {
      tagLabel.setText(t);
      body.getChildren().setAll(tagLabel, textLabel);
    }
    setAccessibleText(timeLabel.getText() + ". " + textLabel.getText());
    setText(null);
    setGraphic(box);
  }
}
