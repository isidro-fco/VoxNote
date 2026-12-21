package dev.voxnote.model.state;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/** The link downloader (yt-dlp) shown in Configuración (ADR-020). */
public final class LinkToolState {

  private final FxDispatcher fx;
  private final StringProperty version = new SimpleStringProperty("");
  private final StringProperty runtime = new SimpleStringProperty("");
  private final BooleanProperty installed = new SimpleBooleanProperty(false);
  private final BooleanProperty busy = new SimpleBooleanProperty(false);

  public LinkToolState(FxDispatcher fx) {
    this.fx = fx;
  }

  /** Written by the service: the version, or empty when it is not installed. */
  public void setVersion(String v) {
    fx.execute(() -> {
      version.set(v == null ? "" : v);
      installed.set(v != null && !v.isBlank());
    });
  }

  /** Written by the service: the JavaScript runtime for YouTube, or empty when there is none. */
  public void setRuntime(String r) {
    fx.execute(() -> runtime.set(r == null ? "" : r));
  }

  public StringProperty runtimeProperty() {
    return runtime;
  }

  public void setBusy(boolean b) {
    fx.execute(() -> busy.set(b));
  }

  public StringProperty versionProperty() {
    return version;
  }

  public BooleanProperty installedProperty() {
    return installed;
  }

  /** True while it is being checked or updated. */
  public BooleanProperty busyProperty() {
    return busy;
  }
}
