package dev.voxnote.view.dialog;

import java.util.List;
import java.util.Optional;
import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.scene.Node;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/** Small dialogs to rename a class, write a paragraph or choose a subject. */
public final class EditDialogs {

  private EditDialogs() {}

  /** One line of text, prefilled with {@code initial}. Empty when cancelled. */
  public static Optional<String> askLine(
      Window owner, String title, String label, String initial, String confirmText) {
    TextField field = new TextField(initial == null ? "" : initial);
    field.setPrefColumnCount(32);
    return ask(owner, title, label, field, confirmText);
  }

  /** A paragraph of text (Enter makes a new line). Empty when cancelled. */
  public static Optional<String> askParagraph(
      Window owner, String title, String label, String confirmText) {
    TextArea area = new TextArea();
    area.setWrapText(true);
    area.setPrefRowCount(4);
    area.setPrefColumnCount(40);
    area.getStyleClass().add("transcript-editor");
    return ask(owner, title, label, area, confirmText);
  }

  /** A subject from the list, or a new name typed in. Empty when cancelled. */
  public static Optional<String> askSubject(
      Window owner, String title, List<String> subjects, String current, String confirmText) {
    ComboBox<String> combo = new ComboBox<>(FXCollections.observableArrayList(subjects));
    combo.setEditable(true);
    combo.setMaxWidth(Double.MAX_VALUE);
    combo.getEditor().setText(current == null ? "" : current);
    Dialog<String> dialog = base(owner, title);
    VBox box = new VBox(6, fieldLabel("Materia (elige una o escribe una nueva)"), combo);
    box.setPrefWidth(420);
    dialog.getDialogPane().setContent(box);
    Node ok = buttons(dialog, confirmText);
    ok.disableProperty()
        .bind(
            Bindings.createBooleanBinding(
                () -> combo.getEditor().getText().isBlank(), combo.getEditor().textProperty()));
    dialog.setResultConverter(b ->
        b != null && b.getButtonData() == ButtonBar.ButtonData.OK_DONE
            ? combo.getEditor().getText().strip()
            : null);
    dialog.setOnShown(e -> combo.getEditor().requestFocus());
    return dialog.showAndWait();
  }

  private static Optional<String> ask(
      Window owner, String title, String label, TextInputControl input, String confirmText) {
    Dialog<String> dialog = base(owner, title);
    VBox box = new VBox(6, fieldLabel(label), input);
    box.setPrefWidth(440);
    dialog.getDialogPane().setContent(box);
    Node ok = buttons(dialog, confirmText);
    ok.disableProperty()
        .bind(Bindings.createBooleanBinding(() -> input.getText().isBlank(), input.textProperty()));
    dialog.setResultConverter(b ->
        b != null && b.getButtonData() == ButtonBar.ButtonData.OK_DONE
            ? input.getText().strip()
            : null);
    dialog.setOnShown(e -> {
      input.requestFocus();
      input.selectAll();
    });
    return dialog.showAndWait();
  }

  private static Dialog<String> base(Window owner, String title) {
    Dialog<String> dialog = new Dialog<>();
    if (owner != null) {
      dialog.initOwner(owner);
      if (owner.getScene() != null) {
        dialog.getDialogPane().getStylesheets().setAll(owner.getScene().getStylesheets());
      }
    }
    dialog.setTitle(title);
    dialog.setHeaderText(title);
    dialog.getDialogPane().getStyleClass().add("vx-dialog");
    return dialog;
  }

  private static Node buttons(Dialog<String> dialog, String confirmText) {
    ButtonType ok = new ButtonType(confirmText, ButtonBar.ButtonData.OK_DONE);
    ButtonType cancel = new ButtonType("Cancelar", ButtonBar.ButtonData.CANCEL_CLOSE);
    dialog.getDialogPane().getButtonTypes().setAll(ok, cancel);
    Node okNode = dialog.getDialogPane().lookupButton(ok);
    okNode.getStyleClass().addAll("btn", "btn-primary");
    dialog.getDialogPane().lookupButton(cancel).getStyleClass().addAll("btn", "btn-default");
    return okNode;
  }

  private static Label fieldLabel(String text) {
    Label l = new Label(text);
    l.getStyleClass().add("field-label");
    l.setWrapText(true);
    return l;
  }
}
