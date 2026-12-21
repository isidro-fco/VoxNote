package dev.voxnote.model.state;

import dev.voxnote.model.service.TranslationEvents;
import java.util.HashMap;
import java.util.Map;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableMap;

/**
 * Translation of the open lesson (ADR-020): what the transcript shows in Original, Español or
 * Ambos, and the "Traducir" control. Events about other lessons are ignored.
 */
public final class TranslationState implements TranslationEvents {

  /** Where the lesson's translation stands. */
  public enum Status {
    /** The study AI model is not installed. */
    UNAVAILABLE,
    /** The class is already in Spanish. */
    NOT_NEEDED,
    /** Nothing translated yet. */
    NONE,
    QUEUED,
    TRANSLATING,
    /** Every paragraph is translated. */
    READY,
    /** Some paragraphs are still missing (failed, cancelled or corrected later). */
    PARTIAL,
    FAILED
  }

  /** Which text the transcript shows. */
  public enum View {
    ORIGINAL,
    SPANISH,
    BOTH
  }

  private final FxDispatcher fx;
  private final LongProperty lessonId = new SimpleLongProperty(0);
  private final ObjectProperty<Status> status = new SimpleObjectProperty<>(Status.NONE);
  private final ObjectProperty<View> view = new SimpleObjectProperty<>(View.ORIGINAL);
  private final DoubleProperty progress = new SimpleDoubleProperty(0);
  private final StringProperty step = new SimpleStringProperty("");
  private final StringProperty message = new SimpleStringProperty("");
  private final StringProperty sourceLanguage = new SimpleStringProperty("");
  private final IntegerProperty missing = new SimpleIntegerProperty(0);
  private final ObservableMap<Long, String> texts = FXCollections.observableHashMap();

  public TranslationState(FxDispatcher fx) {
    this.fx = fx;
  }

  // --- written by services ---

  /**
   * Shows a lesson's translation when it opens.
   *
   * @param languageName name of the lesson's language ("inglés"), for the controls
   * @param missingCount paragraphs without translation
   */
  public void open(
      long id, Status s, String languageName, Map<Long, String> stored, int missingCount) {
    Map<Long, String> copy = new HashMap<>(stored);
    fx.execute(() -> {
      lessonId.set(id);
      status.set(s);
      progress.set(0);
      step.set("");
      message.set("");
      sourceLanguage.set(languageName);
      missing.set(missingCount);
      texts.clear();
      texts.putAll(copy);
      // A translated class opens in Spanish; the choice is kept while it stays open.
      view.set(copy.isEmpty() ? View.ORIGINAL : View.SPANISH);
    });
  }

  public void close() {
    fx.execute(() -> {
      lessonId.set(0);
      texts.clear();
      status.set(Status.NONE);
      view.set(View.ORIGINAL);
      message.set("");
    });
  }

  /** A corrected paragraph lost its translation. */
  public void forget(long segmentId) {
    fx.execute(() -> {
      if (texts.remove(segmentId) != null) {
        missing.set(missing.get() + 1);
        if (status.get() == Status.READY) {
          status.set(Status.PARTIAL);
        }
      }
    });
  }

  @Override
  public void onTranslationQueued(long id) {
    fx.execute(() -> {
      if (id == lessonId.get()) {
        status.set(Status.QUEUED);
        progress.set(0);
        message.set("");
        step.set("En la cola…");
      }
    });
  }

  @Override
  public void onTranslationProgress(long id, double ratio, String text) {
    fx.execute(() -> {
      if (id == lessonId.get()) {
        status.set(Status.TRANSLATING);
        progress.set(ratio);
        step.set(text);
      }
    });
  }

  @Override
  public void onTranslated(long id, Map<Long, String> batch) {
    Map<Long, String> copy = Map.copyOf(batch);
    fx.execute(() -> {
      if (id == lessonId.get()) {
        boolean first = texts.isEmpty();
        texts.putAll(copy);
        missing.set(Math.max(0, missing.get() - copy.size()));
        if (first && view.get() == View.ORIGINAL) {
          view.set(View.BOTH); // the first paragraphs appear under the original
        }
      }
    });
  }

  @Override
  public void onTranslationDone(long id, int missingCount, String text) {
    fx.execute(() -> {
      if (id == lessonId.get()) {
        missing.set(missingCount);
        status.set(missingCount == 0 ? Status.READY : Status.PARTIAL);
        progress.set(1);
        step.set("");
        message.set(text);
      }
    });
  }

  @Override
  public void onTranslationFailed(long id, String text) {
    fx.execute(() -> {
      if (id == lessonId.get()) {
        status.set(texts.isEmpty() ? Status.FAILED : Status.PARTIAL);
        step.set("");
        message.set(text);
      }
    });
  }

  // --- read by the view and controllers ---

  public LongProperty lessonIdProperty() {
    return lessonId;
  }

  public ObjectProperty<Status> statusProperty() {
    return status;
  }

  /** Which text the transcript shows; written by the controller's toggle. */
  public ObjectProperty<View> viewProperty() {
    return view;
  }

  public DoubleProperty progressProperty() {
    return progress;
  }

  public StringProperty stepProperty() {
    return step;
  }

  public StringProperty messageProperty() {
    return message;
  }

  public StringProperty sourceLanguageProperty() {
    return sourceLanguage;
  }

  public IntegerProperty missingProperty() {
    return missing;
  }

  /** Translated text by segment id. */
  public ObservableMap<Long, String> texts() {
    return texts;
  }
}
