package dev.voxnote.model.service;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.DiskSpace;
import dev.voxnote.model.domain.Job;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.jobs.JobContext;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.jobs.JobRunner;
import dev.voxnote.model.link.LinkDownloader;
import dev.voxnote.model.link.LinkException;
import dev.voxnote.model.link.Links;
import dev.voxnote.model.repository.LessonRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;

/**
 * Imports a class from a link (ADR-020): creates the lesson, runs its DOWNLOAD job and then hands
 * the file to the usual preparation and transcription (ROADMAP §9.2).
 */
public final class LinkImportService implements JobRunner {

  /** Free space asked before downloading when the size is unknown. */
  static final long UNKNOWN_SIZE = 300_000_000L;

  private final LessonRepository lessons;
  private final JobQueue queue;
  private final LinkDownloader downloader;
  private final AppPaths paths;
  private final LessonEvents events;

  public LinkImportService(
      LessonRepository lessons,
      JobQueue queue,
      LinkDownloader downloader,
      AppPaths paths,
      LessonEvents events) {
    this.lessons = lessons;
    this.queue = queue;
    this.downloader = downloader;
    this.paths = paths;
    this.events = events;
  }

  /**
   * Creates a lesson for {@code text} (a link) and queues its download.
   *
   * @param translateTo language to translate the transcript to afterwards, or null
   * @throws IllegalArgumentException when the text is not a link, with a message for the user
   * @throws IOException when there is not enough disk space
   */
  public Lesson importLink(String text, long subjectId, String language, String translateTo)
      throws IOException {
    String url =
        Links.normalize(text)
            .orElseThrow(() ->
                new IllegalArgumentException(
                    "Pega un enlace que empiece con https://, por ejemplo de YouTube."));
    DiskSpace.require(paths.root(), UNKNOWN_SIZE, "descargar la clase");
    Lesson lesson =
        lessons.create(
            new LessonRepository.NewLesson(
                subjectId, "Video de " + Links.site(url), null, language, url, translateTo));
    queue.submit(lesson.id(), JobKind.DOWNLOAD);
    events.onLessonChanged(lesson);
    return lesson;
  }

  /** The link in {@code text}, or empty when it is not one ("Importar enlace"). */
  public Optional<String> check(String text) {
    return Links.normalize(text);
  }

  /** "youtube.com", for the dialog and messages. */
  public String site(String url) {
    return Links.site(url);
  }

  /** Whether the lesson came from a link and its file is not here (yet or any more). */
  static boolean needsDownload(Lesson lesson) {
    return lesson.fromLink()
        && (lesson.sourcePath() == null
            || lesson.sourcePath().isBlank()
            || !Files.isRegularFile(Path.of(lesson.sourcePath())));
  }

  /** The installed downloader's version, for Configuración. */
  public Optional<String> downloaderVersion() {
    return downloader.version();
  }

  /** Updates the downloader; returns its new version. */
  public String updateDownloader() throws LinkException {
    return downloader.update();
  }

  /** Shows the downloader's version in {@code state}, off the UI thread. */
  public void refreshTool(dev.voxnote.model.state.LinkToolState state) {
    state.setBusy(true);
    Thread.ofVirtual()
        .name("voxnote-ytdlp-version")
        .start(() -> {
          try {
            state.setVersion(downloader.version().orElse(""));
            state.setRuntime(downloader.runtime().orElse(""));
          } finally {
            state.setBusy(false);
          }
        });
  }

  /**
   * Updates the downloader off the UI thread ("Actualizar descargador"); {@code notice} gets the
   * outcome, ready to show.
   */
  public void updateTool(
      dev.voxnote.model.state.LinkToolState state, java.util.function.Consumer<String> notice) {
    state.setBusy(true);
    Thread.ofVirtual()
        .name("voxnote-ytdlp-update")
        .start(() -> {
          try {
            String v = downloader.update();
            state.setVersion(v);
            notice.accept("Descargador de enlaces actualizado (versión " + v + ").");
          } catch (LinkException e) {
            notice.accept(e.getMessage());
          } finally {
            state.setBusy(false);
          }
        });
  }

  @Override
  public void run(Job job, JobContext context) throws Exception {
    long lessonId = Objects.requireNonNull(job.lessonId(), "lessonId");
    Lesson lesson = lessons.findById(lessonId).orElse(null);
    if (lesson == null) {
      return;
    }
    setStatus(lessonId, LessonStatus.PREPARING);
    try {
      Path dir = paths.media(lessonId);
      String[] title = {lesson.title()};
      LinkDownloader.Download download =
          downloader.download(
              lesson.sourceUrl(),
              dir,
              info -> {
                if (!info.title().isBlank()) {
                  title[0] = info.title();
                  lessons.updateSource(lessonId, null, title[0]);
                  lessons.findById(lessonId).ifPresent(events::onLessonChanged);
                }
                if (info.bytes() > 0) {
                  try {
                    // The download, then the WAV and the playback copy made from it.
                    DiskSpace.require(paths.root(), info.bytes() * 3, "descargar la clase");
                  } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                  }
                }
              },
              r -> {
                context.progress(r);
                events.onProgress(lessonId, r);
              },
              context::isCancelled);
      String finalTitle = download.title().isBlank() ? title[0] : download.title();
      lessons.updateSource(lessonId, download.file().toString(), finalTitle);
    } catch (CancellationException e) {
      setStatus(lessonId, context.isShuttingDown() ? LessonStatus.QUEUED : LessonStatus.CANCELED);
      throw e;
    } catch (java.io.UncheckedIOException e) {
      fail(lessonId, e.getCause().getMessage());
      throw e;
    } catch (LinkException e) {
      fail(lessonId, e.getMessage());
      throw e;
    } catch (Exception e) {
      fail(lessonId, "No se pudo descargar el enlace: " + e.getMessage());
      throw e;
    }
    setStatus(lessonId, LessonStatus.QUEUED);
    queue.submit(lessonId, JobKind.PREPARE_AUDIO);
  }

  private void fail(long lessonId, String message) {
    setStatus(lessonId, LessonStatus.FAILED);
    events.onFailed(lessonId, message);
  }

  private void setStatus(long lessonId, LessonStatus status) {
    lessons.updateStatus(lessonId, status);
    lessons.findById(lessonId).ifPresent(events::onLessonChanged);
  }
}
