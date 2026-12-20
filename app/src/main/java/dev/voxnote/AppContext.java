package dev.voxnote;

import dev.voxnote.controller.HomeController;
import dev.voxnote.controller.MainController;
import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.engine.EngineLocator;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.OsEngineProcess;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.SegmentRepository;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.service.AsrModelFinder;
import dev.voxnote.model.service.ImportService;
import dev.voxnote.model.service.LibraryService;
import dev.voxnote.model.service.SubjectService;
import dev.voxnote.model.service.TranscriptionService;
import dev.voxnote.model.state.FxDispatcher;
import dev.voxnote.model.state.HomeState;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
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
  private final JobQueue queue;
  private final EngineSupervisor asrEngine;
  private final SubjectService subjects;
  private final ImportService imports;
  private final TranscriptionService transcription;
  private final HomeState home;
  private boolean started;

  private AppContext(AppPaths paths, Database db) {
    this.db = db;
    SqliteSubjectRepository subjectRepo = new SqliteSubjectRepository(db);
    lessons = new SqliteLessonRepository(db);
    segments = new SqliteSegmentRepository(db);
    queue = new JobQueue(new SqliteJobRepository(db));

    LibraryService library = new LibraryService(subjectRepo, lessons, segments);
    home =
        new HomeState(
            FxDispatcher.fx(),
            () -> library.recent(RECENT_LESSONS),
            library::subjects,
            library::transcript);

    FfmpegService ffmpeg =
        new FfmpegService(
            FfmpegService.locate(Path.of("").toAbsolutePath()).orElse(Path.of("ffmpeg")));
    asrEngine =
        EngineSupervisor.withDefaults(
            "voxnote-asr",
            () ->
                OsEngineProcess.launcher(
                        EngineLocator.find("voxnote-asr")
                            .orElseThrow(
                                () -> new IOException("No se encontró el motor voxnote-asr")))
                    .start(),
            status -> LOG.info("voxnote-asr: {}", status));
    subjects = new SubjectService(subjectRepo);
    imports = new ImportService(lessons, queue, ffmpeg, paths, home);
    transcription =
        new TranscriptionService(
            lessons,
            segments,
            queue,
            new AsrClient(asrEngine),
            ffmpeg,
            imports,
            () -> AsrModelFinder.find(paths),
            home);
    queue.register(JobKind.PREPARE_AUDIO, imports).register(JobKind.TRANSCRIBE, transcription);

    controllers.put(MainController.class, () -> new MainController(home));
    controllers.put(
        HomeController.class, () -> new HomeController(home, subjects, imports, transcription));
  }

  /** The app's real context, with its data under {@link AppPaths#detect()}. */
  public static AppContext create() {
    AppPaths paths = AppPaths.detect();
    LOG.info("Data folder: {}", paths.root());
    return new AppContext(paths, Database.open(paths.database(), Clock.systemUTC()));
  }

  /** A context with an empty in-memory database, for UI tests. */
  public static AppContext inMemory(Path dataDir) {
    return new AppContext(new AppPaths(dataDir), Database.inMemory(Clock.systemUTC()));
  }

  /** Loads the screens' data and starts background work, resuming unfinished jobs. */
  public void start() {
    if (started) {
      return;
    }
    started = true;
    home.reload();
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

  @Override
  public void close() {
    queue.close(); // cancels the running job; it resumes on the next start
    asrEngine.close();
    db.close();
  }
}
