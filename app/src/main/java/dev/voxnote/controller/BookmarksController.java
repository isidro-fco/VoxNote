package dev.voxnote.controller;

import dev.voxnote.model.domain.BookmarkEntry;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.service.BookmarkService;
import dev.voxnote.model.state.AppState;
import dev.voxnote.view.control.Icon;
import dev.voxnote.view.control.SegmentCell;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Marcadores (ROADMAP §10.5): bookmarks of every class; a click opens the class there. */
public final class BookmarksController {

  private final BookmarkService bookmarks;
  private final Navigator navigator;
  private final AppState app;

  @FXML private Label summaryLabel;
  @FXML private ToggleGroup filterGroup;
  @FXML private ToggleButton filterAll;
  @FXML private ToggleButton filterExam;
  @FXML private VBox emptyBox;
  @FXML private Label emptyTitle;
  @FXML private Label emptyText;
  @FXML private VBox groupsBox;

  public BookmarksController(BookmarkService bookmarks, Navigator navigator, AppState app) {
    this.bookmarks = bookmarks;
    this.navigator = navigator;
    this.app = app;
  }

  @FXML
  private void initialize() {
    filterGroup
        .selectedToggleProperty()
        .addListener((obs, was, is) -> {
          if (is == null) {
            was.setSelected(true); // one chip is always on
          } else {
            render();
          }
        });
  }

  void onShown() {
    render();
  }

  void render() {
    boolean examOnly = filterExam.isSelected();
    List<BookmarkEntry> all = bookmarks.all(false);
    List<BookmarkEntry> shown =
        examOnly ? all.stream().filter(e -> e.bookmark().tag() == BookmarkTag.EXAM).toList() : all;
    long exam = all.stream().filter(e -> e.bookmark().tag() == BookmarkTag.EXAM).count();
    summaryLabel.setText(summary(all.size(), exam));

    Map<Long, List<BookmarkEntry>> bySubject = new LinkedHashMap<>();
    for (BookmarkEntry e : shown) {
      bySubject.computeIfAbsent(e.subjectId(), id -> new ArrayList<>()).add(e);
    }
    groupsBox.getChildren().setAll(bySubject.values().stream().map(this::subject).toList());

    boolean empty = shown.isEmpty();
    emptyBox.setVisible(empty);
    emptyBox.setManaged(empty);
    if (all.isEmpty()) {
      emptyTitle.setText("Todavía no tienes marcadores");
      emptyText.setText(
          "En una clase, toca el marcador de un párrafo (M) o «Viene en el examen» (E)."
              + " Mientras grabas en vivo, Espacio marca el momento.");
    } else if (empty) {
      emptyTitle.setText("Nada marcado para el examen");
      emptyText.setText("Usa «Viene en el examen» (E) en los párrafos que te pidan estudiar.");
    }
  }

  static String summary(int total, long exam) {
    if (total == 0) {
      return "Los momentos que marques en tus clases aparecen aquí.";
    }
    String t = total == 1 ? "1 marcador" : total + " marcadores";
    return exam == 0 ? t : t + " · " + exam + " para el examen";
  }

  private Node subject(List<BookmarkEntry> entries) {
    BookmarkEntry first = entries.getFirst();
    Region dot = new Region();
    dot.getStyleClass().add("subject-dot");
    dot.setStyle("-fx-background-color: " + first.subjectColor() + ";");
    Label name = new Label(first.subjectName());
    name.getStyleClass().add("section-title");
    HBox header = new HBox(10, dot, name);
    header.getStyleClass().add("search-group-header");
    VBox box = new VBox(10, header);
    Map<Long, List<BookmarkEntry>> byLesson = new LinkedHashMap<>();
    for (BookmarkEntry e : entries) {
      byLesson.computeIfAbsent(e.bookmark().lessonId(), id -> new ArrayList<>()).add(e);
    }
    for (List<BookmarkEntry> lesson : byLesson.values()) {
      VBox panel = new VBox(6);
      panel.getStyleClass().addAll("panel", "search-group");
      Label title = new Label(lesson.getFirst().lessonTitle());
      title.getStyleClass().add("card-title");
      title.setWrapText(true);
      panel.getChildren().add(title);
      lesson.forEach(e -> panel.getChildren().add(row(e)));
      box.getChildren().add(panel);
    }
    return box;
  }

  private Node row(BookmarkEntry e) {
    long lessonId = e.bookmark().lessonId();
    long at = e.bookmark().atMs();
    Button time = new Button(SegmentCell.formatTime(at));
    time.getStyleClass().add("time-link");
    time.setOnAction(ev -> navigator.openLessonAt(lessonId, at));
    Label text = new Label(e.text().isBlank() ? "(sin texto en este minuto)" : e.text());
    text.getStyleClass().add("bookmark-text");
    text.setWrapText(true);
    text.setMaxWidth(Double.MAX_VALUE);
    HBox.setHgrow(text, Priority.ALWAYS);
    HBox row = new HBox(10, time);
    if (e.bookmark().tag() == BookmarkTag.EXAM) {
      Label tag = new Label("Viene en el examen");
      tag.getStyleClass().add("exam-tag");
      row.getChildren().add(tag);
    }
    Button remove = new Button();
    remove.setGraphic(new Icon(Icon.Glyph.TRASH, 14));
    remove.getStyleClass().addAll("btn", "btn-default", "btn-sm", "icon-button");
    remove.setAccessibleText("Quitar marcador");
    remove.setOnAction(ev -> {
      bookmarks.delete(e.bookmark().id());
      app.toast("Marcador quitado");
      render();
    });
    row.getChildren().addAll(text, remove);
    row.getStyleClass().add("search-hit");
    text.setOnMouseClicked(ev -> navigator.openLessonAt(lessonId, at));
    return row;
  }
}
