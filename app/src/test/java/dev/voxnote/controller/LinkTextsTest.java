package dev.voxnote.controller;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.model.state.FxDispatcher;
import dev.voxnote.model.state.TranslationState;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Texts of the link downloader panel and the translation bar (ADR-020). */
class LinkTextsTest {

  @Test
  void linkToolVersion() {
    assertThat(SettingsController.linkToolText(false, true, "2026.12.12", "Deno 2.9.9"))
        .isEqualTo("Versión 2026.12.12 · Deno 2.9.9");
    assertThat(SettingsController.linkToolText(false, true, "2026.12.12", ""))
        .isEqualTo("Versión 2026.12.12 · Falta Deno: los videos de YouTube pueden fallar");
    assertThat(SettingsController.linkToolText(true, false, "", "")).isEqualTo("Revisando…");
    assertThat(SettingsController.linkToolText(false, false, "", "")).startsWith("No se encontró");
  }

  @Test
  void translationBarTexts() {
    TranslationState t = new TranslationState(FxDispatcher.direct());
    t.open(1, TranslationState.Status.NONE, "inglés", Map.of(), 4);
    assertThat(LessonController.translationText(t))
        .isEqualTo("Traduce la clase del inglés al español, sin internet.");
    t.onTranslationProgress(1, 0.5, "Traduciendo (2 de 4)…");
    assertThat(LessonController.translationText(t)).isEqualTo("Traduciendo (2 de 4)…");
    assertThat(LessonController.translationActionText(t.statusProperty().get()))
        .isEqualTo("Cancelar");
    t.onTranslated(1, Map.of(10L, "Hola"));
    assertThat(t.viewProperty().get()).isEqualTo(TranslationState.View.BOTH);
    t.onTranslationDone(1, 0, "Clase traducida al español.");
    assertThat(LessonController.translationText(t)).isEqualTo("Traducida al español del inglés.");
    t.forget(10L);
    assertThat(t.statusProperty().get()).isEqualTo(TranslationState.Status.PARTIAL);
    assertThat(LessonController.translationText(t)).isEqualTo("Falta traducir 1 párrafo.");
    t.onTranslationFailed(2, "otra clase"); // ignored
    assertThat(t.statusProperty().get()).isEqualTo(TranslationState.Status.PARTIAL);
  }
}
