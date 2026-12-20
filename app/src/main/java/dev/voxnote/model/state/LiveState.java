package dev.voxnote.model.state;

import dev.voxnote.model.domain.Segment;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** A live recording (ROADMAP §9.4): what the recording card and the live view show. */
public final class LiveState {

  private final FxDispatcher fx;
  private final BooleanProperty recording = new SimpleBooleanProperty(false);
  private final BooleanProperty saving = new SimpleBooleanProperty(false);
  private final BooleanProperty ready = new SimpleBooleanProperty(false);
  private final LongProperty lessonId = new SimpleLongProperty(0);
  private final StringProperty title = new SimpleStringProperty("");
  private final StringProperty subjectName = new SimpleStringProperty("");
  private final LongProperty elapsedMs = new SimpleLongProperty(0);
  private final DoubleProperty level = new SimpleDoubleProperty(0);
  private final StringProperty partial = new SimpleStringProperty("");
  private final ObservableList<Segment> segments = FXCollections.observableArrayList();
  private final IntegerProperty marks = new SimpleIntegerProperty(0);
  private final StringProperty deviceName = new SimpleStringProperty("");
  private final LongProperty delayMs = new SimpleLongProperty(-1);
  private final ObservableList<Long> phraseDelays = FXCollections.observableArrayList();
  private final StringProperty message = new SimpleStringProperty("");
  private final BooleanProperty polishAvailable = new SimpleBooleanProperty(false);

  public LiveState(FxDispatcher fx) {
    this.fx = fx;
  }

  // --- written by LiveSessionService (any thread) ---

  public void started(long id, String lessonTitle, String subject, boolean canPolish) {
    fx.execute(() -> {
      lessonId.set(id);
      title.set(lessonTitle);
      subjectName.set(subject);
      elapsedMs.set(0);
      level.set(0);
      partial.set("");
      segments.clear();
      marks.set(0);
      deviceName.set("");
      delayMs.set(-1);
      phraseDelays.clear();
      message.set("");
      polishAvailable.set(canPolish);
      ready.set(false);
      saving.set(false);
      recording.set(true);
    });
  }

  /** The speech model is loaded: text starts to arrive. */
  public void modelReady(String device) {
    fx.execute(() -> {
      ready.set(true);
      deviceName.set(device);
    });
  }

  /** Called a few times a second while recording. */
  public void tick(long ms, double meter) {
    fx.execute(() -> {
      elapsedMs.set(ms);
      level.set(meter);
    });
  }

  /** The text of one phrase, {@code delay} ms after it ended. */
  public void addPhrase(java.util.List<Segment> phrase, long delay) {
    fx.execute(() -> {
      delayMs.set(delay);
      phraseDelays.add(delay);
      segments.addAll(phrase);
      partial.set("");
    });
  }

  public void setPartial(String text) {
    fx.execute(() -> partial.set(text));
  }

  public void marked(int count) {
    fx.execute(() -> marks.set(count));
  }

  public void stopping() {
    fx.execute(() -> {
      recording.set(false);
      saving.set(true);
      partial.set("");
    });
  }

  /** The recording is saved (or failed: {@code text} says why). */
  public void finished(String text) {
    fx.execute(() -> {
      message.set(text == null ? "" : text); // first: listeners of saving read it
      recording.set(false);
      ready.set(false);
      saving.set(false);
    });
  }

  public void say(String text) {
    fx.execute(() -> message.set(text == null ? "" : text));
  }

  // --- read by the view ---

  public BooleanProperty recordingProperty() {
    return recording;
  }

  /** Recording or saving: a session is in progress. */
  public boolean isActive() {
    return recording.get() || saving.get();
  }

  public BooleanProperty savingProperty() {
    return saving;
  }

  public BooleanProperty readyProperty() {
    return ready;
  }

  public LongProperty lessonIdProperty() {
    return lessonId;
  }

  public StringProperty titleProperty() {
    return title;
  }

  public StringProperty subjectNameProperty() {
    return subjectName;
  }

  public LongProperty elapsedMsProperty() {
    return elapsedMs;
  }

  /** Microphone level in [0, 1]. */
  public DoubleProperty levelProperty() {
    return level;
  }

  public StringProperty partialProperty() {
    return partial;
  }

  public ObservableList<Segment> segments() {
    return segments;
  }

  public IntegerProperty marksProperty() {
    return marks;
  }

  public StringProperty deviceNameProperty() {
    return deviceName;
  }

  /** Time from the end of the last phrase to its text on screen, or -1. */
  public LongProperty delayMsProperty() {
    return delayMs;
  }

  /** The delay of every phrase of this recording, in order (for measurements). */
  public ObservableList<Long> phraseDelays() {
    return phraseDelays;
  }

  public StringProperty messageProperty() {
    return message;
  }

  public BooleanProperty polishAvailableProperty() {
    return polishAvailable;
  }
}
