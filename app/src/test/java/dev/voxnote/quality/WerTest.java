package dev.voxnote.quality;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class WerTest {

  @Test
  void identicalTextsAfterNormalisationScoreZero() {
    Wer.Result r =
        Wer.compute("¡Qué tristeza, terminar mis días!", "qué tristeza terminar   mis días");
    assertThat(r.errors()).isZero();
    assertThat(r.referenceWords()).isEqualTo(5);
  }

  @Test
  void countsSubstitutionsDeletionsAndInsertions() {
    assertThat(Wer.compute("el águila vio", "la águila vio").substitutions()).isEqualTo(1);
    assertThat(Wer.compute("el águila vio al cazador", "el águila vio cazador").deletions())
        .isEqualTo(1);
    assertThat(Wer.compute("vio al cazador", "vio al cazador ya").insertions()).isEqualTo(1);
    Wer.Result r = Wer.compute("el águila vio al cazador", "la águila vio cazador ya");
    assertThat(r.errors()).isEqualTo(3);
    assertThat(r.rate()).isCloseTo(0.6, within(1e-9));
  }

  @Test
  void accentsCount() {
    assertThat(Wer.compute("fábula", "fabula").substitutions()).isEqualTo(1);
  }

  @Test
  void resultsAddUp() {
    Wer.Result total = Wer.compute("a b", "a c").plus(Wer.compute("d e f", "d e f"));
    assertThat(total.rate()).isCloseTo(0.2, within(1e-9));
  }
}
