package dev.voxnote.controller;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Note;
import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.export.ExportFormat;
import dev.voxnote.model.service.ExportService;
import dev.voxnote.model.service.LessonService;
import dev.voxnote.model.service.PlaybackService;
import dev.voxnote.model.service.ReviewService;
import dev.voxnote.model.service.StudyAiService;
import dev.voxnote.model.service.TranslationService;
import dev.voxnote.model.state.AppState;
import dev.voxnote.model.state.LessonState;
import dev.voxnote.model.state.StudyState;
import dev.voxnote.model.state.StudyTab;
import dev.voxnote.model.state.TranslationState;
import dev.voxnote.view.control.Icon;
import dev.voxnote.view.control.SegmentCell;
import dev.voxnote.view.control.SummaryView;
import dev.voxnote.view.control.TimedCell;
import dev.voxnote.view.control.TranscriptListView;
import dev.voxnote.view.control.WaveformView;
import dev.voxnote.view.layout.Breakpoint;
import dev.voxnote.view.layout.Responsive;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javafx.animation.PauseTransition;
import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * Clase transcrita (ROADMAP §9.5, §10.5): plays the lesson, keeps the paragraph being played in
 * view, and handles bookmarks, notes, search, corrections and the keyboard shortcuts of §9.8.
 */
public final class LessonController {

  private static final String RATE_FORMAT = "%s×";

  private final LessonState state;
  private final LessonService lessons;
  private final PlaybackService playback;
  private final AppState app;
  private final Navigator navigator;
  private final StudyState study;
  private final StudyAiService studyAi;
  private final ReviewService review;
  private final TranslationState translation;
  private final TranslationService translator;

  private dev.voxnote.model.service.LessonEditService edits;
  private dev.voxnote.model.service.SubjectService subjects;
  private SettingsController.Confirmer confirmer = dev.voxnote.view.dialog.ConfirmDialog::ask;

  @FXML private ScrollPane lessonScroll;
  @FXML private Label crumbSubject;
  @FXML private Label crumbLesson;
  @FXML private Label titleLabel;
  @FXML private Region subjectDot;
  @FXML private Label metaLabel;
  @FXML private Label statusLabel;
  @FXML private Button playButton;
  @FXML private Icon playIcon;
  @FXML private Label positionLabel;
  @FXML private WaveformView waveform;
  @FXML private Label durationLabel;
  @FXML private MenuButton rateButton;
  @FXML private MenuButton moreButton;
  @FXML private MenuButton lessonMenu;
  @FXML private HBox mobileTabBar;
  @FXML private ToggleGroup mobileTabs;
  @FXML private ToggleButton mobileTranscript;
  @FXML private ToggleButton mobileSummary;
  @FXML private ToggleButton mobileNotes;
  @FXML private ToggleButton mobileReview;
  @FXML private Node transcriptCol;
  @FXML private Node studyCol;
  @FXML private TextField searchField;
  @FXML private Label matchLabel;
  @FXML private TranscriptListView transcript;
  @FXML private javafx.scene.layout.FlowPane translationBar;
  @FXML private Label translationLabel;
  @FXML private ProgressBar translationProgress;
  @FXML private HBox translationViews;
  @FXML private ToggleGroup translationViewGroup;
  @FXML private ToggleButton viewOriginal;
  @FXML private ToggleButton viewSpanish;
  @FXML private ToggleButton viewBoth;
  @FXML private Button translationAction;
  @FXML private javafx.scene.control.MenuItem exportTxtSpanish;
  @FXML private javafx.scene.control.MenuItem exportSrtSpanish;
  @FXML private HBox studyHeader;
  @FXML private ToggleGroup studyTabs;
  @FXML private ToggleButton tabSummary;
  @FXML private ToggleButton tabNotes;
  @FXML private ToggleButton tabReview;
  @FXML private Button collapseButton;
  @FXML private StackPane studyBody;
  @FXML private VBox summaryPane;
  @FXML private VBox notesPane;
  @FXML private VBox reviewPane;
  @FXML private ListView<Bookmark> bookmarkList;
  @FXML private ListView<Note> noteList;
  @FXML private Label newNoteLabel;
  @FXML private TextArea noteField;
  @FXML private VBox summaryStatus;
  @FXML private Label summaryStatusTitle;
  @FXML private Label summaryStatusText;
  @FXML private ProgressBar summaryProgress;
  @FXML private Label summaryActivity;
  @FXML private Label summaryPreview;

  /** Ticks every second while a summary is generated: the elapsed time keeps moving. */
  private final javafx.animation.Timeline summaryClock =
      new javafx.animation.Timeline(
          new javafx.animation.KeyFrame(
              javafx.util.Duration.seconds(1), e -> renderSummaryActivity()));

  @FXML private Button summaryAction;
  @FXML private Button summaryCancel;
  @FXML private ScrollPane summaryScroll;
  @FXML private SummaryView summaryView;
  @FXML private VBox reviewIntro;
  @FXML private Label reviewIntroText;
  @FXML private Button reviewStart;
  @FXML private VBox reviewCard;
  @FXML private Label reviewCounter;
  @FXML private Button reviewMinute;
  @FXML private Label reviewQuestion;
  @FXML private Label reviewAnswer;
  @FXML private Button reviewReveal;
  @FXML private Button reviewAgain;
  @FXML private Button reviewKnown;
  @FXML private VBox reviewResult;
  @FXML private Label reviewScore;
  @FXML private Label reviewScoreText;
  @FXML private Button reviewRetryMissed;

