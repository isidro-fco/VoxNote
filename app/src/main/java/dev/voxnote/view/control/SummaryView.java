package dev.voxnote.view.control;

import dev.voxnote.model.domain.Summary;
import java.util.function.LongConsumer;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * The lesson summary (ROADMAP §10.5): key points, terms and homework. Each entry starts with its
 * minute; clicking it jumps the player there.
 */
public final class SummaryView extends VBox {

  private final ObjectProperty<Summary> summary = new SimpleObjectProperty<>(this, "summary");
  private LongConsumer onSeek = ms -> {};

  public SummaryView() {
    super(14);
    getStyleClass().add("summary-view");
    summary.addListener((obs, old, now) -> rebuild(now));
  }

  public ObjectProperty<Summary> summaryProperty() {
    return summary;
  }

  public void setOnSeek(LongConsumer handler) {
    this.onSeek = handler == null ? ms -> {} : handler;
  }

  private void rebuild(Summary s) {
    getChildren().clear();
    if (s == null) {
      return;
    }
    VBox points = section("PUNTOS CLAVE");
    int n = 1;
    for (Summary.TimedText p : s.points()) {
      points.getChildren().add(row(p.atMs(), n++ + ". " + p.text(), null));
    }
    getChildren().add(points);
    if (!s.terms().isEmpty()) {
      VBox terms = section("TÉRMINOS");
      for (Summary.Term t : s.terms()) {
        terms.getChildren().add(row(t.atMs(), t.term(), t.definition()));
      }
      getChildren().add(terms);
    }
    if (!s.homework().isEmpty()) {
      VBox homework = section("TAREAS Y AVISOS");
      for (Summary.TimedText h : s.homework()) {
        homework.getChildren().add(row(h.atMs(), h.text(), null));
      }
      getChildren().add(homework);
    }
  }

  private static VBox section(String title) {
    Label eyebrow = new Label(title);
    eyebrow.getStyleClass().add("eyebrow");
    VBox box = new VBox(6, eyebrow);
    box.getStyleClass().add("summary-section");
    return box;
  }

  private HBox row(long atMs, String text, String detail) {
    Button time = new Button(SegmentCell.formatTime(atMs));
    time.getStyleClass().add("time-link");
    time.setAccessibleText("Ir al minuto " + SegmentCell.formatTime(atMs));
    time.setMinWidth(USE_PREF_SIZE);
    time.setOnAction(e -> onSeek.accept(atMs));
    Label main = new Label(text);
    main.getStyleClass().add("summary-text");
    main.setWrapText(true);
    VBox body = new VBox(2, main);
    if (detail != null && !detail.isBlank()) {
      main.getStyleClass().add("summary-term");
      Label def = new Label(detail);
      def.getStyleClass().add("summary-detail");
      def.setWrapText(true);
      body.getChildren().add(def);
    }
    body.setMinWidth(0);
    HBox.setHgrow(body, Priority.ALWAYS);
    HBox row = new HBox(10, time, body);
    row.setAlignment(Pos.TOP_LEFT);
    row.getStyleClass().add("summary-row");
    return row;
  }
}
