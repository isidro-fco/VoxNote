package dev.voxnote;

import dev.voxnote.controller.BookmarksController;
import dev.voxnote.controller.HomeController;
import dev.voxnote.controller.LessonCardMenu;
import dev.voxnote.controller.LessonController;
import dev.voxnote.controller.LiveController;
import dev.voxnote.controller.MainController;
import dev.voxnote.controller.Navigator;
import dev.voxnote.controller.OnboardingController;
import dev.voxnote.controller.SearchController;
import dev.voxnote.controller.SettingsController;
import dev.voxnote.controller.SubjectController;
import dev.voxnote.model.AppPaths;
import dev.voxnote.model.catalog.Downloader;
import dev.voxnote.model.catalog.HttpDownloader;
import dev.voxnote.model.catalog.ModelCatalog;
import dev.voxnote.model.catalog.ModelException;
import dev.voxnote.model.catalog.ModelManager;
import dev.voxnote.model.domain.ComputeDevice;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.engine.EngineLocator;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.LlmClient;
import dev.voxnote.model.engine.OsEngineProcess;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.media.AudioPlayer;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.media.FxAudioPlayer;
import dev.voxnote.model.media.MicCapture;
import dev.voxnote.model.repository.BookmarkRepository;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.NoteRepository;
import dev.voxnote.model.repository.SegmentRepository;
import dev.voxnote.model.repository.StudyRepository;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteBookmarkRepository;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteNoteRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSettingRepository;
import dev.voxnote.model.repository.sqlite.SqliteStudyRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.service.BookmarkService;
import dev.voxnote.model.service.ExportService;
import dev.voxnote.model.service.ImportService;
import dev.voxnote.model.service.LessonEvents;
import dev.voxnote.model.service.LessonService;
import dev.voxnote.model.service.LibraryService;
import dev.voxnote.model.service.LiveSessionService;
import dev.voxnote.model.service.ModelService;
import dev.voxnote.model.service.NoteService;
import dev.voxnote.model.service.OnboardingService;
import dev.voxnote.model.service.PlaybackService;
import dev.voxnote.model.service.ReviewService;
import dev.voxnote.model.service.SearchService;
import dev.voxnote.model.service.StudyAiService;
import dev.voxnote.model.service.SubjectService;
import dev.voxnote.model.service.TranscriptionService;
import dev.voxnote.model.state.AppState;
import dev.voxnote.model.state.FxDispatcher;
import dev.voxnote.model.state.HomeState;
import dev.voxnote.model.state.LessonState;
import dev.voxnote.model.state.LiveState;
import dev.voxnote.model.state.ModelsState;
import dev.voxnote.model.state.StudyState;
import dev.voxnote.view.dialog.ConfirmDialog;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Composition root: creates repositories, services and state at startup and hands them to the
 * controllers through {@link #createController(Class)}. No DI framework, to keep startup light
 * (ROADMAP §5.5).
 */
public final class AppContext implements AutoCloseable {

  private static final Logger LOG = LoggerFactory.getLogger(AppContext.class);
  private static final int RECENT_LESSONS = 8;

  private final Map<Class<?>, Supplier<?>> controllers = new HashMap<>();
  private final Database db;
  private final LessonRepository lessons;
  private final SegmentRepository segments;
  private final BookmarkRepository bookmarks;
  private final NoteRepository notes;
  private final JobQueue queue;
  private final EngineSupervisor asrEngine;
  private final EngineSupervisor llmEngine;
  private final LlmClient llmClient;
  private final StudyState studyState;
  private final StudyRepository study;
  private final StudyAiService studyAi;
  private final dev.voxnote.model.service.TranslationService translation;
  private final dev.voxnote.model.state.TranslationState translationState;
  private final dev.voxnote.model.service.LinkImportService links;
  private final dev.voxnote.model.state.LinkToolState linkToolState =
      new dev.voxnote.model.state.LinkToolState(FxDispatcher.fx());
  private final SubjectService subjects;
  private dev.voxnote.model.service.LessonEditService lessonEdits;
  private final ImportService imports;
  private final TranscriptionService transcription;
  private final HomeState home;
  private final AppState app;
  private final LessonState lessonState;
  private final PlaybackService playback;
  private final Navigator navigator;
  private final AppPaths paths;
  private final ModelsState modelsState;
  private final ModelService models;
  private final ExportService exports;
  private final OnboardingService onboarding;
  private final EngineSupervisor liveEngine;
  private final LiveState liveState;
  private final LiveSessionService live;
  private volatile LiveSessionService.SourceFactory micSource = MicCapture::open;
  private final ExecutorService modelWork =
      Executors.newSingleThreadExecutor(
          Thread.ofPlatform().daemon().name("voxnote-models").factory());
  private final ExecutorService probeWork =
      Executors.newSingleThreadExecutor(
          Thread.ofPlatform().daemon().name("voxnote-probe").factory());

  /** Replaced by UI tests, where no dialog can be shown. */
  private SettingsController.Confirmer confirmer = ConfirmDialog::ask;

  private SettingsController.FolderChooser folderChooser;

  private boolean started;

  private AppContext(
      AppPaths paths,
      Database db,
      AudioPlayer player,
      Downloader downloader,
      Supplier<List<ComputeDevice>> probe) {
    this.paths = paths;
    this.db = db;
    SqliteSubjectRepository subjectRepo = new SqliteSubjectRepository(db);
    lessons = new SqliteLessonRepository(db);
    segments = new SqliteSegmentRepository(db);
    queue = new JobQueue(new SqliteJobRepository(db));

    bookmarks = new SqliteBookmarkRepository(db);
    LibraryService library = new LibraryService(subjectRepo, lessons, segments, bookmarks);
    home =
        new HomeState(
            FxDispatcher.fx(),
            () -> library.recent(RECENT_LESSONS),
            library::subjects,
            library::transcript,
            library::lessonCounts);
    home.setExamLoader(library::examReminders);
    app = new AppState(FxDispatcher.fx());
    lessonState = new LessonState(FxDispatcher.fx());
    LessonEvents events = LessonEvents.all(home, lessonState);

    FfmpegService ffmpeg =
        new FfmpegService(
            FfmpegService.locate(dev.voxnote.model.AppHome.dir()).orElse(Path.of("ffmpeg")));
    LOG.info(
        "Install folder: {}; voxnote-asr: {}; voxnote-llm: {}; ffmpeg: {}",
        dev.voxnote.model.AppHome.dir(),
        EngineLocator.find("voxnote-asr").map(Path::toString).orElse("no encontrado"),
        EngineLocator.find("voxnote-llm").map(Path::toString).orElse("no encontrado"),
        ffmpeg.binary());
    asrEngine =
        EngineSupervisor.withDefaults(
            "voxnote-asr",
            () ->
                OsEngineProcess.launcher(
                        EngineLocator.find("voxnote-asr")
                            .orElseThrow(() ->
                                new IOException(
                                    "No se encontró el motor de transcripción (voxnote-asr). Vuelve a instalar VoxNote.")))
                    .start(),
            status -> LOG.info("voxnote-asr: {}", status));
    AsrClient asrClient = new AsrClient(asrEngine);
    modelsState = new ModelsState(FxDispatcher.fx());
    models =
        new ModelService(
            new ModelManager(paths, ModelCatalog.bundled(), downloader),
            new SqliteSettingRepository(db),
            modelsState,
            probe != null ? probe : asrClient::probe,
            modelWork,
            probeWork,
            app::toast);
    subjects = new SubjectService(subjectRepo);
    imports = new ImportService(lessons, queue, ffmpeg, paths, events);
    dev.voxnote.model.link.YtDlpDownloader ytdlp =
        new dev.voxnote.model.link.YtDlpDownloader(
            dev.voxnote.model.AppHome.dir(), () -> paths.root().resolve("tools"), ffmpeg::binary);
    LOG.info("yt-dlp: {}", ytdlp.locate().map(Path::toString).orElse("no encontrado"));
    Thread.ofVirtual()
        .name("voxnote-js-runtime")
        .start(() ->
            LOG.info(
                "JavaScript para yt-dlp: {}",
                dev.voxnote.model.link.JsRuntime.find(dev.voxnote.model.AppHome.dir())
                    .map(r -> r.label() + " en " + r.path())
                    .orElse("ninguno (YouTube puede rechazar descargas)")));
    links = new dev.voxnote.model.service.LinkImportService(lessons, queue, ytdlp, paths, events);
    transcription =
        new TranscriptionService(
            lessons,
            segments,
            queue,
            asrClient,
            ffmpeg,
            imports,
            models::asrSettings,
            events,
            app::toast);
    llmEngine =
        EngineSupervisor.withDefaults(
            "voxnote-llm",
            () ->
                OsEngineProcess.launcher(
                        EngineLocator.find("voxnote-llm")
                            .orElseThrow(() ->
                                new IOException(
                                    "No se encontró el motor de resumen (voxnote-llm). Vuelve a instalar VoxNote.")))
                    .start(),
            status -> LOG.info("voxnote-llm: {}", status));
    llmClient = new LlmClient(llmEngine, Duration.ofSeconds(60)); // §7.5: free RAM when idle
    studyState = new StudyState(FxDispatcher.fx());
    study = new SqliteStudyRepository(db);
    studyAi =
        new StudyAiService(
            lessons,
            segments,
            study,
            queue,
            llmClient,
            models::llmSettings,
            asrClient::unload, // never Whisper and the LLM at once (§11.2)
            events,
            studyState);
    translationState = new dev.voxnote.model.state.TranslationState(FxDispatcher.fx());
    translation =
        new dev.voxnote.model.service.TranslationService(
            lessons,
            segments,
            new dev.voxnote.model.repository.sqlite.SqliteTranslationRepository(db),
            queue,
            llmClient,
            models::llmSettings,
            asrClient::unload, // never Whisper and the LLM at once (§11.2)
            translationState);
    // After a transcription: the summary first (it sets the lesson's status), then the
    // translation asked for at import (ADR-020), which leaves the status alone.
    java.util.function.LongPredicate afterTranscription =
        id -> {
          boolean summarizing = studyAi.queueAfterTranscription(id);
          translation.queueAfterTranscription(id);
          return summarizing;
        };
    transcription.setAfterTranscription(afterTranscription);
    ReviewService review = new ReviewService(study, studyState);
    // Live recording has its own voxnote-asr process: a file being transcribed never delays it.
    liveEngine =
        EngineSupervisor.withDefaults(
            "voxnote-asr-live",
            () ->
                OsEngineProcess.launcher(
                        EngineLocator.find("voxnote-asr")
                            .orElseThrow(() ->
                                new IOException(
                                    "No se encontró el motor de transcripción (voxnote-asr). Vuelve a instalar VoxNote.")))
                    .start(),
            status -> LOG.info("voxnote-asr (live): {}", status));
    liveState = new LiveState(FxDispatcher.fx());
    live =
        new LiveSessionService(
            lessons,
            segments,
            subjectRepo,
            bookmarks,
            queue,
            new AsrClient(liveEngine),
            liveEngine::stop,
            ffmpeg,
            imports,
            transcription,
            models::liveAsrSettings,
            models::polishSettings,
            paths,
            () -> micSource.open(),
            events,
            liveState,
            Clock.systemUTC(),
            ZoneId.systemDefault());
    live.setAfterTranscription(afterTranscription);
    queue
        .register(JobKind.PREPARE_AUDIO, imports)
        .register(JobKind.TRANSCRIBE, transcription)
        .register(JobKind.SUMMARIZE, studyAi)
        .register(JobKind.DOWNLOAD, links)
        .register(JobKind.TRANSLATE, translation);
    // The Resumen tab offers to generate once the study model gets installed.
    modelsState
        .entries()
        .addListener(
            (javafx.collections.MapChangeListener<String, ModelsState.Entry>)
                c -> studyState.setAvailable(models.llmInstalled()));

    notes = new SqliteNoteRepository(db);
    playback = new PlaybackService(player, lessons, lessonState, Duration.ofMillis(200));
    SearchService searchService = new SearchService(segments);
    BookmarkService bookmarkService = new BookmarkService(bookmarks);
    LessonService lessonService =
        new LessonService(
            lessons,
            segments,
            subjectRepo,
            bookmarkService,
            new NoteService(notes),
            searchService,
            playback,
            ffmpeg,
            paths,
            lessonState,
            ZoneId.systemDefault());
    lessonService.setStudy(study, studyState, models::llmInstalled);
    lessonService.setTranslation(translation, translationState);
    lessonEdits =
        new dev.voxnote.model.service.LessonEditService(
            lessons, subjects, queue, paths, lessonService, home::reload);

    exports =
        new ExportService(
            lessons, subjectRepo, segments, notes, bookmarks, study, ZoneId.systemDefault());
    exports.setTranslations(
        new dev.voxnote.model.repository.sqlite.SqliteTranslationRepository(db));
    navigator = new Navigator(this::createController);
    onboarding = new OnboardingService(new SqliteSettingRepository(db), lessons, models);
    controllers.put(
        SubjectController.class,
        () -> {
          SubjectController c =
              new SubjectController(library, subjects, imports, home, app, navigator);
          c.setCardMenu(cardMenu());
          return c;
        });
    controllers.put(
        OnboardingController.class,
        () -> new OnboardingController(onboarding, models, modelsState, subjects, app, navigator));
    controllers.put(SearchController.class, () -> new SearchController(searchService, navigator));
    controllers.put(
        BookmarksController.class, () -> new BookmarksController(bookmarkService, navigator, app));
    controllers.put(
        MainController.class, () -> new MainController(home, app, navigator, liveState));
    controllers.put(
        HomeController.class,
        () ->
            withCardMenu(
                new HomeController(
                    home,
                    subjects,
                    imports,
                    transcription,
                    navigator,
                    liveState,
                    live,
                    app,
                    modelsState,
                    links,
                    translation)));
    controllers.put(
        LiveController.class, () -> new LiveController(liveState, live, app, navigator));
    controllers.put(
        SettingsController.class,
        () -> {
          SettingsController c =
              new SettingsController(
                  modelsState,
                  models,
                  app,
                  (owner, title, header, body, ok) -> confirmer.ask(owner, title, header, body, ok),
                  new dev.voxnote.model.service.DataFolderService(paths));
          if (folderChooser != null) {
            c.setFolderChooser(folderChooser);
          }
          c.setLinks(links, linkToolState);
          return c;
        });
    controllers.put(
        LessonController.class,
        () -> {
          LessonController c =
              new LessonController(
                  lessonState,
                  lessonService,
                  playback,
                  app,
                  navigator,
                  studyState,
                  studyAi,
                  review,
                  exports,
                  translationState,
                  translation);
          c.setEditing(
              lessonEdits,
              subjects,
              (owner, title, header, body, ok) -> confirmer.ask(owner, title, header, body, ok));
          return c;
        });
  }

  private LessonCardMenu cardMenu() {
    return new LessonCardMenu(
        lessonEdits,
        subjects,
        app,
        navigator,
        (owner, title, header, body, ok) -> confirmer.ask(owner, title, header, body, ok));
  }

  private HomeController withCardMenu(HomeController c) {
    c.setCardMenu(cardMenu());
    return c;
  }

  /** The app's real context, with its data under {@link AppPaths#detect()}. */
  public static AppContext create() {
    // A data folder move asked for in Configuración runs now, before the database opens.
    dev.voxnote.model.DataFolder.Outcome moved =
        dev.voxnote.model.DataFolder.applyPending(AppPaths.detect());
    AppPaths paths = moved.paths();
    dev.voxnote.model.DataFolder.removeLegacyTemp(paths);
    LOG.info("Data folder: {} (cache {}, logs {})", paths.root(), paths.cache(), paths.logs());
    AppContext ctx =
        new AppContext(
            paths,
            Database.open(paths.database(), Clock.systemUTC()),
            new FxAudioPlayer(),
            new HttpDownloader("VoxNote"),
            null);
    moved.message().ifPresent(ctx.startMessages::add);
    return ctx;
  }

  /** Told to the user once the window is up (for example, the result of a folder move). */
  private final List<String> startMessages = new java.util.ArrayList<>();

  /** A context with an empty in-memory database, for UI tests. */
  public static AppContext inMemory(Path dataDir, AudioPlayer player) {
    return inMemory(
        dataDir,
        player,
        (url, from) -> {
          throw new ModelException("Sin red en las pruebas");
        },
        List::of);
  }

  /** Like {@link #inMemory(Path, AudioPlayer)} with a fake download server and device probe. */
  public static AppContext inMemory(
      Path dataDir,
      AudioPlayer player,
      Downloader downloader,
      Supplier<List<ComputeDevice>> probe) {
    return new AppContext(
        new AppPaths(dataDir), Database.inMemory(Clock.systemUTC()), player, downloader, probe);
  }

  /** Loads the screens' data and starts background work, resuming unfinished jobs. */
  public void start() {
    if (started) {
      return;
    }
    started = true;
    startMessages.forEach(app::toast);
    live.recover(); // a recording cut by a crash keeps its audio
    home.reload();
    models.refresh();
    queue.start();
  }

  /** Controller factory for {@link javafx.fxml.FXMLLoader#setControllerFactory}. */
  public Object createController(Class<?> type) {
    Supplier<?> supplier = controllers.get(type);
    if (supplier == null) {
      throw new IllegalStateException("No controller registered for " + type.getName());
    }
    return supplier.get();
  }

  HomeState home() {
    return home;
  }

  SubjectService subjects() {
    return subjects;
  }

  LessonRepository lessons() {
    return lessons;
  }

  SegmentRepository segments() {
    return segments;
  }

  BookmarkRepository bookmarks() {
    return bookmarks;
  }

  NoteRepository notes() {
    return notes;
  }

  Navigator navigator() {
    return navigator;
  }

  LessonState lessonState() {
    return lessonState;
  }

  AppState app() {
    return app;
  }

  StudyState studyState() {
    return studyState;
  }

  StudyRepository study() {
    return study;
  }

  dev.voxnote.model.service.TranslationService translation() {
    return translation;
  }

  dev.voxnote.model.state.TranslationState translationState() {
    return translationState;
  }

  /** Used by tests: stores translated paragraphs as the TRANSLATE job would. */
  dev.voxnote.model.repository.TranslationRepository translations() {
    return new dev.voxnote.model.repository.sqlite.SqliteTranslationRepository(db);
  }

  AppPaths paths() {
    return paths;
  }

  ModelsState modelsState() {
    return modelsState;
  }

  ModelService models() {
    return models;
  }

  /** True on a fresh install: the app opens on Primer arranque. */
  public boolean onboardingNeeded() {
    return onboarding.needed();
  }

  OnboardingService onboarding() {
    return onboarding;
  }

  ExportService exports() {
    return exports;
  }

  LiveState liveState() {
    return liveState;
  }

  LiveSessionService live() {
    return live;
  }

  /** Replaces the microphone, for tests. */
  void setMicSource(LiveSessionService.SourceFactory source) {
    this.micSource = source;
  }

  /** For tests: replaces the folder dialog of Configuración. */
  void setFolderChooser(SettingsController.FolderChooser chooser) {
    this.folderChooser = chooser;
  }

  void setConfirmer(SettingsController.Confirmer confirmer) {
    this.confirmer = confirmer;
  }

  @Override
  public void close() {
    if (live.isRecording()) {
      live.stop(false); // what was recorded is saved; recover() finishes it if we exit first
      try {
        live.awaitIdle(10_000);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    playback.close(); // stores the listening position
    modelWork.shutdownNow(); // a download in progress keeps its partial file and resumes later
    probeWork.shutdownNow();
    queue.close(); // cancels the running job; it resumes on the next start
    asrEngine.close();
    liveEngine.close();
    llmClient.close();
    llmEngine.close();
    db.close();
  }
}