  private final PauseTransition searchDelay = new PauseTransition(Duration.millis(200));
  private final EventHandler<KeyEvent> pressed = this::onKeyPressed;
  private final EventHandler<KeyEvent> typed = this::onKeyTyped;
  private Breakpoint breakpoint = Breakpoint.LG;

  /** Keep the playing paragraph in view until the user scrolls the transcript. */
  private boolean follow = true;

  private boolean studyCollapsed;

  /** Asks where to save an export; replaced in tests. */
  @FunctionalInterface
  public interface SaveDialog {
    java.nio.file.Path ask(javafx.stage.Window owner, ExportFormat format, String suggestedName);
  }

  private final ExportService exports;
  private SaveDialog saveDialog = LessonController::askWhereToSave;

  void setSaveDialog(SaveDialog dialog) {
    this.saveDialog = dialog;
  }

  public LessonController(
      LessonState state,
      LessonService lessons,
      PlaybackService playback,
      AppState app,
      Navigator navigator,
      StudyState study,
      StudyAiService studyAi,
      ReviewService review,
      ExportService exports,
      TranslationState translation,
      TranslationService translator) {
    this.exports = exports;
    this.translation = translation;
    this.translator = translator;
    this.state = state;
    this.lessons = lessons;
    this.playback = playback;
    this.app = app;
    this.navigator = navigator;
    this.study = study;
    this.studyAi = studyAi;
    this.review = review;
  }

  @FXML
  private void initialize() {
    lessonMenu.setVisible(edits != null);
    lessonMenu.setManaged(edits != null);
    bindHeader();
    bindPlayer();
    bindTranscript();
    bindStudyPanel();
    bindSummary();
    bindReview();
    bindTranslation();
    lessonScroll
        .sceneProperty()
        .addListener((obs, old, scene) -> {
          if (old != null) {
            old.removeEventFilter(KeyEvent.KEY_PRESSED, pressed);
            old.removeEventFilter(KeyEvent.KEY_TYPED, typed);
          }
          if (scene != null) {
            scene.addEventFilter(KeyEvent.KEY_PRESSED, pressed);
            scene.addEventFilter(KeyEvent.KEY_TYPED, typed);
            attach(scene);
          }
        });
  }

  /** Opens a lesson (called by the {@link Navigator}). */
  void show(long lessonId) {
    try {
      lessons.open(lessonId);
    } catch (RuntimeException e) {
      app.toast(e.getMessage());
      navigator.goHome();
      return;
    }
    searchField.clear();
    noteField.clear();
    follow = true;
    mobileTabs.selectToggle(mobileTranscript);
    applyLayout();
    transcript.scrollToActive();
    lessonScroll.setVvalue(0);
  }

  /** Stores the position and releases the audio (another screen is shown). */
  void leave() {
    searchDelay.stop();
    summaryClock.stop();
    lessons.close();
  }

  // ---- translation (ADR-020) ----

