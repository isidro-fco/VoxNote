package dev.voxnote;

import dev.voxnote.view.Theme;
import dev.voxnote.view.layout.Responsive;
import java.io.IOException;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

/** JavaFX entry point. */
public final class VoxNoteApp extends Application {

  static final double MIN_WIDTH = 720;
  static final double MIN_HEIGHT = 560;
  static final double DEFAULT_WIDTH = 1280;
  static final double DEFAULT_HEIGHT = 800;

  static {
    // Before any logger exists: logback.xml writes to <data folder>/logs.
    if (System.getProperty("voxnote.logs") == null) {
      System.setProperty(
          "voxnote.logs", dev.voxnote.model.AppPaths.detect().logs().toAbsolutePath().toString());
    }
  }

  private AppContext context;

  @Override
  public void init() {
    context = AppContext.create();
  }

  @Override
  public void start(Stage stage) throws IOException {
    Scene scene = createMainScene(context, DEFAULT_WIDTH, DEFAULT_HEIGHT);
    stage.setTitle("VoxNote");
    stage.getIcons().addAll(Theme.appIcons());
    stage.setMinWidth(MIN_WIDTH);
    stage.setMinHeight(MIN_HEIGHT);
    stage.setScene(scene);
    stage.show();
    context.start();
    if (context.onboardingNeeded()) {
      context.navigator().openOnboarding();
    }
  }

  @Override
  public void stop() {
    if (context != null) {
      context.close();
    }
  }

  /** Builds the main window's scene. Also used by UI tests. */
  public static Scene createMainScene(AppContext context, double width, double height)
      throws IOException {
    Theme.loadFonts();
    FXMLLoader loader = new FXMLLoader(VoxNoteApp.class.getResource("fxml/main.fxml"));
    loader.setControllerFactory(context::createController);
    Parent root = loader.load();
    Scene scene = new Scene(root, width, height);
    Theme.apply(scene);
    Responsive.install(scene);
    return scene;
  }

  public static void main(String[] args) {
    launch(VoxNoteApp.class, args);
  }
}
