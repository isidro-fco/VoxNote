package dev.voxnote.controller;

import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.service.LessonEditService;
import dev.voxnote.model.service.SubjectService;
import dev.voxnote.model.state.AppState;
import dev.voxnote.model.state.LessonCard;
import dev.voxnote.view.control.Icon;
import dev.voxnote.view.dialog.EditDialogs;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tooltip;
import javafx.stage.Window;

/**
 * The ⋯ menu of a class card (Inicio and the subject screen): open, rename, move to another
 * subject, delete. The lists refresh themselves through {@code HomeState}.
 */
public final class LessonCardMenu {

  private final LessonEditService edits;
  private final SubjectService subjects;
  private final AppState app;
  private final Navigator navigator;
  private final SettingsController.Confirmer confirmer;

  public LessonCardMenu(
      LessonEditService edits,
      SubjectService subjects,
      AppState app,
      Navigator navigator,
      SettingsController.Confirmer confirmer) {
    this.edits = edits;
    this.subjects = subjects;
    this.app = app;
    this.navigator = navigator;
    this.confirmer = confirmer;
  }

  /** The ⋯ button for a card; right click on {@code card} opens the same menu. */
  Button attach(Node card, LessonCard c) {
    Button more = new Button();
    more.getStyleClass().addAll("btn", "icon-button", "card-more-button");
    more.setGraphic(new Icon(Icon.Glyph.MORE, 16));
    more.setTooltip(new Tooltip("Más acciones"));
    more.setAccessibleText("Más acciones de " + c.title());
    more.setFocusTraversable(false);
    more.setOnAction(e -> menu(card, c).show(more, Side.BOTTOM, 0, 0));
    // A click on ⋯ must not also open the class.
    more.setOnMouseClicked(javafx.event.Event::consume);
    card.setOnContextMenuRequested(e -> {
      menu(card, c).show(card, e.getScreenX(), e.getScreenY());
      e.consume();
    });
    return more;
  }

  private ContextMenu menu(Node card, LessonCard c) {
    MenuItem open = new MenuItem("Abrir");
    open.setOnAction(e -> navigator.openLesson(c.id()));
    MenuItem rename = new MenuItem("Renombrar…");
    rename.setOnAction(e ->
        EditDialogs.askLine(
                window(card), "Renombrar clase", "Nombre de la clase", c.title(), "Guardar")
            .ifPresent(t -> rename(c.id(), t)));
    MenuItem move = new MenuItem("Cambiar de materia…");
    move.setOnAction(e ->
        EditDialogs.askSubject(
                window(card),
                "Cambiar de materia",
                subjects.list().stream().map(Subject::name).toList(),
                c.subjectName(),
                "Mover")
            .ifPresent(name -> move(c.id(), name)));
    MenuItem delete = new MenuItem("Eliminar…");
    delete.getStyleClass().add("menu-danger");
    delete.setDisable(c.status().isBusy());
    delete.setOnAction(e -> {
      if (confirmer.ask(
          window(card),
          "Eliminar clase",
          "¿Eliminar «" + c.title() + "»?",
          "Se borran la transcripción, las notas, los marcadores, el resumen, la traducción y el"
              + " audio de la clase. No se puede deshacer.",
          "Eliminar")) {
        delete(c.id());
      }
    });
    return new ContextMenu(open, rename, move, new SeparatorMenuItem(), delete);
  }

  void rename(long lessonId, String title) {
    try {
      edits.rename(lessonId, title);
      app.toast("Clase renombrada");
    } catch (IllegalArgumentException e) {
      app.toast(e.getMessage());
    }
  }

  void move(long lessonId, String subjectName) {
    try {
      app.toast("La clase ahora está en " + edits.moveTo(lessonId, subjectName).name());
    } catch (IllegalArgumentException e) {
      app.toast(e.getMessage());
    }
  }

  void delete(long lessonId) {
    try {
      edits.delete(lessonId);
      app.toast("Clase eliminada");
    } catch (IllegalArgumentException | IllegalStateException e) {
      app.toast(e.getMessage());
    }
  }

  private static Window window(Node node) {
    return node.getScene() == null ? null : node.getScene().getWindow();
  }
}
