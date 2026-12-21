package dev.voxnote.view.control;

import dev.voxnote.model.domain.Segment;
import javafx.beans.InvalidationListener;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * A transcript paragraph (ROADMAP §10.6): minute, "Viene en el examen" tag, text and bookmark
 * button. Styles: {@code :active} (playing), {@code :marked}, {@code :exam}, {@code :edited}. Click
 * jumps there; double click edits the text (Enter saves, Esc cancels).
 */
public final class TranscriptCell extends ListCell<Segment> {

  private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");
  private static final PseudoClass MARKED = PseudoClass.getPseudoClass("marked");
  private static final PseudoClass EXAM = PseudoClass.getPseudoClass("exam");
  private static final PseudoClass EDITED = PseudoClass.getPseudoClass("edited");
  private static final PseudoClass UNTRANSLATED = PseudoClass.getPseudoClass("untranslated");

  private final TranscriptListView list;
  private final Label time = new Label();
  private final Label examTag = new Label("Viene en el examen");
  private final Label text = new Label();
  private final Label translated = new Label();
  private final TextArea editor = new TextArea();
  private final VBox body = new VBox(6);
  private final Icon markIcon = new Icon(Icon.Glyph.BOOKMARK_OUTLINE, 16);
  private final Button mark = new Button();
  private final HBox box = new HBox(12, time, body, mark);
  private final InvalidationListener activeListener = o -> updateActive();
  private boolean editing;

  TranscriptCell(TranscriptListView list) {
    this.list = list;
    getStyleClass().add("transcript-cell");
    time.getStyleClass().add("timestamp");
    time.setMinWidth(54);
    examTag.getStyleClass().add("exam-tag");
    text.getStyleClass().add("transcript-text");
    text.setWrapText(true);
    text.setMaxWidth(Double.MAX_VALUE);
    translated.getStyleClass().add("transcript-translation");
    translated.setWrapText(true);
    translated.setMaxWidth(Double.MAX_VALUE);
    editor.getStyleClass().add("transcript-editor");
    editor.setWrapText(true);
    editor.setPrefRowCount(3);
    body.getChildren().add(text);
    HBox.setHgrow(body, Priority.ALWAYS);
    box.setAlignment(Pos.TOP_LEFT);
    mark.getStyleClass().addAll("btn", "icon-button", "mark-button");
    mark.setGraphic(markIcon);
    mark.setTooltip(new Tooltip("Marcar párrafo (M)"));
    mark.setFocusTraversable(false);
    mark.setOnAction(e -> {
      if (getItem() != null) {
        list.toggleBookmark(getItem());
      }
    });
    // Wrap to the list's width (minus the time column, button and scrollbar).
    body.prefWidthProperty().bind(list.widthProperty().subtract(150));
    setPrefWidth(0);
    list.activeSegmentIdProperty().addListener(activeListener);

    setOnMouseClicked(e -> {
      Segment s = getItem();
      if (s == null || editing || e.getButton() != MouseButton.PRIMARY) {
        return;
      }
      if (e.getClickCount() == 2) {
        startEdit(s);
      } else if (e.getClickCount() == 1) {
        list.seek(s);
      }
    });
    editor.setOnKeyPressed(e -> {
      if (e.getCode() == KeyCode.ESCAPE) {
        stopEdit();
        e.consume();
      } else if (e.getCode() == KeyCode.ENTER && !e.isShiftDown()) {
        commitEdit();
        e.consume();
      }
    });
    editor
        .focusedProperty()
        .addListener((obs, was, now) -> {
          if (!now && editing) {
            commitEdit();
          }
        });
  }

  @Override
  protected void updateItem(Segment s, boolean empty) {
    super.updateItem(s, empty);
    editing = false;
    body.getChildren().setAll(text);
    if (empty || s == null) {
      setGraphic(null);
      setText(null);
      setAccessibleText(null);
      pseudoClassStateChanged(MARKED, false);
      pseudoClassStateChanged(EXAM, false);
      pseudoClassStateChanged(EDITED, false);
      pseudoClassStateChanged(ACTIVE, false);
      pseudoClassStateChanged(UNTRANSLATED, false);
      return;
    }
    time.setText(SegmentCell.formatTime(s.startMs()));
    String translation = list.translationOf(s);
    dev.voxnote.model.state.TranslationState.View view = list.viewProperty().get();
    boolean showSpanish = view == dev.voxnote.model.state.TranslationState.View.SPANISH;
    boolean both = view == dev.voxnote.model.state.TranslationState.View.BOTH;
    text.setText(showSpanish && translation != null ? translation : s.text());
    pseudoClassStateChanged(UNTRANSLATED, (showSpanish || both) && translation == null);
    translated.setText(translation == null ? "" : translation);
    boolean marked = list.bookmarkOf(s).isPresent();
    boolean exam = list.isExam(s);
    body.getChildren().setAll(content(exam, both && translation != null));
    markIcon.setGlyph(marked ? Icon.Glyph.BOOKMARK : Icon.Glyph.BOOKMARK_OUTLINE);
    mark.setAccessibleText(marked ? "Quitar marcador" : "Marcar párrafo");
    pseudoClassStateChanged(MARKED, marked);
    pseudoClassStateChanged(EXAM, exam);
    pseudoClassStateChanged(EDITED, s.edited());
    setAccessibleText(
        time.getText()
            + ". "
            + text.getText()
            + (both && translation != null ? ". Traducción: " + translation : ""));
    updateActive();
    setText(null);
    setGraphic(box);
  }

  private void updateActive() {
    Segment s = getItem();
    pseudoClassStateChanged(
        ACTIVE, s != null && !isEmpty() && s.id() == list.activeSegmentIdProperty().get());
  }

  private void startEdit(Segment s) {
    editing = true;
    editor.setText(s.text());
    body.getChildren().setAll(editor);
    editor.requestFocus();
    editor.positionCaret(editor.getLength());
  }

  private void commitEdit() {
    Segment s = getItem();
    if (!editing || s == null) {
      return;
    }
    String fixed = editor.getText();
    if (fixed.strip().equals(s.text())) {
      stopEdit();
    } else if (list.edit(s, fixed)) {
      editing = false;
    }
  }

  private void stopEdit() {
    editing = false;
    Segment s = getItem();
    boolean both =
        s != null
            && list.viewProperty().get() == dev.voxnote.model.state.TranslationState.View.BOTH
            && list.translationOf(s) != null;
    body.getChildren().setAll(content(s != null && list.isExam(s), both));
    list.requestFocus();
  }

  /** Exam tag, text and, in Ambos, the translation under it. */
  private java.util.List<javafx.scene.Node> content(boolean exam, boolean withTranslation) {
    java.util.List<javafx.scene.Node> nodes = new java.util.ArrayList<>();
    if (exam) {
      nodes.add(examTag);
    }
    nodes.add(text);
    if (withTranslation) {
      nodes.add(translated);
    }
    return nodes;
  }
}
