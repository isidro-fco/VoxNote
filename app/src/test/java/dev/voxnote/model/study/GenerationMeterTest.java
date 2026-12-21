package dev.voxnote.model.study;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** What the summary panel shows while the model works (it is not stuck). */
class GenerationMeterTest {

  @Test
  void followsOnlyTheTextOfJsonValuesEvenWhenSplitInPieces() {
    JsonTextTail tail = new JsonTextTail(200);
    String json =
        "{\"points\":[{\"text\":\"La primera forma normal pide valores at\\u00f3micos\","
            + "\"minute\":3},{\"text\":\"Viene en el examen\",\"minute\":12}],"
            + "\"terms\":[{\"term\":\"Dependencia\",\"definition\":\"Un dato \\\"depende\\\"\"}]}";
    for (int i = 0; i < json.length(); i += 3) { // pieces like the model's tokens
      tail.feed(json.substring(i, Math.min(json.length(), i + 3)));
    }
    assertThat(tail.tail())
        .isEqualTo(
            "La primera forma normal pide valores atómicos · Viene en el examen · Dependencia"
                + " · Un dato \"depende\"");
    assertThat(tail.tail()).doesNotContain("points", "minute", "{", "3");
    assertThat(tail.words()).isEqualTo(15);
  }

  @Test
  void keepsTheEndStartingAtAWord() {
    JsonTextTail tail = new JsonTextTail(20);
    tail.feed("[\"uno dos tres cuatro cinco seis siete ocho\"]");
    assertThat(tail.tail()).isEqualTo("…seis siete ocho");
    for (int i = 0; i < 50; i++) { // a long answer keeps memory bounded and words whole
      tail.feed("[\"palabra número " + i + "\"]");
    }
    assertThat(tail.tail()).endsWith("número 49").startsWith("…").doesNotContain("  ");
  }

  @Test
  void readingThenWritingMovesTheStepForward() {
    AtomicLong now = new AtomicLong(1_000_000);
    GenerationMeter m = new GenerationMeter(100, now::get);
    assertThat(m.fraction()).isZero();
    m.onRead(0.5);
    assertThat(m.fraction()).isEqualTo(GenerationMeter.READING * 0.5);
    assertThat(m.activity()).isEqualTo("Leyendo el texto · 50 %");
    m.onRead(0.2); // never goes back
    assertThat(m.activity()).isEqualTo("Leyendo el texto · 50 %");

    m.onToken("{\"text\":\"Hoy");
    now.addAndGet(30_000);
    for (String t : new String[] {" vimos", " la", " normal", "ización", "\"}"}) {
      m.onToken(t);
    }
    assertThat(m.tokens()).isEqualTo(6);
    assertThat(m.fraction()).isBetween(GenerationMeter.READING, 1.0);
    assertThat(m.activity()).isEqualTo("Escribiendo · 4 palabras · 8 por minuto");
    assertThat(m.preview()).isEqualTo("Hoy vimos la normalización");

    for (int i = 0; i < 500; i++) {
      m.onToken(" x");
    }
    assertThat(m.fraction()).isEqualTo(0.98); // only the end of the step reaches 1
  }
}
