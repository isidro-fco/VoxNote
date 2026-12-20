package dev.voxnote.controller;

import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.service.ImportService;
import dev.voxnote.model.service.SubjectService;
import dev.voxnote.model.service.TranscriptionService;
import dev.voxnote.model.state.ExamReminder;
import dev.voxnote.model.state.HomeState;
import dev.voxnote.model.state.LessonCard;
import dev.voxnote.view.control.SegmentCell;
import dev.voxnote.view.dialog.ImportDialog;
import dev.voxnote.view.layout.Breakpoint;
import dev.voxnote.view.layout.BsCol;
import dev.voxnote.view.layout.BsRow;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javafx.animation.PauseTransition;
import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
import javafx.scene.input.DragEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.Duration;

/** Home: import files, follow the current transcription live, open recent lessons. */
public final class HomeController {

  /** Cards shown under "Tus clases"; the last one only on extra-extra-large windows. */
  static final int CARDS = 4;

  private final HomeState state;
  private final SubjectService subjects;
  private final ImportService imports;
  private final TranscriptionService transcription;
  private final Navigator navigator;

  @FXML private VBox dropZone;
  @FXML private Label messageLabel;
  @FXML private HBox examNotice;
  @FXML private Label examText;
  @FXML private BsRow transcriptRow;
  @FXML private Label shownTitle;
  @FXML private Label shownStatus;
  @FXML private ProgressBar progressBar;
  @FXML private Button cancelButton;
  @FXML private Button resumeButton;
  @FXML private ListView<dev.voxnote.model.domain.Segment> segmentList;
  @FXML private Label emptyLabel;
  @FXML private BsRow resumeRow;

  private final PauseTransition hideMessage = new PauseTransition(Duration.seconds(8));

  public HomeController(
      HomeState state,
      SubjectService subjects,
      ImportService imports,
      TranscriptionService transcription,
      Navigator navigator) {
    this.navigator = navigator;
    this.state = state;
    this.subjects = subjects;
    this.imports = imports;
    this.transcription = transcription;
  }

