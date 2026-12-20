package dev.voxnote.view.control;

import dev.voxnote.model.domain.Segment;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;

/** A transcript paragraph: its start time and wrapped text. */
public final class SegmentCell extends ListCell<Segment> {

  private final Label time = new Label();
  private final Label text = new Label();
  private final HBox box = new HBox(12, time, text);

  public SegmentCell() {
    getStyleClass().add("segment-cell");
    time.getStyleClass().add("timestamp");
    time.setMinWidth(54);
    text.getStyleClass().add("segment-text");
    text.setWrapText(true);
    text.setMaxWidth(Double.MAX_VALUE);
    HBox.setHgrow(text, Priority.ALWAYS);
    // Wrap to the list's width (minus the scrollbar and the time column).
    listViewProperty()
        .addListener((obs, old, list) -> {
          if (list != null) {
            text.prefWidthProperty().bind(list.widthProperty().subtract(110));
          }
        });
    setPrefWidth(0);
  }

  @Override
  protected void updateItem(Segment segment, boolean empty) {
    super.updateItem(segment, empty);
    if (empty || segment == null) {
      setGraphic(null);
      setText(null);
    } else {
      time.setText(formatTime(segment.startMs()));
      text.setText(segment.text());
      setGraphic(box);
    }
  }

  /** 754000 → "12:34"; an hour or more → "1:02:03". */
  public static String formatTime(long ms) {
    long total = Math.max(0, ms) / 1000;
    long h = total / 3600;
    long m = (total % 3600) / 60;
    long s = total % 60;
    return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%02d:%02d", m, s);
  }
}
