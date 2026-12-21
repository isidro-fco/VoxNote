package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.testing.Fx;
import dev.voxnote.testing.Png;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import javafx.scene.Scene;
import javafx.scene.image.WritableImage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the main window at the six responsive test widths into {@code build/screens/} for the
 * design review (ROADMAP §10.8).
 */
class ScreenshotsTest {

  private static final Path OUT = Path.of("build/screens");

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void mainWindow(int width) throws Exception {
    Path file =
        Fx.call(() -> {
          try {
            Scene scene = VoxNoteApp.createMainScene(DemoData.filled(), width, 800);
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            return write(scene.snapshot(null), "main-" + width + ".png");
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
    assertThat(file).exists();
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void lessonScreen(int width) throws Exception {
    Path file =
        Fx.call(() -> {
          try {
            LessonScreenTest.Open o = LessonScreenTest.open(width);
            o.layout();
            return write(o.scene().snapshot(null), "lesson-" + width + ".png");
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
    assertThat(file).exists();
  }

  /** Resumen tab (Fase 4). */
  @ParameterizedTest
  @ValueSource(ints = {560, 900, 1100, 1300, 1600})
  void summaryTab(int width) throws Exception {
    Path file =
        Fx.call(() -> {
          LessonScreenTest.Open o = LessonScreenTest.open(width);
          String tab = width < 768 ? "#mobileSummary" : "#tabSummary";
          ((javafx.scene.control.ToggleButton) o.find(tab)).fire();
          return snap(o, "summary-" + width + ".png");
        });
    assertThat(file).exists();
  }

  /** Resumen tab while the model writes: activity, elapsed time and last words. */
  @ParameterizedTest
  @ValueSource(ints = {560, 1300})
  void summaryGenerating(int width) throws Exception {
    Path file =
        Fx.call(() -> {
          LessonScreenTest.Open o = LessonScreenTest.open(width);
          long id = DemoData.readyLesson(o.ctx());
          String tab = width < 768 ? "#mobileSummary" : "#tabSummary";
          ((javafx.scene.control.ToggleButton) o.find(tab)).fire();
          var study = o.ctx().studyState();
          study.onStudyProgress(id, 0.62, "Escribiendo el resumen…");
          study.onStudyActivity(
              id,
              "Escribiendo · 214 palabras · 41 por minuto",
              "…la segunda forma normal quita las dependencias parciales · Viene en el examen");
          return snap(o, "summary-generating-" + width + ".png");
        });
    assertThat(file).exists();
  }

  /** Repaso tab with an answer shown (Fase 4). */
  @ParameterizedTest
  @ValueSource(ints = {560, 900, 1300, 1600})
  void reviewTab(int width) throws Exception {
    Path file =
        Fx.call(() -> {
          LessonScreenTest.Open o = LessonScreenTest.open(width);
          ((javafx.scene.control.Button) o.find("#reviewButton")).fire();
          ((javafx.scene.control.Button) o.find("#reviewReveal")).fire();
          return snap(o, "review-" + width + ".png");
        });
    assertThat(file).exists();
  }

  /** An English class translated to Spanish, in "Ambos" (ADR-020). */
  @ParameterizedTest
  @ValueSource(ints = {560, 900, 1300, 1600})
  void translatedLesson(int width) throws Exception {
    Path file =
        Fx.call(() -> {
          AppContext ctx = DemoData.filled();
          long id = DemoData.englishLesson(ctx);
          try {
            javafx.scene.Scene scene = VoxNoteApp.createMainScene(ctx, width, 800);
            ctx.navigator().openLesson(id);
            LessonScreenTest.Open o = new LessonScreenTest.Open(ctx, scene, ctx.lessonState());
            o.layout();
            ((javafx.scene.control.ToggleButton) o.find("#viewBoth")).fire();
            Path both = snap(o, "translated-" + width + ".png");
            // Search in Original for words only the translation has: they show under it. A new
            // scene, because Monocle does not repaint the one already shot.
            AppContext ctx2 = DemoData.filled();
            long id2 = DemoData.englishLesson(ctx2);
            javafx.scene.Scene scene2 = VoxNoteApp.createMainScene(ctx2, width, 800);
            ctx2.navigator().openLesson(id2);
            LessonScreenTest.Open s = new LessonScreenTest.Open(ctx2, scene2, ctx2.lessonState());
            s.layout();
            ((javafx.scene.control.ToggleButton) s.find("#viewOriginal")).fire();
            ((javafx.scene.control.TextField) s.find("#searchField")).setText("usamos");
            ctx2.lessonState().setSearch("usamos", ctx2.segments().searchInLesson(id2, "usamos"));
            snap(s, "translated-search-" + width + ".png");
            return both;
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
    assertThat(file).exists();
  }

  private static Path snap(LessonScreenTest.Open o, String name) {
    try {
      o.layout();
      o.layout();
      return write(o.scene().snapshot(null), name);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void settingsScreen(int width) throws Exception {
    SettingsScreenTest.Open o = Fx.call(() -> SettingsScreenTest.open(width));
    dev.voxnote.testing.Wait.until(
        java.time.Duration.ofSeconds(10), () -> o.ctx().modelsState().devices().size() == 2);
    Path file =
        Fx.call(() -> {
          try {
            o.layout();
            o.layout();
            write(o.scene().snapshot(null), "settings-" + width + ".png");
            // The link downloader panel alone (ADR-020); it sits below the first screen.
            javafx.scene.Node panel = o.scene().lookup("#linkToolVersion").getParent();
            return write(panel.snapshot(null, null), "settings-links-" + width + ".png");
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
    assertThat(file).exists();
  }

  /** Clase en vivo (Fase 5) and the record card in Inicio while recording. */
  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void liveScreen(int width) throws Exception {
    Path file =
        Fx.call(() -> {
          try {
            LiveScreenTest.Open home = LiveScreenTest.open(width);
            LiveScreenTest.recording(home.ctx());
            home.layout();
            home.layout();
            write(home.scene().snapshot(null), "home-recording-" + width + ".png");
            LiveScreenTest.Open o = LiveScreenTest.open(width);
            LiveScreenTest.recording(o.ctx());
            o.ctx().navigator().openLive();
            o.layout();
            o.layout();
            return write(o.scene().snapshot(null), "live-" + width + ".png");
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
    assertThat(file).exists();
  }

  /** Fase 6: Buscar, Marcadores, Materia and Primer arranque, each in its own scene. */
  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void libraryScreens(int width) throws Exception {
    Path file =
        Fx.call(() -> {
          try {
            LibraryScreensTest.Open search = LibraryScreensTest.open(DemoData.filled(), width);
            search.ctx().navigator().openSearch("forma normal");
            shoot(search, "search-" + width + ".png");
            AppContext withEnglish = DemoData.filled();
            DemoData.englishLesson(withEnglish);
            LibraryScreensTest.Open translated = LibraryScreensTest.open(withEnglish, width);
            translated.ctx().navigator().openSearch("usamos");
            shoot(translated, "search-translated-" + width + ".png");
            LibraryScreensTest.Open marks = LibraryScreensTest.open(DemoData.filled(), width);
            marks.ctx().navigator().openBookmarks();
            shoot(marks, "bookmarks-" + width + ".png");
            LibraryScreensTest.Open subject = LibraryScreensTest.open(DemoData.filled(), width);
            subject.ctx().navigator().openSubject(subject.ctx().subjects().list().getFirst().id());
            shoot(subject, "subject-" + width + ".png");
            LibraryScreensTest.Open first = LibraryScreensTest.open(DemoData.empty(), width);
            first.ctx().navigator().openOnboarding();
            shoot(first, "onboarding-" + width + ".png");
            LibraryScreensTest.Open empty = LibraryScreensTest.open(DemoData.empty(), width);
            empty.ctx().models().refresh();
            return shoot(empty, "home-empty-" + width + ".png");
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
    assertThat(file).exists();
  }

  private static Path shoot(LibraryScreensTest.Open o, String name) throws IOException {
    o.layout();
    o.layout();
    return write(o.scene().snapshot(null), name);
  }

  private static Path write(WritableImage image, String name) throws IOException {
    return Png.write(image, OUT.resolve(name));
  }
}
