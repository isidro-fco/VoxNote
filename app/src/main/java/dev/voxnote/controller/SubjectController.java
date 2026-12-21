package dev.voxnote.controller;

import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.service.ImportService;
import dev.voxnote.model.service.LibraryService;
import dev.voxnote.model.service.SubjectService;
import dev.voxnote.model.state.AppState;
import dev.voxnote.model.state.HomeState;
import dev.voxnote.model.state.LessonCard;
import dev.voxnote.view.dialog.ImportDialog;
import dev.voxnote.view.layout.BsCol;
import dev.voxnote.view.layout.BsRow;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/** Materia (ROADMAP §10.5): every class of one subject. */
public final class SubjectController {

  private final LibraryService library;
  private final SubjectService subjects;
  private final ImportService imports;
  private final HomeState home;
  private final AppState app;
  private final Navigator navigator;
  private long subjectId;

  @FXML private Region subjectDot;
  @FXML private Label subjectTitle;
  @FXML private Label subjectMeta;
  @FXML private ToggleGroup filterGroup;
  @FXML private ToggleButton filterAll;
  @FXML private ToggleButton filterReady;
  @FXML private ToggleButton filterBusy;
  @FXML private VBox emptyBox;
  @FXML private Label emptyTitle;
  @FXML private Label emptyText;
  @FXML private BsRow lessonRow;

  private LessonCardMenu cardMenu;

  /** Rename, move and delete from the cards (CRUD of classes). */
  public void setCardMenu(LessonCardMenu menu) {
    this.cardMenu = menu;
  }

  public SubjectController(
      LibraryService library,
      SubjectService subjects,
      ImportService imports,
      HomeState home,
      AppState app,
      Navigator navigator) {
    this.library = library;
    this.subjects = subjects;
    this.imports = imports;
    this.home = home;
    this.app = app;
    this.navigator = navigator;
  }

  @FXML
  private void initialize() {
    filterGroup
        .selectedToggleProperty()
        .addListener((obs, was, is) -> {
          if (is == null) {
            was.setSelected(true);
          } else {
            render();
          }
        });
    // Lessons change status while this screen is open (a transcription finishing).
    home.recent().addListener((javafx.collections.ListChangeListener<LessonCard>) c -> render());
  }

  long subjectId() {
    return subjectId;
  }

  void show(long id) {
    subjectId = id;
    filterAll.setSelected(true);
    render();
  }

  void render() {
    if (subjectId == 0) {
      return;
    }
    Subject subject =
        subjects.list().stream().filter(s -> s.id() == subjectId).findFirst().orElse(null);
    if (subject == null) {
      navigator.goHome();
      return;
    }
    subjectDot.setStyle("-fx-background-color: " + subject.color() + ";");
    subjectTitle.setText(subject.name());
    List<LessonCard> all = library.bySubject(subjectId);
    long ready = all.stream().filter(c -> c.status() == LessonStatus.READY).count();
    subjectMeta.setText(meta(all.size(), ready));
    List<LessonCard> shown =
        filterReady.isSelected()
            ? all.stream().filter(c -> c.status() == LessonStatus.READY).toList()
            : filterBusy.isSelected()
                ? all.stream().filter(c -> c.status() != LessonStatus.READY).toList()
                : all;
    lessonRow
        .getChildren()
        .setAll(shown.stream().map(c -> BsCol.of(12).md(6).lg(4).xxl(3).content(card(c))).toList());
    boolean empty = shown.isEmpty();
    emptyBox.setVisible(empty);
    emptyBox.setManaged(empty);
    if (all.isEmpty()) {
      emptyTitle.setText("Esta materia todavía no tiene clases");
      emptyText.setText("Importa una grabación o graba la próxima clase en vivo.");
    } else if (empty) {
      emptyTitle.setText(
          filterReady.isSelected() ? "Ninguna clase lista todavía" : "Nada en proceso");
      emptyText.setText("Cambia el filtro para ver las demás.");
    }
  }

  static String meta(int total, long ready) {
    if (total == 0) {
      return "Sin clases";
    }
    String t = total == 1 ? "1 clase" : total + " clases";
    return ready == total ? t : t + " · " + ready + (ready == 1 ? " lista" : " listas");
  }

  private VBox card(LessonCard c) {
    Label title = new Label(c.title());
    title.getStyleClass().add("card-title");
    title.setWrapText(true);
    Label detail = new Label(HomeController.cardDetail(c));
    detail.getStyleClass().add("timestamp");
    VBox box = new VBox(title, detail);
    if (cardMenu != null) {
      HBox.setHgrow(title, javafx.scene.layout.Priority.ALWAYS);
      title.setMaxWidth(Double.MAX_VALUE);
      HBox head = new HBox(8, title, cardMenu.attach(box, c));
      head.getStyleClass().add("card-head");
      box.getChildren().setAll(head, detail);
    }
    box.getStyleClass().addAll("panel", "resume-card");
    box.setOnMouseClicked(e -> {
      if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
        navigator.openLesson(c.id());
      }
    });
    box.setAccessibleText("Abrir " + c.title());
    return box;
  }

  @FXML
  private void onImport() {
    FileChooser chooser = new FileChooser();
    chooser.setTitle("Importar clases");
    List<File> files = chooser.showOpenMultipleDialog(subjectTitle.getScene().getWindow());
    if (files == null || files.isEmpty()) {
      return;
    }
    List<Path> supported =
        files.stream().map(File::toPath).filter(FfmpegService::isSupported).toList();
    if (supported.isEmpty()) {
      app.toast("Esos archivos no son de audio ni de video.");
      return;
    }
    Subject subject =
        subjects.list().stream().filter(s -> s.id() == subjectId).findFirst().orElseThrow();
    ImportDialog.show(subjectTitle.getScene().getWindow(), supported.size(), List.of(subject))
        .ifPresent(choice -> importInto(supported, choice.languageCode()));
  }

  /** Package-private for tests. */
  void importInto(List<Path> files, String language) {
    ImportService.Result r =
        imports.importFiles(files, subjectId, new ImportService.Options(language));
    app.toast(
        r.queued().size() == 1 ? "1 clase en la cola" : r.queued().size() + " clases en la cola");
    home.reload();
    render();
  }
}
