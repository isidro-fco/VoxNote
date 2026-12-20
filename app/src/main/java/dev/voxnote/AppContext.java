package dev.voxnote;

import dev.voxnote.controller.MainController;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Composition root: creates repositories, services and state at startup and hands them to the
 * controllers through {@link #createController(Class)}. No DI framework, to keep startup light
 * (ROADMAP §5.5).
 */
public final class AppContext implements AutoCloseable {

  private final Map<Class<?>, Supplier<?>> controllers = new HashMap<>();

  private AppContext() {
    controllers.put(MainController.class, MainController::new);
  }

  public static AppContext create() {
    return new AppContext();
  }

  /** Controller factory for {@link javafx.fxml.FXMLLoader#setControllerFactory}. */
  public Object createController(Class<?> type) {
    Supplier<?> supplier = controllers.get(type);
    if (supplier == null) {
      throw new IllegalStateException("No controller registered for " + type.getName());
    }
    return supplier.get();
  }

  @Override
  public void close() {
    // Engines, database and job queue will be shut down here (Phase 1).
  }
}
