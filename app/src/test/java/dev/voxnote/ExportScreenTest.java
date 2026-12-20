package dev.voxnote;

import static org.assertj.core.api.Assertions.assertThat;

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
  @EnumSource(ExportFormat.class)
  void eachFormatIsSavedWhereTheUserChose(ExportFormat format) throws Exception {
    LessonScreenTest.Open o = Fx.call(() -> LessonScreenTest.open(1300));
    Path target = dir.resolve("apuntes." + format.extension());
    Fx.run(() -> {
      MenuButton menu = (MenuButton) o.find("#exportButton");
      assertThat(menu.getItems()).extracting(MenuItem::isDisable).containsOnly(false);
      assertThat(menu.getItems())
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
}
