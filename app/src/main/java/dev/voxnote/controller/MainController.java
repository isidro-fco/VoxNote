package dev.voxnote.controller;

import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.state.AppState;
import dev.voxnote.model.state.HomeState;
import dev.voxnote.model.state.LiveState;
import dev.voxnote.view.control.Toast;
import dev.voxnote.view.layout.Breakpoint;
import dev.voxnote.view.layout.Responsive;
import java.util.Locale;
import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Main window: sidebar + content area. Switches the sidebar between full, compact and hidden
 * (overlay) modes by breakpoint, as described in ROADMAP §10.8.
 */
public final class MainController {

  /** How the sidebar is shown. */
  public enum SidebarMode {
    /** 240 px with labels (lg and up). */
    FULL,
    /** 72 px, icons with tooltips (md). */
    COMPACT,
    /** Hidden; the menu button opens it over the content (xs, sm). */
    HIDDEN
  }

  private static final PseudoClass COMPACT = PseudoClass.getPseudoClass("compact");
  private static final PseudoClass OVERLAY = PseudoClass.getPseudoClass("overlay");

  @FXML private StackPane appRoot;
  @FXML private BorderPane shell;
  @FXML private VBox sidebar;
  @FXML private Region scrim;
  @FXML private StackPane overlayHost;
  @FXML private Button menuButton;
  @FXML private Label breakpointLabel;
  @FXML private ToggleGroup navGroup;
  @FXML private VBox subjectList;
  @FXML private StackPane contentHost;
  @FXML private Toast toast;
  @FXML private ToggleButton navHome;
  @FXML private ToggleButton navBookmarks;
  @FXML private ToggleButton navSearch;
  @FXML private ToggleButton navSettings;

  private final HomeState home;
  private final AppState app;
  private final Navigator navigator;
  private final LiveState live;

  /** True while the selection is changed from code, not by a click. */
  private boolean syncingNav;

  private SidebarMode mode;
  private boolean overlayOpen;

  public MainController(HomeState home, AppState app, Navigator navigator, LiveState live) {
    this.live = live;
    this.home = home;
    this.app = app;
    this.navigator = navigator;
  }

  @FXML
  private void initialize() {
    home.subjects().addListener((ListChangeListener<Subject>) c -> renderSubjects());
    home.lessonCounts().addListener((MapChangeListener<Long, Integer>) c -> renderSubjects());
    renderSubjects();
    app.toastSerialProperty().addListener(o -> toast.show(app.toastProperty().get()));

    // Sidebar navigation. On the lesson screen no item is selected.
    navGroup
        .selectedToggleProperty()
        .addListener((obs, old, now) -> {
          if (syncingNav) {
            return;
          }
          if (now == null) {
            if (old != null) {
              navGroup.selectToggle(old); // keep it selected when clicked again
            }
            return;
          }
          Navigator.Screen target = screenOf(now);
          if (target != navigator.getCurrent()) {
            navigator.open(target);
          }
          closeOverlay();
        });
    navigator
        .currentProperty()
        .addListener((obs, old, screen) -> {
          syncNav(screen);
          renderSubjects();
        });
    navigator.attach(contentHost);
    appRoot
        .sceneProperty()
        .addListener((obs, old, scene) -> {
          if (scene != null) {
            attach(scene);
          }
        });
    appRoot.setOnKeyPressed(e -> {
      if (e.getCode() == KeyCode.ESCAPE && overlayOpen) {
        closeOverlay();
      }
    });
  }

  private Navigator.Screen screenOf(Object toggle) {
    if (toggle == navBookmarks) {
      return Navigator.Screen.BOOKMARKS;
    }
    if (toggle == navSearch) {
      return Navigator.Screen.SEARCH;
    }
    return toggle == navSettings ? Navigator.Screen.SETTINGS : Navigator.Screen.HOME;
  }

  private void syncNav(Navigator.Screen screen) {
    syncingNav = true;
    try {
      switch (screen) {
        case HOME -> navGroup.selectToggle(navHome);
        case BOOKMARKS -> navGroup.selectToggle(navBookmarks);
        case SEARCH -> navGroup.selectToggle(navSearch);
        case SETTINGS -> navGroup.selectToggle(navSettings);
        case LESSON, LIVE, ONBOARDING, SUBJECT -> navGroup.selectToggle(null);
      }
    } finally {
      syncingNav = false;
    }
  }

  @FXML
  private void onNewTranscription() {
    closeOverlay();
    navigator.withHome(HomeController::chooseFiles);
  }