  @FXML
  private void initialize() {
    // Exam notice (ROADMAP §10.5)
    examNotice.visibleProperty().bind(Bindings.isNotEmpty(state.exams()));
    examNotice.managedProperty().bind(examNotice.visibleProperty());
    examText
        .textProperty()
        .bind(Bindings.createStringBinding(() -> examMessage(state.exams()), state.exams()));

    // Transcript panel
    transcriptRow.visibleProperty().bind(state.shownLessonIdProperty().greaterThan(0));
    transcriptRow.managedProperty().bind(transcriptRow.visibleProperty());
    shownTitle.textProperty().bind(state.shownTitleProperty());
    shownStatus
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> statusText(state.shownStatusProperty().get(), state.shownSegments().size()),
                state.shownStatusProperty(),
                state.shownSegments()));
    progressBar.progressProperty().bind(state.shownProgressProperty());
    progressBar
        .visibleProperty()
        .bind(Bindings.createBooleanBinding(this::shownIsBusy, state.shownStatusProperty()));
    progressBar.managedProperty().bind(progressBar.visibleProperty());
    cancelButton.visibleProperty().bind(progressBar.visibleProperty());
    cancelButton.managedProperty().bind(cancelButton.visibleProperty());
    resumeButton
        .visibleProperty()
        .bind(
            Bindings.createBooleanBinding(
                () -> {
                  LessonStatus s = state.shownStatusProperty().get();
                  return s == LessonStatus.CANCELED || s == LessonStatus.FAILED;
                },
                state.shownStatusProperty()));
    resumeButton.managedProperty().bind(resumeButton.visibleProperty());

    segmentList.setItems(state.shownSegments());
    segmentList.setCellFactory(list -> new SegmentCell());
    segmentList.setPlaceholder(new Label("El texto aparecerá aquí mientras se transcribe."));
    // Follow the newest paragraph while transcribing.
    state
        .shownSegments()
        .addListener(
            (ListChangeListener<dev.voxnote.model.domain.Segment>)
                c -> {
                  if (shownIsBusy() && !segmentList.getItems().isEmpty()) {
                    segmentList.scrollTo(segmentList.getItems().size() - 1);
                  }
                });

    // Messages
    state
        .messageProperty()
        .addListener((obs, old, text) -> {
          boolean show = text != null && !text.isBlank();
          messageLabel.setText(show ? text : "");
          messageLabel.setVisible(show);
          messageLabel.setManaged(show);
          if (show) {
            hideMessage.playFromStart();
          }
        });
    hideMessage.setOnFinished(e -> state.say(""));

    // Recent lessons
    state.recent().addListener((ListChangeListener<LessonCard>) c -> renderCards());
    renderCards();

    // Drag and drop
    dropZone.setOnDragOver(this::onDragOver);
    dropZone.setOnDragExited(e -> dropZone.pseudoClassStateChanged(DRAG_OVER, false));
    dropZone.setOnDragDropped(this::onDragDropped);
  }

  private static final javafx.css.PseudoClass DRAG_OVER =
      javafx.css.PseudoClass.getPseudoClass("drag-over");

  @FXML
  private void onChooseFiles() {
    chooseFiles();
  }

  @FXML
  private void onOpenShown() {
    long id = state.shownLessonIdProperty().get();
    if (id > 0) {
      navigator.openLesson(id);
    }
  }

  /** Opens the file chooser (also from the sidebar and Ctrl+O). */
  void chooseFiles() {
    FileChooser chooser = new FileChooser();
    chooser.setTitle("Elegir clases");
    chooser
        .getExtensionFilters()
        .add(
            new FileChooser.ExtensionFilter(
                "Audio y video",
                FfmpegService.SUPPORTED_EXTENSIONS.stream().map(e -> "*." + e).toList()));
    List<File> files = chooser.showOpenMultipleDialog(dropZone.getScene().getWindow());
    if (files != null && !files.isEmpty()) {
      importFiles(files.stream().map(File::toPath).toList());
    }
  }

  private void onDragOver(DragEvent e) {
    if (e.getDragboard().hasFiles()) {
      e.acceptTransferModes(TransferMode.COPY);
      dropZone.pseudoClassStateChanged(DRAG_OVER, true);
    }
    e.consume();
  }

  private void onDragDropped(DragEvent e) {
    boolean ok = e.getDragboard().hasFiles();
    dropZone.pseudoClassStateChanged(DRAG_OVER, false);
    e.setDropCompleted(ok);
    e.consume();
    if (ok) {
      List<Path> files = e.getDragboard().getFiles().stream().map(File::toPath).toList();
      // Let the drop finish before opening a dialog.
      javafx.application.Platform.runLater(() -> importFiles(files));
    }
  }

  /** Asks for subject and language, then queues the files. */
  void importFiles(List<Path> files) {
    List<Path> supported = files.stream().filter(FfmpegService::isSupported).toList();
    if (supported.isEmpty()) {
      state.say("Esos archivos no son de audio ni de video.");
      return;
    }
    List<Subject> known = subjects.list();
    ImportDialog.show(dropZone.getScene().getWindow(), supported.size(), known)
        .ifPresent(choice -> doImport(supported, choice));
  }

  /** Queues files for a subject (created if new). Package-private for tests. */
  static String examMessage(List<ExamReminder> exams) {
    if (exams.isEmpty()) {
      return "";
    }
    ExamReminder first = exams.getFirst();
    StringBuilder text =
        new StringBuilder(
            first.marks() == 1
                ? "Marcaste 1 párrafo en «"
                : "Marcaste " + first.marks() + " párrafos en «");
    text.append(first.title()).append('»');
    if (!first.subjectName().isEmpty()) {
      text.append(" (").append(first.subjectName()).append(')');
    }
    int others = exams.size() - 1;
    if (others == 1) {
      text.append(". Otra clase también tiene marcas de examen.");
    } else if (others > 1) {
      text.append(". Otras ").append(others).append(" clases también tienen marcas de examen.");
    } else {
      text.append('.');
    }
    return text.toString();
  }

  /** "Repasar ahora": opens the most recently marked lesson and starts its review. */
  @FXML
  private void onReviewExam() {
    if (!state.exams().isEmpty()) {
      navigator.openLessonForReview(state.exams().getFirst().lessonId());
    }
  }

  /** Called by the navigator each time Inicio is shown again. */
  void onShown() {
    state.reload();
  }

  void doImport(List<Path> files, ImportDialog.Choice choice) {
    Subject subject;
    try {
      subject = subjects.findOrCreate(choice.subjectName());
    } catch (IllegalArgumentException ex) {
      state.say(ex.getMessage());
      return;
    }
    ImportService.Result result =
        imports.importFiles(files, subject.id(), new ImportService.Options(choice.languageCode()));
    state.reload();
    List<String> parts = new ArrayList<>();
    if (!result.queued().isEmpty()) {
      int n = result.queued().size();
      parts.add(n == 1 ? "Clase en la cola." : n + " clases en la cola.");
    }
    if (!result.skipped().isEmpty()) {
      parts.add("Se omitió: " + String.join("; ", result.skipped()));
    }
    state.say(String.join(" ", parts));
  }

  @FXML
  private void onCancel() {
    long id = state.shownLessonIdProperty().get();
    if (id > 0 && !transcription.cancelLesson(id)) {
      state.say("Ya no hay trabajo en curso para esta clase.");
    }
  }

  @FXML
  private void onResume() {
    long id = state.shownLessonIdProperty().get();
    try {
      transcription.start(id);
    } catch (RuntimeException ex) {
      state.say(ex.getMessage());
    }
  }

  private boolean shownIsBusy() {
    LessonStatus s = state.shownStatusProperty().get();
    return s != null && s.isBusy();
  }

  private void renderCards() {
    List<LessonCard> cards = state.recent();
    emptyLabel.setVisible(cards.isEmpty());
    emptyLabel.setManaged(cards.isEmpty());
    List<BsCol> cols = new ArrayList<>();
    for (int i = 0; i < Math.min(CARDS, cards.size()); i++) {
      BsCol col = BsCol.of(12).md(6).lg(4).xxl(3).content(card(cards.get(i)));
      if (i == CARDS - 1) {
        col.setHideBelow(Breakpoint.XXL);
      }
      cols.add(col);
    }
    resumeRow.getChildren().setAll(cols);
  }

  private VBox card(LessonCard c) {
    Region dot = new Region();
    dot.getStyleClass().add("subject-dot");
    dot.setStyle("-fx-background-color: " + c.subjectColor() + ";");
    Label subject = new Label(c.subjectName());
    subject.getStyleClass().add("card-subject");
    HBox head = new HBox(8, dot, subject);
    head.getStyleClass().add("card-head");

    Label title = new Label(c.title());
    title.getStyleClass().add("card-title");
    title.setWrapText(true);
    Label detail = new Label(cardDetail(c));
    detail.getStyleClass().add("timestamp");

    VBox box = new VBox(head, title, detail);
    box.getStyleClass().addAll("panel", "resume-card");
    box.setOnMouseClicked(e -> navigator.openLesson(c.id()));
    box.setAccessibleText("Abrir " + c.title());
    return box;
  }

  static String cardDetail(LessonCard c) {
    return switch (c.status()) {
      case READY ->
          c.lastPositionMs() > 0
              ? "Ibas en " + SegmentCell.formatTime(c.lastPositionMs())
              : "Lista · " + SegmentCell.formatTime(c.durationMs());
      case QUEUED -> "En la cola";
      case PREPARING -> "Preparando audio…";
      case TRANSCRIBING -> "Transcribiendo…";
      case SUMMARIZING -> "Resumiendo…";
      case FAILED -> "No se pudo transcribir";
      case CANCELED -> "Cancelada";
    };
  }

  static String statusText(LessonStatus status, int segments) {
    if (status == null) {
      return "";
    }
    String paragraphs = segments == 1 ? "1 párrafo" : segments + " párrafos";
    return switch (status) {
      case QUEUED -> "En la cola";
      case PREPARING -> "Preparando el audio…";
      case TRANSCRIBING -> "Transcribiendo · " + paragraphs;
      case SUMMARIZING -> "Resumiendo…";
      case READY -> "Lista · " + paragraphs;
      case FAILED -> "No se pudo terminar";
      case CANCELED -> "Cancelada · se conservaron " + paragraphs.toLowerCase(Locale.ROOT);
    };
  }
}
