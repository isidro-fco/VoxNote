package dev.voxnote.view.control;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.state.TranslationState;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.ObservableMap;
import javafx.scene.control.ListView;

/**
 * The transcript (ROADMAP §10.6): a virtualized list of {@link TranscriptCell}s, so thousands of
 * paragraphs scroll without lag. It shows which paragraph is playing and which are marked; what the
 * user does goes to the handlers set by the controller.
 */
public final class TranscriptListView extends ListView<Segment> {

  private final LongProperty activeSegmentId = new SimpleLongProperty(this, "activeSegmentId", -1);
  private final ObservableList<Bookmark> bookmarks = FXCollections.observableArrayList();
  private final ObservableMap<Long, String> translations = FXCollections.observableHashMap();
  private final ObjectProperty<TranslationState.View> view =
      new SimpleObjectProperty<>(this, "view", TranslationState.View.ORIGINAL);
  private final StringProperty query = new SimpleStringProperty(this, "query", "");
  private Consumer<Segment> onSeek = s -> {};
  private Consumer<Segment> onToggleBookmark = s -> {};
  private BiPredicate<Segment, String> onEdit = (s, t) -> false;
  private java.util.function.BiConsumer<SegmentAction, Segment> onAction = (a, s) -> {};

  /** What the paragraph menu asks for (besides editing, which the cell does itself). */
  public enum SegmentAction {
    ADD_BELOW,
    MERGE_WITH_NEXT,
    DELETE
  }

  public TranscriptListView() {
    getStyleClass().add("transcript-list");
    setCellFactory(list -> new TranscriptCell(this));
    bookmarks.addListener((ListChangeListener<Bookmark>) c -> refresh());
    translations.addListener((MapChangeListener<Long, String>) c -> refresh());
    view.addListener(o -> refresh());
    query.addListener(o -> refresh());
    setAccessibleText("Transcripción");
  }

  public LongProperty activeSegmentIdProperty() {
    return activeSegmentId;
  }

  /** The lesson's bookmarks; bind with {@code Bindings.bindContent}. */
  public ObservableList<Bookmark> getBookmarks() {
    return bookmarks;
  }

  /** Translated text by segment id (ADR-020); bind with {@code Bindings.bindContent}. */
  public ObservableMap<Long, String> getTranslations() {
    return translations;
  }

  /** The search of the lesson: its words are highlighted in the paragraphs. */
  public StringProperty queryProperty() {
    return query;
  }

  /** Original, Español or Ambos. */
  public ObjectProperty<TranslationState.View> viewProperty() {
    return view;
  }

  /** The translation of a paragraph, or null. */
  public String translationOf(Segment s) {
    return translations.get(s.id());
  }

  public Optional<Bookmark> bookmarkOf(Segment s) {
    return bookmarks.stream()
        .filter(b -> b.segmentId() != null && b.segmentId() == s.id())
        .findFirst();
  }

  public boolean isExam(Segment s) {
    return bookmarkOf(s).map(b -> b.tag() == BookmarkTag.EXAM).orElse(false);
  }

  /** Click on a paragraph. */
  public void setOnSeek(Consumer<Segment> handler) {
    onSeek = handler;
  }

  /** Click on a paragraph's bookmark button. */
  public void setOnToggleBookmark(Consumer<Segment> handler) {
    onToggleBookmark = handler;
  }

  /** A corrected text; return false to keep editing (e.g. it was empty). */
  public void setOnEdit(BiPredicate<Segment, String> handler) {
    onEdit = handler;
  }

  /** A choice from a paragraph's menu (⋯ or right click). */
  public void setOnSegmentAction(java.util.function.BiConsumer<SegmentAction, Segment> handler) {
    onAction = handler;
  }

  void action(SegmentAction action, Segment s) {
    onAction.accept(action, s);
  }

  /** True when {@code s} is the last paragraph shown (it cannot be joined with a next one). */
  boolean isLast(Segment s) {
    return !getItems().isEmpty() && getItems().getLast().id() == s.id();
  }

  void seek(Segment s) {
    onSeek.accept(s);
  }

  void toggleBookmark(Segment s) {
    onToggleBookmark.accept(s);
  }

  boolean edit(Segment s, String text) {
    return onEdit.test(s, text);
  }

  /** Scrolls so the active paragraph is the second one shown, if it is in the list. */
  public void scrollToActive() {
    long id = activeSegmentId.get();
    for (int i = 0; i < getItems().size(); i++) {
      if (getItems().get(i).id() == id) {
        scrollTo(Math.max(0, i - 1));
        return;
      }
    }
  }
}