  private void bindTranslation() {
    Bindings.bindContent(transcript.getTranslations(), translation.texts());
    transcript.queryProperty().bind(state.queryProperty());
    transcript.viewProperty().bind(translation.viewProperty());
    javafx.beans.binding.BooleanBinding shown =
        translation.statusProperty().isNotEqualTo(TranslationState.Status.NOT_NEEDED);
    translationBar.visibleProperty().bind(shown);
    translationBar.managedProperty().bind(shown);
    javafx.beans.binding.BooleanBinding busy =
        translation
            .statusProperty()
            .isEqualTo(TranslationState.Status.QUEUED)
            .or(translation.statusProperty().isEqualTo(TranslationState.Status.TRANSLATING));
    translationProgress.visibleProperty().bind(busy);
    translationProgress.managedProperty().bind(busy);
    translationProgress
        .progressProperty()
        .bind(
            Bindings.when(translation.statusProperty().isEqualTo(TranslationState.Status.QUEUED))
                .then(-1.0)
                .otherwise(translation.progressProperty()));
    javafx.beans.binding.BooleanBinding hasText = Bindings.isNotEmpty(translation.texts());
    exportTxtSpanish.visibleProperty().bind(hasText);
    exportSrtSpanish.visibleProperty().bind(hasText);
    translationViews.visibleProperty().bind(hasText);
    translationViews.managedProperty().bind(hasText);
    translationLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> translationText(translation),
                translation.statusProperty(),
                translation.stepProperty(),
                translation.messageProperty(),
                translation.missingProperty(),
                translation.sourceLanguageProperty()));
    translationAction
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> translationActionText(translation.statusProperty().get()),
                translation.statusProperty()));
    javafx.beans.binding.BooleanBinding actionShown =
        translation.statusProperty().isNotEqualTo(TranslationState.Status.READY);
    translationAction.visibleProperty().bind(actionShown);
    translationAction.managedProperty().bind(actionShown);

    viewOriginal.setUserData(TranslationState.View.ORIGINAL);
    viewSpanish.setUserData(TranslationState.View.SPANISH);
    viewBoth.setUserData(TranslationState.View.BOTH);
    selectView(translation.viewProperty().get());
    translation.viewProperty().addListener((obs, old, v) -> selectView(v));
    translationViewGroup
        .selectedToggleProperty()
        .addListener((obs, old, t) -> {
          if (t == null) {
            old.setSelected(true); // one of the three is always chosen
          } else if (t.getUserData() instanceof TranslationState.View v) {
            translation.viewProperty().set(v);
          }
        });
  }

  private void selectView(TranslationState.View v) {
    ToggleButton b =
        switch (v) {
          case ORIGINAL -> viewOriginal;
          case SPANISH -> viewSpanish;
          case BOTH -> viewBoth;
        };
    if (!b.isSelected()) {
      b.setSelected(true);
    }
  }

  /** The line next to the translation controls. Package-private for tests. */
  static String translationText(TranslationState t) {
    String language = t.sourceLanguageProperty().get();
    String from = language == null || language.isBlank() ? "" : " del " + language;
    return switch (t.statusProperty().get()) {
      case UNAVAILABLE -> "Para traducir esta clase al español, descarga la IA de estudio.";
      case NOT_NEEDED -> "";
      case NONE -> "Traduce la clase" + from + " al español, sin internet.";
      case QUEUED, TRANSLATING ->
          t.stepProperty().get().isBlank() ? "Traduciendo…" : t.stepProperty().get();
      case READY -> "Traducida al español" + from + ".";
      case PARTIAL ->
          t.missingProperty().get() == 1
              ? "Falta traducir 1 párrafo."
              : "Falta traducir " + t.missingProperty().get() + " párrafos.";
      case FAILED ->
          t.messageProperty().get().isBlank()
              ? "No se pudo traducir la clase."
              : t.messageProperty().get();
    };
  }

  static String translationActionText(TranslationState.Status s) {
    return switch (s) {
      case UNAVAILABLE -> "Ir a Configuración";
      case QUEUED, TRANSLATING -> "Cancelar";
      case PARTIAL -> "Traducir lo que falta";
      case FAILED -> "Reintentar";
      default -> "Traducir al español";
    };
  }

  @FXML
  private void onTranslationAction() {
    long id = translation.lessonIdProperty().get();
    switch (translation.statusProperty().get()) {
      case UNAVAILABLE -> navigator.open(Navigator.Screen.SETTINGS);
      case QUEUED, TRANSLATING -> translator.cancel(id);
      default -> {
        try {
          translator.translate(id, false);
        } catch (RuntimeException e) {
          app.toast(e.getMessage());
        }
      }
    }
  }

  // ---- header ----

  private void bindHeader() {
    titleLabel.textProperty().bind(state.titleProperty());
    crumbLesson.textProperty().bind(state.titleProperty());
    crumbSubject.textProperty().bind(state.subjectNameProperty());
    metaLabel.textProperty().bind(state.metaProperty());
    subjectDot
        .styleProperty()
        .bind(Bindings.concat("-fx-background-color: ", state.subjectColorProperty(), ";"));
    statusLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> statusText(state.statusProperty().get(), state.playerErrorProperty().get()),
                state.statusProperty(),
                state.playerErrorProperty()));
    statusLabel.visibleProperty().bind(statusLabel.textProperty().isNotEmpty());
    statusLabel.managedProperty().bind(statusLabel.visibleProperty());
  }

  static String statusText(LessonStatus status, String playerError) {
    if (playerError != null && !playerError.isBlank()) {
      return playerError;
    }
    if (status == null) {
      return "";
    }
    return switch (status) {
      case QUEUED -> "La clase está en la cola; el texto aparecerá aquí al transcribirla.";
      case PREPARING -> "Preparando el audio…";
      case TRANSCRIBING -> "Transcribiendo: el texto aparece aquí en vivo.";
      case SUMMARIZING -> "Generando el resumen…";
      case FAILED -> "La transcripción no terminó. Puedes reintentarla desde Inicio.";
      case CANCELED -> "La transcripción se canceló; se conservó el texto obtenido.";
      case READY -> "";
    };
  }

  /** Renaming, moving and deleting the class (CRUD); without it the ⋯ menu is hidden. */
  public void setEditing(
      dev.voxnote.model.service.LessonEditService edits,
      dev.voxnote.model.service.SubjectService subjects,
      SettingsController.Confirmer confirmer) {
    this.edits = edits;
    this.subjects = subjects;
    this.confirmer = confirmer;
    if (lessonMenu != null) {
      lessonMenu.setVisible(true);
      lessonMenu.setManaged(true);
    }
  }

  private javafx.stage.Window window() {
    return lessonScroll.getScene() == null ? null : lessonScroll.getScene().getWindow();
  }

  @FXML
  private void onRenameLesson() {
    dev.voxnote.view.dialog.EditDialogs.askLine(
            window(),
            "Renombrar clase",
            "Nombre de la clase",
            state.titleProperty().get(),
            "Guardar")
        .ifPresent(this::doRename);
  }

  void doRename(String title) {
    try {
      edits.rename(state.getLessonId(), title);
      app.toast("Clase renombrada");
    } catch (IllegalArgumentException e) {
      app.toast(e.getMessage());
    }
  }

  @FXML
  private void onMoveLesson() {
    List<String> names = subjects.list().stream().map(Subject::name).toList();
    dev.voxnote.view.dialog.EditDialogs.askSubject(
            window(), "Cambiar de materia", names, state.subjectNameProperty().get(), "Mover")
        .ifPresent(this::doMove);
  }

  void doMove(String subjectName) {
    try {
      Subject s = edits.moveTo(state.getLessonId(), subjectName);
      app.toast("La clase ahora está en " + s.name());
    } catch (IllegalArgumentException e) {
      app.toast(e.getMessage());
    }
  }

  @FXML
  private void onDeleteLesson() {
    boolean yes =
        confirmer.ask(
            window(),
            "Eliminar clase",
            "¿Eliminar «" + state.titleProperty().get() + "»?",
            "Se borran la transcripción, las notas, los marcadores, el resumen, la traducción y el"
                + " audio de la clase. No se puede deshacer.",
            "Eliminar");
    if (yes) {
      doDelete();
    }
  }

  void doDelete() {
    try {
      edits.delete(state.getLessonId());
      navigator.goHome();
      app.toast("Clase eliminada");
    } catch (IllegalArgumentException | IllegalStateException e) {
      app.toast(e.getMessage());
    }
  }

  // ---- paragraphs ----

  private void onSegmentAction(TranscriptListView.SegmentAction action, Segment s) {
    switch (action) {
      case ADD_BELOW ->
          dev.voxnote.view.dialog.EditDialogs.askParagraph(
                  window(),
                  "Agregar párrafo",
                  "Texto del párrafo nuevo (va después de "
                      + SegmentCell.formatTime(s.startMs())
                      + ")",
                  "Agregar")
              .ifPresent(text -> doAddBelow(s, text));
      case MERGE_WITH_NEXT -> doMerge(s);
      case DELETE -> {
        boolean yes =
            confirmer.ask(
                window(),
                "Eliminar párrafo",
                "¿Eliminar el párrafo de " + SegmentCell.formatTime(s.startMs()) + "?",
                "Se borran su texto y su traducción. Si tenía un marcador, se queda en ese minuto.",
                "Eliminar");
        if (yes) {
          doDeleteSegment(s);
        }
      }
    }
  }

  void doAddBelow(Segment after, String text) {
    try {
      lessons.addSegmentAfter(after.lessonId(), after.id(), text);
      app.toast("Párrafo agregado");
    } catch (IllegalArgumentException e) {
      app.toast(e.getMessage());
    }
  }

  void doMerge(Segment s) {
    try {
      lessons.mergeWithNext(s.lessonId(), s.id());
      app.toast("Párrafos unidos");
    } catch (IllegalArgumentException e) {
      app.toast(e.getMessage());
    }
  }

  void doDeleteSegment(Segment s) {
    try {
      lessons.deleteSegment(s.lessonId(), s.id());
      app.toast("Párrafo eliminado");
    } catch (IllegalArgumentException e) {
      app.toast(e.getMessage());
    }
  }

  @FXML
  private void onHome() {
    navigator.goHome();
  }

  // ---- summary and review (ROADMAP §9.3, §10.5) ----

  private void bindSummary() {
    summaryView.summaryProperty().bind(study.summaryProperty());
    summaryView.setOnSeek(this::seekTo);
    summaryProgress.progressProperty().bind(study.progressProperty());
    summaryScroll.visibleProperty().bind(study.summaryProperty().isNotNull());
    summaryScroll.managedProperty().bind(summaryScroll.visibleProperty());
    study.statusProperty().addListener((obs, old, now) -> renderSummaryStatus());
    study.messageProperty().addListener((obs, old, now) -> renderSummaryStatus());
    study.stepProperty().addListener((obs, old, now) -> renderSummaryStatus());
    study.activityProperty().addListener((obs, old, now) -> renderSummaryActivity());
    study.previewProperty().addListener((obs, old, now) -> renderSummaryActivity());
    summaryClock.setCycleCount(javafx.animation.Animation.INDEFINITE);
    renderSummaryStatus();
  }

  /** Seconds without news from the model before saying it is still working. */
  static final int QUIET_SECONDS = 20;

  /**
   * "Escribiendo · 120 palabras · 38 por minuto · 2:15", plus a reassurance when the model has been
   * quiet for a while (reading a long block on a CPU can take minutes).
   */
  static String activityText(String activity, long startedAt, long lastActivityAt, long now) {
    StringBuilder sb = new StringBuilder(activity == null ? "" : activity);
    if (startedAt > 0) {
      long s = Math.max(0, (now - startedAt) / 1000);
      if (!sb.isEmpty()) {
        sb.append(" · ");
      }
      sb.append(String.format("%d:%02d", s / 60, s % 60));
    }
    long quiet = lastActivityAt > 0 ? (now - lastActivityAt) / 1000 : 0;
    if (quiet >= QUIET_SECONDS) {
      sb.append("\nSigue trabajando (último avance hace ")
          .append(quiet)
          .append(" s): sin tarjeta gráfica, algunos pasos tardan más.");
    }
    return sb.toString();
  }

  private void renderSummaryActivity() {
    boolean running = study.statusProperty().get() == StudyState.Status.GENERATING;
    String text =
        running
            ? activityText(
                study.activityProperty().get(),
                study.startedAtProperty().get(),
                study.lastActivityAtProperty().get(),
                System.currentTimeMillis())
            : "";
    summaryActivity.setText(text);
    setShown(summaryActivity, !text.isEmpty());
    String words = running ? study.previewProperty().get() : "";
    summaryPreview.setText(words.isEmpty() ? "" : "«" + words + "»");
    setShown(summaryPreview, !words.isEmpty());
  }

  private void renderSummaryStatus() {
    StudyState.Status s = study.statusProperty().get();
    String message = study.messageProperty().get();
    boolean show = s != StudyState.Status.READY || !message.isEmpty();
    setShown(summaryStatus, show);
    boolean busy = s == StudyState.Status.QUEUED || s == StudyState.Status.GENERATING;
    setShown(summaryProgress, busy);
    setShown(summaryCancel, busy);
    if (s == StudyState.Status.GENERATING) {
      summaryClock.play();
    } else {
      summaryClock.stop();
    }
    renderSummaryActivity();
    setShown(summaryAction, !busy);
    if (s == StudyState.Status.QUEUED) {
      summaryProgress.progressProperty().unbind();
      summaryProgress.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
    } else if (!summaryProgress.progressProperty().isBound()) {
      summaryProgress.progressProperty().bind(study.progressProperty());
    }
    switch (s) {
      case UNAVAILABLE -> {
        summaryStatusTitle.setText("Resumen y repaso con IA local");
        summaryStatusText.setText(
            "Descarga el modelo «Resumen y repaso (IA)» en Configuración para obtener los puntos"
                + " clave, los términos y las preguntas de repaso. Todo se procesa en tu equipo.");
        summaryAction.setText("Ir a Configuración");
      }
      case NONE -> {
        summaryStatusTitle.setText("Esta clase aún no tiene resumen");
        summaryStatusText.setText(
            "Genera los puntos clave, los términos y las preguntas de repaso con la IA local.");
        summaryAction.setText("Generar resumen");
      }
      case QUEUED -> {
        summaryStatusTitle.setText("Resumen en espera");
        summaryStatusText.setText("Empezará cuando termine el trabajo en curso.");
      }
      case GENERATING -> {
        summaryStatusTitle.setText("Generando resumen…");
        summaryStatusText.setText(study.stepProperty().get());
      }
      case FAILED -> {
        summaryStatusTitle.setText("No se pudo generar el resumen");
        summaryStatusText.setText(message.isEmpty() ? "Inténtalo de nuevo." : message);
        summaryAction.setText("Reintentar");
      }
      case READY -> {
        summaryStatusTitle.setText("No se pudo actualizar el resumen");
        summaryStatusText.setText(message + " Se conserva el resumen anterior.");
        summaryAction.setText("Reintentar");
      }
    }
  }

  private static void setShown(Node node, boolean shown) {
    node.setVisible(shown);
    node.setManaged(shown);
  }

  @FXML
  private void onSummaryAction() {
    if (study.statusProperty().get() == StudyState.Status.UNAVAILABLE) {
      navigator.open(Navigator.Screen.SETTINGS);
      return;
    }
    try {
      studyAi.generate(state.getLessonId());
    } catch (IllegalStateException | IllegalArgumentException e) {
      app.toast(e.getMessage());
    }
  }

  @FXML
  private void onCancelSummary() {
    studyAi.cancel(state.getLessonId());
  }

  private void bindReview() {
    Runnable render = this::renderReview;
    study.reviewingProperty().addListener((obs, old, now) -> render.run());
    study.indexProperty().addListener((obs, old, now) -> render.run());
    study.revealedProperty().addListener((obs, old, now) -> render.run());
    study.finishedProperty().addListener((obs, old, now) -> render.run());
    study.quiz().addListener((ListChangeListener<Object>) c -> render.run());
    study.statusProperty().addListener((obs, old, now) -> render.run());
    renderReview();
  }

  private void renderReview() {
    boolean reviewing = study.reviewingProperty().get();
    boolean finished = study.finishedProperty().get();
    setShown(reviewIntro, !reviewing);
    setShown(reviewCard, reviewing && !finished);
    setShown(reviewResult, reviewing && finished);
    int cards = study.quiz().size();
    if (!reviewing) {
      setShown(reviewStart, cards > 0);
      reviewIntroText.setText(
          cards > 0
              ? cards
                  + " preguntas de esta clase. Contesta en tu cabeza, mira la respuesta y"
                  + " marca si la sabías."
              : switch (study.statusProperty().get()) {
                case QUEUED, GENERATING -> "Las preguntas de repaso se están preparando.";
                case UNAVAILABLE ->
                    "Descarga el modelo «Resumen y repaso (IA)» en Configuración para repasar con"
                        + " tarjetas.";
                default ->
                    "Genera el resumen en la pestaña Resumen para obtener preguntas de repaso.";
              });
      return;
    }
    if (finished) {
      int total = study.deck().size();
      int known = study.knownProperty().get();
      reviewScore.setText("Sabías " + known + " de " + total);
      int missed = study.again().size();
      reviewScoreText.setText(
          missed == 0
              ? "¡Muy bien! Las sabías todas."
              : missed == 1
                  ? "Te queda 1 pregunta por repasar."
                  : "Te quedan " + missed + " preguntas por repasar.");
      setShown(reviewRetryMissed, missed > 0);
      return;
    }
    QuizItem card = study.currentCard();
    if (card == null) {
      return;
    }
    boolean revealed = study.revealedProperty().get();
    reviewCounter.setText(
        "PREGUNTA " + (study.indexProperty().get() + 1) + " DE " + study.deck().size());
    reviewQuestion.setText(card.question());
    reviewAnswer.setText(card.answer());
    reviewMinute.setText(SegmentCell.formatTime(card.atMs()));
    reviewMinute.setAccessibleText(
        "Escuchar la explicación en " + SegmentCell.formatTime(card.atMs()));
    setShown(reviewAnswer, revealed);
    setShown(reviewReveal, !revealed);
    setShown(reviewAgain, revealed);
    setShown(reviewKnown, revealed);
  }

  /** Starts the review as if "Repasar clase" was pressed (from the exam notice in Inicio). */
  void startReview() {
    onReview();
  }

  // ---- export (ROADMAP §9.6) ----

  @FXML
  private void onExportPdf() {
    export(ExportFormat.PDF);
  }

  @FXML
  private void onExportDocx() {
    export(ExportFormat.DOCX);
  }

  @FXML
  private void onExportTxt() {
    export(ExportFormat.TXT);
  }

  @FXML
  private void onExportSrt() {
    export(ExportFormat.SRT);
  }

  @FXML
  private void onExportTxtSpanish() {
    export(ExportFormat.TXT_SPANISH);
  }

  @FXML
  private void onExportSrtSpanish() {
    export(ExportFormat.SRT_SPANISH);
  }

  void export(ExportFormat format) {
    long id = state.getLessonId();
    if (id == 0) {
      return;
    }
    java.nio.file.Path target;
    try {
      target =
          saveDialog.ask(
              lessonScroll.getScene() == null ? null : lessonScroll.getScene().getWindow(),
              format,
              exports.suggestedName(id, format));
    } catch (IllegalStateException e) {
      app.toast(e.getMessage());
      return;
    }
    if (target == null) {
      return;
    }
    Thread.ofVirtual()
        .name("voxnote-export")
        .start(() -> {
          try {
            exports.export(id, format, target);
            app.toast("Exportado: " + target.getFileName());
          } catch (IllegalStateException e) {
            app.toast(e.getMessage());
          }
        });
  }

  private static java.nio.file.Path askWhereToSave(
      javafx.stage.Window owner, ExportFormat format, String suggestedName) {
    javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
    chooser.setTitle("Exportar como " + format.label());
    chooser.setInitialFileName(suggestedName);
    chooser
        .getExtensionFilters()
        .add(
            new javafx.stage.FileChooser.ExtensionFilter(
                format.label(), "*." + format.extension()));
    java.io.File home = new java.io.File(System.getProperty("user.home"), "Documents");
    if (home.isDirectory()) {
      chooser.setInitialDirectory(home);
    }
    java.io.File file = chooser.showSaveDialog(owner);
    if (file == null) {
      return null;
    }
    String name = file.getName();
    return name.toLowerCase(java.util.Locale.ROOT).endsWith("." + format.extension())
        ? file.toPath()
        : file.toPath().resolveSibling(name + "." + format.extension());
  }

  /** "Repasar clase": opens the Repaso tab and starts a round with every card. */
  @FXML
  private void onReview() {
    if (mobileTabBar.isVisible()) {
      mobileTabs.selectToggle(mobileReview); // on phones the study panel is a tab of its own
    }
    if (study.quiz().isEmpty()) {
      state.setTab(StudyTab.REVIEW);
      return;
    }
    try {
      review.start(state.getLessonId());
      state.setTab(StudyTab.REVIEW);
      if (studyCollapsed) {
        onToggleStudy();
      }
    } catch (IllegalStateException e) {
      app.toast(e.getMessage());
    }
  }

  @FXML
  private void onReveal() {
    review.reveal();
  }

  @FXML
  private void onKnown() {
    answer(true);
  }

  @FXML
  private void onAgain() {
    answer(false);
  }

  private void answer(boolean knewIt) {
    QuizItem card = study.currentCard();
    if (card != null) {
      review.answer(card, knewIt);
    }
  }

  @FXML
  private void onRetryMissed() {
    review.retryMissed(java.util.List.copyOf(study.again()));
  }

  @FXML
  private void onReviewMinute() {
    QuizItem card = study.currentCard();
    if (card != null) {
      seekTo(card.atMs());
    }
  }

  /** Jumps to a minute from another screen (a search result or a bookmark). */
  void jumpTo(long ms) {
    seekTo(ms);
  }

  private void seekTo(long ms) {
    playback.seek(ms);
    follow = true;
    transcript.scrollToActive();
  }

  // ---- player ----

  private void bindPlayer() {
    waveform.peaksProperty().bind(state.peaksProperty());
    waveform.durationMsProperty().bind(state.durationMsProperty());
    waveform.positionMsProperty().bind(state.positionMsProperty());
    waveform.setOnSeek(ms -> {
      playback.seek(ms);
      follow = true;
      transcript.scrollToActive();
    });
    positionLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> SegmentCell.formatTime(state.getPositionMs()), state.positionMsProperty()));
    durationLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> SegmentCell.formatTime(state.durationMsProperty().get()),
                state.durationMsProperty()));
    state
        .playingProperty()
        .addListener((obs, was, playing) -> {
          playIcon.setGlyph(playing ? Icon.Glyph.PAUSE : Icon.Glyph.PLAY);
          playButton.setAccessibleText(playing ? "Pausar" : "Reproducir");
        });
    rateButton
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> rateText(state.rateProperty().get()), state.rateProperty()));
    for (double r : PlaybackService.RATES) {
      MenuItem item = new MenuItem(rateText(r));
      item.setOnAction(e -> playback.setRate(r));
      rateButton.getItems().add(item);
    }
    // xs–sm: -10 s and speed move into a menu (ROADMAP §10.8).
    MenuItem back = new MenuItem("Retroceder 10 s");
    back.setOnAction(e -> playback.back10());
    Menu speed = new Menu("Velocidad");
    for (double r : PlaybackService.RATES) {
      MenuItem item = new MenuItem(rateText(r));
      item.setOnAction(e -> playback.setRate(r));
      speed.getItems().add(item);
    }
    moreButton.getItems().setAll(back, speed);
  }

  static String rateText(double rate) {
    String n =
        rate == Math.rint(rate)
            ? Integer.toString((int) rate)
            : String.format(Locale.ROOT, "%s", rate).replaceAll("0+$", "");
    return String.format(RATE_FORMAT, n);
  }

  @FXML
  private void onPlay() {
    playback.toggle();
    if (playback.isPlaying()) {
      follow = true;
    }
  }

  @FXML
  private void onBack10() {
    playback.back10();
  }

  // ---- transcript ----

  private void bindTranscript() {
    transcript.setItems(state.visibleSegments());
    transcript.activeSegmentIdProperty().bind(state.activeSegmentIdProperty());
    Bindings.bindContent(transcript.getBookmarks(), state.bookmarks());
    transcript.setPlaceholder(new Label("Aún no hay texto en esta clase."));
    transcript.setOnSeek(s -> {
      playback.seek(s.startMs());
      follow = true;
    });
    transcript.setOnToggleBookmark(this::toggleBookmark);
    transcript.setOnEdit((s, text) -> {
      try {
        lessons.editSegment(s.id(), text);
        app.toast("Párrafo corregido");
        return true;
      } catch (IllegalArgumentException e) {
        app.toast(e.getMessage());
        return false;
      }
    });
    transcript.setOnSegmentAction(this::onSegmentAction);
    transcript.addEventFilter(ScrollEvent.SCROLL, e -> follow = false);
    state
        .activeSegmentIdProperty()
        .addListener((obs, old, id) -> {
          if (follow && state.playingProperty().get()) {
            transcript.scrollToActive();
          }
        });
    // Live transcription: follow the newest paragraph.
    state
        .segments()
        .addListener(
            (ListChangeListener<Segment>)
                c -> {
                  LessonStatus s = state.statusProperty().get();
                  if (s != null && s.isBusy() && !transcript.getItems().isEmpty()) {
                    transcript.scrollTo(transcript.getItems().size() - 1);
                  }
                });

    searchField.textProperty().addListener((obs, old, text) -> searchDelay.playFromStart());
    searchDelay.setOnFinished(e -> lessons.search(state.getLessonId(), searchField.getText()));
    matchLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> matchText(state.queryProperty().get(), state.matchCountProperty().get()),
                state.queryProperty(),
                state.matchCountProperty()));
  }

  static String matchText(String query, int count) {
    if (query == null || query.isBlank()) {
      return "";
    }
    return count == 1 ? "1 resultado" : count + " resultados";
  }

  private void toggleBookmark(Segment s) {
    boolean added = lessons.toggleBookmark(s).isPresent();
    app.toast(
        added ? "Marcador agregado en " + SegmentCell.formatTime(s.startMs()) : "Marcador quitado");
  }

  private void toggleExam(Segment s) {
    Optional<Bookmark> b = lessons.toggleExam(s);
    boolean exam = b.map(x -> x.tag() == BookmarkTag.EXAM).orElse(false);
    app.toast(exam ? "Marcado como “Viene en el examen”" : "Ya no está marcado para el examen");
  }

  // ---- study panel ----

  private void bindStudyPanel() {
    bookmarkList.setItems(state.bookmarks());
    bookmarkList.setPlaceholder(new Label("Marca párrafos con M o con el botón de marcador."));
    bookmarkList.setCellFactory(list ->
        new TimedCell<>(
            Bookmark::atMs,
            b -> b.tag() == BookmarkTag.EXAM ? "Viene en el examen" : "",
            b ->
                b.segmentId() == null
                    ? "Marcador"
                    : state.segment(b.segmentId()).map(Segment::text).orElse("Marcador"),
            b -> playback.seek(b.atMs()),
            b -> {
              lessons.deleteBookmark(b.lessonId(), b.id());
              app.toast("Marcador quitado");
            }));

    noteList.setItems(state.notes());
    noteList.setPlaceholder(new Label("Tus notas aparecen aquí, cada una en su minuto."));
    noteList.setCellFactory(list ->
        new TimedCell<>(
            Note::atMs,
            n -> "",
            Note::text,
            n -> playback.seek(n.atMs()),
            n -> {
              lessons.deleteNote(n.lessonId(), n.id());
              app.toast("Nota borrada");
            }));
    newNoteLabel
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> "Nueva nota en " + SegmentCell.formatTime(state.getPositionMs()),
                state.positionMsProperty()));
    tabNotes
        .textProperty()
        .bind(
            Bindings.createStringBinding(
                () -> "Notas (" + state.notes().size() + ")", state.notes()));
    noteField.setOnKeyPressed(e -> {
      if (e.getCode() == KeyCode.ENTER && e.isControlDown()) {
        onSaveNote();
        e.consume();
      }
    });

    // Keep a tab selected; the state remembers which one.
    studyTabs
        .selectedToggleProperty()
        .addListener((obs, old, now) -> {
          if (now == null) {
            studyTabs.selectToggle(old);
            return;
          }
          state.setTab(tabOf(now));
        });
    mobileTabs
        .selectedToggleProperty()
        .addListener((obs, old, now) -> {
          if (now == null) {
            mobileTabs.selectToggle(old);
            return;
          }
          if (now != mobileTranscript) {
            state.setTab(
                now == mobileSummary
                    ? StudyTab.SUMMARY
                    : now == mobileNotes ? StudyTab.NOTES : StudyTab.REVIEW);
          }
          applyLayout();
        });
    state.tabProperty().addListener((obs, old, tab) -> showTab(tab));
    showTab(state.tabProperty().get());
  }

  private StudyTab tabOf(Object toggle) {
    if (toggle == tabSummary) {
      return StudyTab.SUMMARY;
    }
    return toggle == tabReview ? StudyTab.REVIEW : StudyTab.NOTES;
  }

  private void showTab(StudyTab tab) {
    summaryPane.setVisible(tab == StudyTab.SUMMARY);
    notesPane.setVisible(tab == StudyTab.NOTES);
    reviewPane.setVisible(tab == StudyTab.REVIEW);
    studyTabs.selectToggle(
        switch (tab) {
          case SUMMARY -> tabSummary;
          case NOTES -> tabNotes;
          case REVIEW -> tabReview;
        });
  }

  @FXML
  private void onSaveNote() {
    String text = noteField.getText();
    long at = state.getPositionMs();
    try {
      lessons.addNote(state.getLessonId(), at, text);
      noteField.clear();
      app.toast("Nota guardada en " + SegmentCell.formatTime(at));
    } catch (IllegalArgumentException e) {
      app.toast(e.getMessage());
    }
  }

  @FXML
  private void onToggleStudy() {
    studyCollapsed = !studyCollapsed;
    applyLayout();
  }

  // ---- responsive layout (ROADMAP §10.8) ----

  private void attach(Scene scene) {
    Responsive responsive = Responsive.install(scene);
    breakpoint = responsive.getCurrentBreakpoint();
    responsive
        .currentBreakpointProperty()
        .addListener((obs, old, bp) -> {
          breakpoint = bp;
          applyLayout();
        });
    lessonScroll.heightProperty().addListener((obs, old, h) -> applyLayout());
    applyLayout();
  }

  /**
   * xs–sm: one column, the study panel as tabs; md: panel under the transcript, collapsible; lg+:
   * side by side. On lg+ the transcript fills the window height.
   */
  private void applyLayout() {
    boolean narrow = !breakpoint.isAtLeast(Breakpoint.MD);
    boolean medium = breakpoint == Breakpoint.MD;
    boolean transcriptTab = mobileTabs.getSelectedToggle() == mobileTranscript;
    show(transcriptCol, !narrow || transcriptTab);
    show(studyCol, !narrow || !transcriptTab);
    show(studyHeader, !narrow);
    show(collapseButton, medium);
    show(studyBody, !(medium && studyCollapsed));
    collapseButton.setText(studyCollapsed ? "Mostrar" : "Ocultar");
    collapseButton.setAccessibleText(
        studyCollapsed ? "Mostrar el panel de estudio" : "Ocultar el panel de estudio");

    double available = lessonScroll.getHeight();
    double listHeight = breakpoint.isAtLeast(Breakpoint.LG) ? Math.max(320, available - 350) : 420;
    transcript.setPrefHeight(listHeight);
    transcript.setMinHeight(Math.min(listHeight, 260));
    bookmarkList.setPrefHeight(Math.max(160, listHeight - 120));
    noteList.setPrefHeight(Math.max(140, listHeight - 230));
  }

  private static void show(Node node, boolean shown) {
    node.setVisible(shown);
    node.setManaged(shown);
  }

  // ---- keyboard (ROADMAP §9.8) ----

  private void onKeyPressed(KeyEvent e) {
    if (state.getLessonId() == 0 || lessonScroll.getScene() == null) {
      return;
    }
    Node focus = lessonScroll.getScene().getFocusOwner();
    boolean typing = focus instanceof TextInputControl;
    if (e.isShortcutDown() && e.getCode() == KeyCode.F && !e.isShiftDown()) {
      if (breakpoint.isAtLeast(Breakpoint.MD)
          || mobileTabs.getSelectedToggle() == mobileTranscript) {
        searchField.requestFocus();
        searchField.selectAll();
      } else {
        mobileTabs.selectToggle(mobileTranscript);
        searchField.requestFocus();
      }
      e.consume();
      return;
    }
    if (e.getCode() == KeyCode.ESCAPE && focus == searchField) {
      searchField.clear();
      transcript.requestFocus();
      e.consume();
      return;
    }
    if (typing || e.isShortcutDown() || e.isAltDown()) {
      return;
    }
    switch (e.getCode()) {
      case SPACE -> {
        onPlay();
        e.consume();
      }
      case LEFT -> {
        playback.back10();
        e.consume();
      }
      case RIGHT -> {
        playback.forward10();
        e.consume();
      }
      default -> {
        // letters and brackets arrive as KEY_TYPED, whatever the keyboard layout
      }
    }
  }

  private void onKeyTyped(KeyEvent e) {
    if (state.getLessonId() == 0 || lessonScroll.getScene() == null) {
      return;
    }
    if (lessonScroll.getScene().getFocusOwner() instanceof TextInputControl
        || e.isShortcutDown()
        || e.isAltDown()) {
      return;
    }
    switch (e.getCharacter().toLowerCase(Locale.ROOT)) {
      case "m" -> state.activeSegment().ifPresent(this::toggleBookmark);
      case "e" -> state.activeSegment().ifPresent(this::toggleExam);
      case "n" -> {
        state.setTab(StudyTab.NOTES);
        if (!breakpoint.isAtLeast(Breakpoint.MD)) {
          mobileTabs.selectToggle(mobileNotes);
        }
        if (studyCollapsed) {
          onToggleStudy();
        }
        noteField.requestFocus();
      }
      case "[" -> playback.slower();
      case "]" -> playback.faster();
      default -> {
        return;
      }
    }
    e.consume();
  }
}
