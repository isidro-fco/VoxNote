package dev.voxnote.model.state;

import dev.voxnote.model.domain.ComputeDevice;
import dev.voxnote.model.domain.DeviceMode;
import dev.voxnote.model.domain.ModelInfo;
import dev.voxnote.model.domain.PrecisionTier;
import java.util.List;
import java.util.Objects;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.ObservableMap;

/**
 * State of the Configuración screen: installed models, downloads in progress and the transcription
 * preferences (ROADMAP §5.3, §8.3, §8.4). Updated by the model service; the view only reads it.
 */
public final class ModelsState {

  /** Where a model is in its life cycle. */
  public enum Phase {
    NOT_INSTALLED,
    QUEUED,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    INSTALLED,
    FAILED
  }

  /**
   * One catalog model as the UI shows it.
   *
   * @param progress 0..1 while downloading or verifying (also how much a paused download has)
   * @param error the last error, or empty
   */
  public record Entry(ModelInfo info, Phase phase, double progress, String error) {
    public Entry {
      Objects.requireNonNull(info, "info");
      Objects.requireNonNull(phase, "phase");
      error = error == null ? "" : error;
    }

    public boolean installed() {
      return phase == Phase.INSTALLED;
    }

    /** Downloading, queued or verifying: the user can pause or cancel. */
    public boolean busy() {
      return phase == Phase.QUEUED || phase == Phase.DOWNLOADING || phase == Phase.VERIFYING;
    }
  }

  private final FxDispatcher fx;
  private final ObservableMap<String, Entry> entries = FXCollections.observableHashMap();
  private final ObjectProperty<PrecisionTier> tier =
      new SimpleObjectProperty<>(PrecisionTier.BALANCED);
  private final ObjectProperty<DeviceMode> deviceMode = new SimpleObjectProperty<>(DeviceMode.AUTO);
  private final IntegerProperty threads = new SimpleIntegerProperty(0);
  private final IntegerProperty maxThreads =
      new SimpleIntegerProperty(Runtime.getRuntime().availableProcessors());
  private final ObservableList<ComputeDevice> devices = FXCollections.observableArrayList();
  private final StringProperty devicesMessage = new SimpleStringProperty("");
  private final BooleanProperty probing = new SimpleBooleanProperty(false);

  public ModelsState(FxDispatcher fx) {
    this.fx = fx;
  }

  // --- read by the view ---

  public ObservableMap<String, Entry> entries() {
    return entries;
  }

  public ObjectProperty<PrecisionTier> tierProperty() {
    return tier;
  }

  public ObjectProperty<DeviceMode> deviceModeProperty() {
    return deviceMode;
  }

  /** Processor threads; 0 = automatic. */
  public IntegerProperty threadsProperty() {
    return threads;
  }

  public IntegerProperty maxThreadsProperty() {
    return maxThreads;
  }

  public ObservableList<ComputeDevice> devices() {
    return devices;
  }

  /** Why the device list is empty (e.g. engine missing), or empty. */
  public StringProperty devicesMessageProperty() {
    return devicesMessage;
  }

  public BooleanProperty probingProperty() {
    return probing;
  }

  // --- written by the service (any thread) ---

  public void put(Entry entry) {
    fx.execute(() -> entries.put(entry.info().id(), entry));
  }

  public void setPreferences(PrecisionTier t, DeviceMode mode, int threadCount) {
    fx.execute(() -> {
      tier.set(t);
      deviceMode.set(mode);
      threads.set(threadCount);
    });
  }

  public void setProbing(boolean value) {
    fx.execute(() -> probing.set(value));
  }

  public void setDevices(List<ComputeDevice> list, String message) {
    List<ComputeDevice> copy = List.copyOf(list);
    fx.execute(() -> {
      devices.setAll(copy);
      devicesMessage.set(message == null ? "" : message);
      probing.set(false);
    });
  }
}