  /** Window-wide shortcuts (ROADMAP §9.8); the lesson screen adds its own. */
  private void onGlobalKey(KeyEvent e) {
    if (!e.isShortcutDown()) {
      return;
    }
    if (e.getCode() == KeyCode.O) {
      onNewTranscription();
      e.consume();
    } else if (e.getCode() == KeyCode.F && e.isShiftDown()) {
      navigator.open(Navigator.Screen.SEARCH);
      e.consume();
    } else if (e.getCode() == KeyCode.R) {
      closeOverlay();
      if (live.isActive()) {
        navigator.openLive(); // back to the recording in progress
      } else {
        navigator.withHome(HomeController::startRecording);
      }
      e.consume();
    }
  }

  /** Current sidebar mode. */
  public SidebarMode getSidebarMode() {
    return mode;
  }

  public boolean isOverlayOpen() {
    return overlayOpen;
  }

  /** Sidebar mode for a breakpoint. */
  public static SidebarMode modeFor(Breakpoint bp) {
    if (bp.isAtLeast(Breakpoint.LG)) {
      return SidebarMode.FULL;
    }
    return bp == Breakpoint.MD ? SidebarMode.COMPACT : SidebarMode.HIDDEN;
  }

  private void attach(Scene scene) {
    scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onGlobalKey);
    Responsive responsive = Responsive.install(scene);
    responsive.currentBreakpointProperty().addListener((obs, old, bp) -> applyMode(modeFor(bp)));
    applyMode(modeFor(responsive.getCurrentBreakpoint()));
    breakpointLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () ->
                    responsive.getCurrentBreakpoint().name().toLowerCase(Locale.ROOT)
                        + " · "
                        + Math.round(scene.getWidth())
                        + " px",
                scene.widthProperty(),
                responsive.currentBreakpointProperty()));
  }

  private void applyMode(SidebarMode newMode) {
    if (newMode == mode) {
      return;
    }
    mode = newMode;
    closeOverlay();
    sidebar.pseudoClassStateChanged(COMPACT, newMode == SidebarMode.COMPACT);
    setCompactLabelsShown(newMode != SidebarMode.COMPACT);
    shell.setLeft(newMode == SidebarMode.HIDDEN ? null : sidebar);
  }

  @FXML
  private void onToggleMenu() {
    if (overlayOpen) {
      closeOverlay();
    } else {
      openOverlay();
    }
  }

  @FXML
  private void onScrimClicked(MouseEvent event) {
    closeOverlay();
  }

  private void openOverlay() {
    if (mode != SidebarMode.HIDDEN) {
      return;
    }
    overlayOpen = true;
    sidebar.pseudoClassStateChanged(OVERLAY, true);
    overlayHost.getChildren().setAll(sidebar);
    scrim.setVisible(true);
    sidebar.requestFocus();
  }

  private void closeOverlay() {
    if (!overlayOpen) {
      return;
    }
    overlayOpen = false;
    sidebar.pseudoClassStateChanged(OVERLAY, false);
    overlayHost.getChildren().clear();
    scrim.setVisible(false);
    menuButton.requestFocus();
  }

  private void setCompactLabelsShown(boolean shown) {
    for (Node node : sidebar.lookupAll(".hide-compact")) {
      node.setVisible(shown);
      node.setManaged(shown);
    }
  }

  private static final javafx.css.PseudoClass SELECTED =
      javafx.css.PseudoClass.getPseudoClass("selected");

  private void renderSubjects() {
    if (home.subjects().isEmpty()) {
      Label empty = new Label("Aún no hay materias");
      empty.getStyleClass().add("sidebar-section");
      subjectList.getChildren().setAll(empty);
      return;
    }
    subjectList
        .getChildren()
        .setAll(
            home.subjects().stream()
                .map(s -> {
                  Region dot = new Region();
                  dot.getStyleClass().add("subject-dot");
                  dot.setStyle("-fx-background-color: " + s.color() + ";");
                  Label name = new Label(s.name());
                  name.getStyleClass().add("subject-item-name");
                  name.setMaxWidth(Double.MAX_VALUE);
                  HBox.setHgrow(name, Priority.ALWAYS);
                  int n = home.lessonCounts().getOrDefault(s.id(), 0);
                  Label count = new Label(Integer.toString(n));
                  count.getStyleClass().add("subject-count");
                  HBox row = new HBox(10, dot, name, count);
                  row.getStyleClass().add("subject-item");
                  row.setAccessibleText(s.name() + ", " + (n == 1 ? "1 clase" : n + " clases"));
                  row.setFocusTraversable(true);
                  row.setOnMouseClicked(e -> {
                    closeOverlay();
                    navigator.openSubject(s.id());
                  });
                  row.setOnKeyPressed(e -> {
                    if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) {
                      closeOverlay();
                      navigator.openSubject(s.id());
                      e.consume();
                    }
                  });
                  row.pseudoClassStateChanged(SELECTED, navigator.currentSubjectId() == s.id());
                  return row;
                })
                .toList());
  }
}
