package dev.voxnote.view.dialog;

import dev.voxnote.model.domain.Subject;
import dev.voxnote.view.layout.BsCol;
import dev.voxnote.view.layout.BsRow;
import java.util.List;
import java.util.Optional;
import javafx.collections.FXCollections;
import javafx.scene.Node;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/** Asks for the subject and language of the files being imported (ROADMAP §9.2). */
public final class ImportDialog {

  /** A language the user can pick; {@code code} null means "detect". */
  public record Language(String code, String label) {
    @Override
    public String toString() {
      return label;
    }
  }

  public static final List<Language> LANGUAGES =
      List.of(
          new Language("es", "Español"),
          new Language("en", "Inglés"),
          new Language(null, "Detectar automáticamente"));

  /** What the user picked. {@code subjectName} may be new. */
  public record Choice(String subjectName, String languageCode) {}

  private ImportDialog() {}

  public static Optional<Choice> show(Window owner, int fileCount, List<Subject> subjects) {
    return show(
        owner,
        "Importar clases",
        fileCount == 1 ? "Vas a importar 1 archivo" : "Vas a importar " + fileCount + " archivos",
        "Importar",
        subjects);
  }

  /** Subject and language of a class about to be recorded live (ROADMAP §9.4). */
  public static Optional<Choice> showForRecording(Window owner, List<Subject> subjects) {
    return show(
        owner,
        "Grabar clase en vivo",
        "¿De qué materia es la clase?",
        "Empezar a grabar",
        subjects);
  }

  private static Optional<Choice> show(
      Window owner, String title, String header, String okText, List<Subject> subjects) {
    Dialog<Choice> dialog = new Dialog<>();
    dialog.initOwner(owner);
    dialog.setTitle(title);
    dialog.setHeaderText(header);
    if (owner != null && owner.getScene() != null) {
      dialog.getDialogPane().getStylesheets().setAll(owner.getScene().getStylesheets());
    }
    dialog.getDialogPane().getStyleClass().add("vx-dialog");

    ComboBox<String> subject =
        new ComboBox<>(
            FXCollections.observableArrayList(subjects.stream().map(Subject::name).toList()));
    subject.setEditable(true);
    subject.setPromptText("Ej. Bases de datos");
    subject.setMaxWidth(Double.MAX_VALUE);
    if (!subjects.isEmpty()) {
      subject.setValue(subjects.getFirst().name());
    }
    ComboBox<Language> language = new ComboBox<>(FXCollections.observableArrayList(LANGUAGES));
    language.setValue(LANGUAGES.getFirst());
    language.setMaxWidth(Double.MAX_VALUE);

    BsRow row = new BsRow();
    row.setGutter(16);
    row.getChildren()
        .addAll(
            BsCol.of(12).sm(6).content(field("Materia", subject)),
            BsCol.of(12).sm(6).content(field("Idioma de la clase", language)));
    row.setPrefWidth(460);
    dialog.getDialogPane().setContent(row);

    ButtonType importType = new ButtonType(okText, ButtonBar.ButtonData.OK_DONE);
    ButtonType cancelType = new ButtonType("Cancelar", ButtonBar.ButtonData.CANCEL_CLOSE);
    dialog.getDialogPane().getButtonTypes().setAll(cancelType, importType);
    Node ok = dialog.getDialogPane().lookupButton(importType);
    ok.getStyleClass().addAll("btn", "btn-primary");
    dialog.getDialogPane().lookupButton(cancelType).getStyleClass().addAll("btn", "btn-default");
    ok.disableProperty()
        .bind(subject.getEditor().textProperty().isEmpty().and(subject.valueProperty().isNull()));

    dialog.setResultConverter(type -> {
      if (type != importType) {
        return null;
      }
      String name = subject.getEditor().getText();
      if (name == null || name.isBlank()) {
        name = subject.getValue();
      }
      return new Choice(name == null ? "" : name.strip(), language.getValue().code());
    });
    return dialog.showAndWait().filter(c -> !c.subjectName().isBlank());
  }

  private static VBox field(String label, Node input) {
    Label l = new Label(label);
    l.getStyleClass().add("field-label");
    VBox box = new VBox(6, l, input);
    return box;
  }
}
