package dev.voxnote.view.dialog;

import java.util.Optional;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.stage.Window;

/** A yes/no question styled like the rest of the app (e.g. "¿Descargar este modelo?"). */
public final class ConfirmDialog {

  private ConfirmDialog() {}

  /** True when the user chose {@code confirmText}. */
  public static boolean ask(
      Window owner, String title, String header, String body, String confirmText) {
    Dialog<Boolean> dialog = new Dialog<>();
    if (owner != null) {
      dialog.initOwner(owner);
      if (owner.getScene() != null) {
        dialog.getDialogPane().getStylesheets().setAll(owner.getScene().getStylesheets());
      }
    }
    dialog.setTitle(title);
    dialog.setHeaderText(header);
    dialog.getDialogPane().getStyleClass().add("vx-dialog");
    Label content = new Label(body);
    content.setWrapText(true);
    content.setMaxWidth(440);
    content.getStyleClass().add("card-text");
    dialog.getDialogPane().setContent(content);
    ButtonType ok = new ButtonType(confirmText, ButtonBar.ButtonData.OK_DONE);
    ButtonType cancel = new ButtonType("Cancelar", ButtonBar.ButtonData.CANCEL_CLOSE);
    dialog.getDialogPane().getButtonTypes().setAll(ok, cancel);
    dialog.getDialogPane().lookupButton(ok).getStyleClass().addAll("btn", "btn-primary");
    dialog.getDialogPane().lookupButton(cancel).getStyleClass().addAll("btn", "btn-default");
    dialog.setResultConverter(b -> b == ok);
    Optional<Boolean> answer = dialog.showAndWait();
    return answer.orElse(false);
  }
}
