package dev.voxnote.model.state;

import java.util.concurrent.Executor;
import javafx.application.Platform;

/**
 * Moves updates from worker threads to the JavaFX thread (ROADMAP §5.3). Controllers never call
 * {@code Platform.runLater} themselves.
 */
@FunctionalInterface
public interface FxDispatcher extends Executor {

  /** Runs on the FX application thread (right away if already on it). */
  static FxDispatcher fx() {
    return task -> {
      if (Platform.isFxApplicationThread()) {
        task.run();
      } else {
        Platform.runLater(task);
      }
    };
  }

  /** Runs on the calling thread; for tests. */
  static FxDispatcher direct() {
    return Runnable::run;
  }
}
