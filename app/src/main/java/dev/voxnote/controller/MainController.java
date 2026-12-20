package dev.voxnote.controller;

import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.state.HomeState;
import dev.voxnote.view.layout.Breakpoint;
import dev.voxnote.view.layout.Responsive;
import java.util.Locale;
import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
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

  private final HomeState home;

  private SidebarMode mode;
  private boolean overlayOpen;

  public MainController(HomeState home) {
    this.home = home;
  }

  @FXML
  private void initialize() {
    home.subjects().addListener((ListChangeListener<Subject>) c -> renderSubjects());
    renderSubjects();
    // Keep one navigation item selected at all times.
    navGroup
        .selectedToggleProperty()
        .addListener((obs, old, now) -> {
          if (now == null && old != null) {
            navGroup.selectToggle(old);
          }
        });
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
                  HBox row = new HBox(10, dot, name);
                  row.getStyleClass().add("subject-item");
                  return row;
                })
                .toList());
  }
}
