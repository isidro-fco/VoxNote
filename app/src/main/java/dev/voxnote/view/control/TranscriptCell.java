package dev.voxnote.view.control;

import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.TextMatch;
import dev.voxnote.model.state.TranslationState;
import java.util.List;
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
 * jumps there; double click edits the text (Enter saves, Esc cancels); ⋯ or right click opens the
 * paragraph menu (edit, add below, join with the next, delete).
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
  private final HighlightText text = new HighlightText("transcript-text");
  private final HighlightText translated = new HighlightText("transcript-translation");
  private final TextArea editor = new TextArea();
  private final VBox body = new VBox(6);
  private final Icon markIcon = new Icon(Icon.Glyph.BOOKMARK_OUTLINE, 16);
  private final Button mark = new Button();
  private final Button more = new Button();
  private final HBox actions = new HBox(2, mark, more);
  private final HBox box = new HBox(12, time, body, actions);
  private final javafx.scene.control.MenuItem mergeItem =
      new javafx.scene.control.MenuItem("Unir con el siguiente");
  private final javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
  private final InvalidationListener activeListener = o -> updateActive();
  private boolean editing;

  TranscriptCell(TranscriptListView list) {
    this.list = list;
    getStyleClass().add("transcript-cell");
    time.getStyleClass().add("timestamp");
    time.setMinWidth(54);
    examTag.getStyleClass().add("exam-tag");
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
    more.getStyleClass().addAll("btn", "icon-button", "segment-more-button");
    more.setGraphic(new Icon(Icon.Glyph.MORE, 16));
    more.setTooltip(new Tooltip("Más acciones del párrafo"));
    more.setAccessibleText("Más acciones del párrafo");
    more.setFocusTraversable(false);
    more.setOnAction(e -> {
      if (getItem() != null) {
        prepareMenu();
        menu.show(more, javafx.geometry.Side.BOTTOM, 0, 0);
      }
    });
    javafx.scene.control.MenuItem editItem = new javafx.scene.control.MenuItem("Editar texto");
    editItem.setOnAction(e -> {
      if (getItem() != null) {
        startEdit(getItem());
      }
    });
    javafx.scene.control.MenuItem addItem =
        new javafx.scene.control.MenuItem("Agregar párrafo debajo");
    addItem.setOnAction(e -> act(TranscriptListView.SegmentAction.ADD_BELOW));
    mergeItem.setOnAction(e -> act(TranscriptListView.SegmentAction.MERGE_WITH_NEXT));
    javafx.scene.control.MenuItem deleteItem =
        new javafx.scene.control.MenuItem("Eliminar párrafo");
    deleteItem.getStyleClass().add("menu-danger");
    deleteItem.setOnAction(e -> act(TranscriptListView.SegmentAction.DELETE));
    menu.getItems()
        .addAll(
            editItem, addItem, mergeItem, new javafx.scene.control.SeparatorMenuItem(), deleteItem);
    setOnContextMenuRequested(e -> {
      if (getItem() != null && !editing) {
        prepareMenu();
        menu.show(this, e.getScreenX(), e.getScreenY());
        e.consume();
      }
    });
    // Wrap to the list's width (minus the time column, buttons and scrollbar).
    body.prefWidthProperty().bind(list.widthProperty().subtract(186));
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
    TranslationState.View view = list.viewProperty().get();
    boolean showSpanish = view == TranslationState.View.SPANISH && translation != null;
    String main = showSpanish ? translation : s.text();
    String other = showSpanish ? s.text() : translation;
    String query = list.queryProperty().get();
    List<TextMatch.Range> mainMarks = TextMatch.find(main, query);
    List<TextMatch.Range> otherMarks = TextMatch.find(other, query);
    text.set(main, mainMarks);
    pseudoClassStateChanged(
        UNTRANSLATED, view != TranslationState.View.ORIGINAL && translation == null);
    // Ambos shows the other version always. Original and Español show it only when the search
    // found the paragraph by that version, so every match shows its words highlighted.
    boolean withOther =
        other != null
            && (view == TranslationState.View.BOTH
                || (!TextMatch.matchesAll(main, query) && TextMatch.matchesAll(other, query)));
    translated.set(other == null ? "" : other, otherMarks);
    boolean marked = list.bookmarkOf(s).isPresent();
    boolean exam = list.isExam(s);
    body.getChildren().setAll(content(exam, withOther));
    markIcon.setGlyph(marked ? Icon.Glyph.BOOKMARK : Icon.Glyph.BOOKMARK_OUTLINE);
    mark.setAccessibleText(marked ? "Quitar marcador" : "Marcar párrafo");
    pseudoClassStateChanged(MARKED, marked);
    pseudoClassStateChanged(EXAM, exam);
    pseudoClassStateChanged(EDITED, s.edited());
    setAccessibleText(
        time.getText()
            + ". "
            + text.getText()
            + (withOther ? (showSpanish ? ". Original: " : ". Traducción: ") + other : ""));
    updateActive();
    setText(null);
    setGraphic(box);
  }

  private void updateActive() {
    Segment s = getItem();
    pseudoClassStateChanged(
        ACTIVE, s != null && !isEmpty() && s.id() == list.activeSegmentIdProperty().get());
  }

  private void prepareMenu() {
    mergeItem.setDisable(getItem() == null || list.isLast(getItem()));
  }

  private void act(TranscriptListView.SegmentAction action) {
    Segment s = getItem();
    if (s != null) {
      list.action(action, s);
    }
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
    if (s != null) {
      updateItem(s, false);
    }
    list.requestFocus();
  }

  /** Exam tag, text and, under it, the other version (translation or original). */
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
