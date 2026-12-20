package dev.voxnote.model.state;

import javafx.beans.property.ReadOnlyLongProperty;
import javafx.beans.property.ReadOnlyLongWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

/** App-wide state: the toast shown at the bottom (ROADMAP §5.3, §10.6). */
public final class AppState {

  private final FxDispatcher fx;
  private final ReadOnlyStringWrapper toast = new ReadOnlyStringWrapper("");

  /** Increases with every toast, so the same text twice is shown twice. */
  private final ReadOnlyLongWrapper toastSerial = new ReadOnlyLongWrapper(0);

  public AppState(FxDispatcher fx) {
    this.fx = fx;
  }

  /** Shows a short confirmation; the view hides it after 2.4 s. */
  public void toast(String text) {
    fx.execute(() -> {
      toast.set(text == null ? "" : text);
      toastSerial.set(toastSerial.get() + 1);
    });
  }

  public ReadOnlyStringProperty toastProperty() {
    return toast.getReadOnlyProperty();
  }

  public ReadOnlyLongProperty toastSerialProperty() {
    return toastSerial.getReadOnlyProperty();
  }
}
