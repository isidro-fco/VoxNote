package dev.voxnote.controller;

import dev.voxnote.model.domain.SearchGroup;
import dev.voxnote.model.domain.SearchHit;
import dev.voxnote.model.service.SearchService;
import dev.voxnote.view.control.Icon;
import dev.voxnote.view.control.SegmentCell;
import java.util.ArrayList;
import java.util.List;
import javafx.animation.PauseTransition;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.util.Duration;

/** Global search (ROADMAP §9.7): results by class; a click opens the class at that minute. */
public final class SearchController {

  private final SearchService search;
  private final Navigator navigator;
  private final PauseTransition typing = new PauseTransition(Duration.millis(220));

  @FXML private TextField queryField;
  @FXML private Label countLabel;
  @FXML private VBox emptyBox;
  @FXML private Icon emptyIcon;
  @FXML private Label emptyTitle;
  @FXML private Label emptyText;
  @FXML private VBox resultsBox;

  public SearchController(SearchService search, Navigator navigator) {
    this.search = search;
    this.navigator = navigator;
  }

  @FXML
  private void initialize() {
    typing.setOnFinished(e -> run());
    queryField.textProperty().addListener((obs, was, is) -> typing.playFromStart());
    queryField.setOnAction(e -> {
      typing.stop();
      run();
    });
    run();
  }

  /** Shows the screen, with {@code query} typed if given, and focuses the box. */
  void onShown(String query) {
    if (query != null && !query.isBlank()) {
      queryField.setText(query);
    }
    typing.stop();
    run();
    queryField.requestFocus();
    queryField.end();
  }

  /** Runs the search now; package-private for tests. */
  void run() {
    String q = queryField.getText() == null ? "" : queryField.getText().strip();
    List<SearchGroup> groups = q.isEmpty() ? List.of() : search.searchAll(q);
    int hits = groups.stream().mapToInt(g -> g.hits().size()).sum();
    resultsBox.getChildren().setAll(groups.stream().map(this::group).toList());
    countLabel.setText(countText(q, hits, groups.size()));
    boolean empty = groups.isEmpty();
    emptyBox.setVisible(empty);
    emptyBox.setManaged(empty);
    if (q.isEmpty()) {
      emptyIcon.setGlyph(Icon.Glyph.SEARCH);
      emptyTitle.setText("¿Qué quieres encontrar?");
      emptyText.setText(
          "Escribe una palabra o frase y verás cada clase donde se dijo, con su minuto.");
    } else if (empty) {
      emptyIcon.setGlyph(Icon.Glyph.SEARCH);
      emptyTitle.setText("Sin resultados para «" + q + "»");
      emptyText.setText("Prueba con menos palabras o con otra forma de decirlo.");
    }
  }

  static String countText(String query, int hits, int lessons) {
    if (query.isEmpty() || hits == 0) {
      return "";
    }
    String more = hits >= SearchService.MAX_HITS ? "Más de " + (SearchService.MAX_HITS - 1) : "";
    String h =
        more.isEmpty() ? hits + (hits == 1 ? " resultado" : " resultados") : more + " resultados";
    return h + " en " + lessons + (lessons == 1 ? " clase" : " clases");
  }

  private Node group(SearchGroup g) {
    VBox box = new VBox(6);
    box.getStyleClass().addAll("panel", "search-group");
    Region dot = new Region();
    dot.getStyleClass().add("subject-dot");
    dot.setStyle("-fx-background-color: " + g.subjectColor() + ";");
    Label subject = new Label(g.subjectName());
    subject.getStyleClass().add("search-subject");
    Label title = new Label(g.lessonTitle());
    title.getStyleClass().add("card-title");
    title.setWrapText(true);
    Label count =
        new Label(g.hits().size() == 1 ? "1 coincidencia" : g.hits().size() + " coincidencias");
    count.getStyleClass().add("search-count");
    Region grow = new Region();
    HBox.setHgrow(grow, Priority.ALWAYS);
    HBox header = new HBox(8, dot, subject, grow, count);
    header.getStyleClass().add("search-group-header");
    box.getChildren().addAll(header, title);
    for (SearchHit h : g.hits()) {
      box.getChildren().add(hit(h));
    }
    return box;
  }

  private Node hit(SearchHit h) {
    Button time = new Button(SegmentCell.formatTime(h.atMs()));
    time.getStyleClass().add("time-link");
    time.setFocusTraversable(false);
    time.setMinWidth(Region.USE_PREF_SIZE); // the snippet wraps; the minute is never cut
    TextFlow text = highlighted(h.snippet());
    text.getStyleClass().add("search-snippet");
    HBox row = new HBox(10, time);
    if (h.kind() != SearchHit.Kind.SEGMENT) {
      Label tag = new Label(h.kind() == SearchHit.Kind.NOTE ? "Nota" : "Traducción");
      tag.getStyleClass().add("note-tag");
      tag.setMinWidth(Region.USE_PREF_SIZE);
      row.getChildren().add(tag);
    }
    row.getChildren().add(text);
    HBox.setHgrow(text, Priority.ALWAYS);
    row.getStyleClass().add("search-hit");
    row.setFocusTraversable(true);
    row.setAccessibleText(
        "Abrir «" + h.lessonTitle() + "» en el minuto " + SegmentCell.formatTime(h.atMs()));
    Runnable open = () -> navigator.openLessonAt(h.lessonId(), h.atMs());
    time.setOnAction(e -> open.run());
    row.setOnMouseClicked(e -> open.run());
    row.setOnKeyPressed(e -> {
      if (e.getCode() == javafx.scene.input.KeyCode.ENTER) {
        open.run();
      }
    });
    return row;
  }

  /** A snippet with its marked words in bold on peach. */
  static TextFlow highlighted(String snippet) {
    List<Text> parts = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    boolean marked = false;
    for (char c : snippet.toCharArray()) {
      if (c == SearchHit.MARK_START || c == SearchHit.MARK_END) {
        if (!current.isEmpty()) {
          parts.add(part(current.toString(), marked));
          current.setLength(0);
        }
        marked = c == SearchHit.MARK_START;
      } else {
        current.append(c);
      }
    }
    if (!current.isEmpty()) {
      parts.add(part(current.toString(), marked));
    }
    TextFlow flow = new TextFlow(parts.toArray(Text[]::new));
    flow.setAccessibleText(
        snippet
            .replace(String.valueOf(SearchHit.MARK_START), "")
            .replace(String.valueOf(SearchHit.MARK_END), ""));
    return flow;
  }

  private static Text part(String s, boolean marked) {
    Text t = new Text(s);
    t.getStyleClass().add(marked ? "search-mark" : "search-text");
    return t;
  }
}
