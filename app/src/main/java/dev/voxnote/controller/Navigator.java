package dev.voxnote.controller;

import dev.voxnote.view.layout.Responsive;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.util.function.Consumer;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.util.Callback;

/**
 * Shows one screen at a time in the main window's content area (ROADMAP §5.4). Views are loaded
 * once and cached; the lesson screen is reused for every lesson.
 */
public final class Navigator {

  /** Screens of the app. */
  public enum Screen {
    HOME,
    LESSON,
    BOOKMARKS,
    SEARCH,
    SETTINGS,
    LIVE,
    ONBOARDING,
    SUBJECT
  }

  private final Callback<Class<?>, Object> controllerFactory;
  private final ReadOnlyObjectWrapper<Screen> current = new ReadOnlyObjectWrapper<>(Screen.HOME);
  private StackPane host;
  private Parent homeView;
  private HomeController home;
  private Parent lessonView;
  private LessonController lesson;
  private Parent soonView;
  private Parent settingsView;
  private Parent liveView;
  private Parent searchView;
  private SearchController search;
  private Parent subjectView;
  private SubjectController subject;
  private Parent onboardingView;
  private OnboardingController onboarding;
  private Parent bookmarksView;
  private BookmarksController bookmarks;
  private SettingsController settings;

  public Navigator(Callback<Class<?>, Object> controllerFactory) {
    this.controllerFactory = controllerFactory;
  }

  /** Called by the main window with the area where screens go; shows Home. */
  void attach(StackPane contentHost) {
    host = contentHost;
    goHome();
  }

  public ReadOnlyObjectProperty<Screen> currentProperty() {
    return current.getReadOnlyProperty();
  }

  public Screen getCurrent() {
    return current.get();
  }

  public void goHome() {
    if (homeView == null) {
      FXMLLoader loader = loader("home.fxml");
      homeView = load(loader);
      home = loader.getController();
    } else {
      home.onShown(); // marks made in a lesson update the exam notice
    }
    show(Screen.HOME, homeView);
  }

  /** The lesson screen's controller once loaded; for tests in this package. */
  LessonController lessonController() {
    return lesson;
  }

  /** Opens the live recording screen (ROADMAP §9.4). */
  public void openLive() {
    if (liveView == null) {
      liveView = load(loader("live.fxml"));
    }
    show(Screen.LIVE, liveView);
  }

  /** Opens a lesson and starts "Repasar clase" (the exam notice in Inicio). */
  public void openLessonForReview(long lessonId) {
    openLesson(lessonId);
    lesson.startReview();
  }

  /** Opens a lesson at a minute: a search result or a bookmark (ROADMAP §9.7). */
  public void openLessonAt(long lessonId, long atMs) {
    openLesson(lessonId);
    lesson.jumpTo(atMs);
  }

  /** Opens the global search with a query already typed (Ctrl+Shift+F, Inicio's search box). */
  public void openSearch(String query) {
    if (searchView == null) {
      FXMLLoader loader = loader("search.fxml");
      searchView = load(loader);
      search = loader.getController();
    }
    show(Screen.SEARCH, searchView);
    search.onShown(query);
  }

  /** Materia: the classes of one subject (ROADMAP §10.5). */
  public void openSubject(long subjectId) {
    if (subjectView == null) {
      FXMLLoader loader = loader("subject.fxml");
      subjectView = load(loader);
      subject = loader.getController();
    }
    subject.show(subjectId); // first, so the sidebar highlights the right subject
    show(Screen.SUBJECT, subjectView);
  }

  /** The subject open in Materia, or 0. */
  public long currentSubjectId() {
    return current.get() == Screen.SUBJECT && subject != null ? subject.subjectId() : 0;
  }

  /** Primer arranque (ROADMAP §9.1). */
  public void openOnboarding() {
    if (onboardingView == null) {
      FXMLLoader loader = loader("onboarding.fxml");
      onboardingView = load(loader);
      onboarding = loader.getController();
    }
    show(Screen.ONBOARDING, onboardingView);
    onboarding.onShown();
  }

  /** Opens Marcadores (ROADMAP §10.5). */
  public void openBookmarks() {
    if (bookmarksView == null) {
      FXMLLoader loader = loader("bookmarks.fxml");
      bookmarksView = load(loader);
      bookmarks = loader.getController();
    }
    show(Screen.BOOKMARKS, bookmarksView);
    bookmarks.onShown();
  }

  /** Opens the lesson screen at the lesson's last position. */
  public void openLesson(long lessonId) {
    if (lessonView == null) {
      FXMLLoader loader = loader("lesson.fxml");
      lessonView = load(loader);
      lesson = loader.getController();
    }
    if (current.get() == Screen.LESSON) {
      lesson.leave();
    }
    show(Screen.LESSON, lessonView);
    lesson.show(lessonId);
  }

  /** Opens a screen; those still to be designed (ROADMAP §10.5) show a short notice. */
  public void open(Screen screen) {
    switch (screen) {
      case HOME -> goHome();
      case LESSON -> throw new IllegalArgumentException("Use openLesson(id)");
      case LIVE -> openLive();
      case SEARCH -> openSearch("");
      case BOOKMARKS -> openBookmarks();
      case ONBOARDING -> openOnboarding();
      case SUBJECT -> throw new IllegalArgumentException("Use openSubject(id)");
      case SETTINGS -> {
        if (settingsView == null) {
          FXMLLoader loader = loader("settings.fxml");
          settingsView = load(loader);
          settings = loader.getController();
        }
        show(screen, settingsView);
        settings.onShown();
      }
      default -> {
        if (soonView == null) {
          soonView = load(loader("soon.fxml"));
        }
        ((Label) soonView.lookup("#soonTitle")).setText(titleOf(screen));
        show(screen, soonView);
      }
    }
  }

  /** Runs {@code action} with the Home controller, showing Home first. */
  public void withHome(Consumer<HomeController> action) {
    goHome();
    action.accept(home);
  }

  static String titleOf(Screen screen) {
    return switch (screen) {
      case HOME -> "Inicio";
      case LESSON -> "Clase";
      case BOOKMARKS -> "Marcadores";
      case SEARCH -> "Buscar en todas las clases";
      case SETTINGS -> "Configuración";
      case LIVE -> "Clase en vivo";
      case ONBOARDING -> "Bienvenida";
      case SUBJECT -> "Materia";
    };
  }

  private void show(Screen screen, Node view) {
    if (current.get() == Screen.LESSON && screen != Screen.LESSON && lesson != null) {
      lesson.leave();
    }
    host.getChildren().setAll(view);
    current.set(screen);
    if (host.getScene() != null) {
      Responsive.install(host.getScene()).refresh();
    }
  }

  private FXMLLoader loader(String file) {
    URL url = Navigator.class.getResource("/dev/voxnote/fxml/" + file);
    if (url == null) {
      throw new IllegalStateException("Missing view " + file);
    }
    FXMLLoader loader = new FXMLLoader(url);
    loader.setControllerFactory(controllerFactory);
    return loader;
  }

  private static Parent load(FXMLLoader loader) {
    try {
      return loader.load();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
