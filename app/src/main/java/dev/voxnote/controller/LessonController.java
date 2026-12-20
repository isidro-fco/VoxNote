package dev.voxnote.controller;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Note;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.service.LessonService;
import dev.voxnote.model.service.PlaybackService;
import dev.voxnote.model.state.AppState;
import dev.voxnote.model.state.LessonState;
import dev.voxnote.model.state.StudyTab;
import dev.voxnote.view.control.Icon;
import dev.voxnote.view.control.SegmentCell;
import dev.voxnote.view.control.TimedCell;
import dev.voxnote.view.control.TranscriptListView;
import dev.voxnote.view.control.WaveformView;
import dev.voxnote.view.layout.Breakpoint;
import dev.voxnote.view.layout.Responsive;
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

  private final PauseTransition searchDelay = new PauseTransition(Duration.millis(200));
  private final EventHandler<KeyEvent> pressed = this::onKeyPressed;
  private final EventHandler<KeyEvent> typed = this::onKeyTyped;
  private Breakpoint breakpoint = Breakpoint.LG;

  /** Keep the playing paragraph in view until the user scrolls the transcript. */
  private boolean follow = true;

  private boolean studyCollapsed;

  public LessonController(
      LessonState state,
      LessonService lessons,
      PlaybackService playback,
      AppState app,
      Navigator navigator) {
    this.state = state;
    this.lessons = lessons;
    this.playback = playback;
    this.app = app;
    this.navigator = navigator;
  }

  @FXML
  private void initialize() {
    bindHeader();
    bindPlayer();
    bindTranscript();
    bindStudyPanel();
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
    lessons.close();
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

  @FXML
  private void onHome() {
    navigator.goHome();
  }

  @FXML
  private void onReview() {
    app.toast("El repaso con IA llega pronto.");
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
                () -> "Mis notas (" + state.notes().size() + ")", state.notes()));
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
