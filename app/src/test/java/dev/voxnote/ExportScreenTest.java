package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.voxnote.controller.LessonControllerAccess;
import dev.voxnote.model.export.ExportFormat;
import dev.voxnote.testing.Fx;
import dev.voxnote.testing.Wait;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The Exportar menu of the lesson screen (ROADMAP §9.6). */
class ExportScreenTest {

  @TempDir Path dir;

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  @ParameterizedTest
  @EnumSource(
      value = ExportFormat.class,
      names = {"TXT_SPANISH", "SRT_SPANISH"},
      mode = EnumSource.Mode.EXCLUDE)
  void eachFormatIsSavedWhereTheUserChose(ExportFormat format) throws Exception {
    LessonScreenTest.Open o = Fx.call(() -> LessonScreenTest.open(1300));
    Path target = dir.resolve("apuntes." + format.extension());
    Fx.run(() -> {
      MenuButton menu = (MenuButton) o.find("#exportButton");
      assertThat(menu.getItems()).extracting(MenuItem::isDisable).containsOnly(false);
      assertThat(menu.getItems().filtered(MenuItem::isVisible))
          .extracting(MenuItem::getText)
          .containsExactly("PDF de apuntes", "Word (DOCX)", "Texto (TXT)", "Subtítulos (SRT)");
      LessonControllerAccess.export(o.ctx().navigator(), format, target);
    });
    Wait.until(Duration.ofSeconds(20), () -> Files.exists(target));
    Wait.until(
        Duration.ofSeconds(5),
        () ->
            o.ctx().app().toastProperty().get().equals("Exportado: apuntes." + format.extension()));
    assertThat(Files.size(target)).isGreaterThan(100);
    try (var files = Files.list(dir)) {
      assertThat(files).containsExactly(target); // no temporary file left behind
    }
    assertThat(o.ctx().exports().suggestedName(DemoData.readyLesson(o.ctx()), format))
        .isEqualTo("Calculo diferencial - Limites y continuidad." + format.extension());
  }

  @Test
  void aTranslatedClassAlsoExportsItsSpanishSubtitles() throws Exception {
    AppContext ctx = Fx.call(DemoData::filled);
    long id = DemoData.englishLesson(ctx);
    Fx.run(() -> {
      try {
        javafx.scene.Scene scene = VoxNoteApp.createMainScene(ctx, 1300, 800);
        ctx.navigator().openLesson(id);
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        MenuButton menu = (MenuButton) scene.lookup("#exportButton");
        assertThat(menu.getItems().filtered(MenuItem::isVisible))
            .extracting(MenuItem::getText)
            .contains("Texto en español (TXT)", "Subtítulos en español (SRT)");
      } catch (java.io.IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
    });
    Path srt = dir.resolve("clase.srt");
    ctx.exports().export(id, ExportFormat.SRT_SPANISH, srt);
    String text = Files.readString(srt);
    assertThat(text)
        .contains("Hoy vamos a hablar del presente perfecto")
        // the paragraph not translated yet keeps its English text
        .contains("For homework, write five sentences")
        .doesNotContain("Today we are going to talk");
    assertThat(ctx.exports().suggestedName(id, ExportFormat.SRT_SPANISH))
        .isEqualTo("Ingles - Lecture 3 Present perfect (espanol).srt");

    long spanish = DemoData.readyLesson(ctx);
    assertThatThrownBy(() -> ctx.exports().export(spanish, ExportFormat.TXT_SPANISH, srt))
        .hasMessageContaining("todavía no está traducida");
  }
}
