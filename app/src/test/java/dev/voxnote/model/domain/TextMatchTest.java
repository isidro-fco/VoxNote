package dev.voxnote.model.domain;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.model.domain.TextMatch.Range;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The words highlighted in a paragraph follow the same rules as the FTS5 search. */
class TextMatchTest {

  private static List<String> words(String text, String query) {
    return TextMatch.find(text, query).stream()
        .map(r -> text.substring(r.start(), r.end()))
        .toList();
  }

  @Test
  void ignoresAccentsAndCaseAndMatchesWholeWords() {
    assertThat(words("La célula se divide; CELULA y celulares.", "celula"))
        .containsExactly("célula", "CELULA", "celulares"); // last word: prefix
    assertThat(words("La célula se divide; CELULA y celulares.", "celula divide"))
        .containsExactly("célula", "divide", "CELULA"); // only the last word is a prefix
    assertThat(words("forma normal y formalidad", "forma normal"))
        .containsExactly("forma", "normal");
  }

  @Test
  void rangesPointAtTheOriginalText() {
    assertThat(TextMatch.find("¿Qué es la mitosis?", "mitosis")).containsExactly(new Range(11, 18));
    // Decomposed accents (NFD) stay inside their word.
    String nfd = "La célula";
    assertThat(words(nfd, "célula")).containsExactly("célula");
  }

  @Test
  void aTextMatchesWhenItHasEveryWord() {
    assertThat(TextMatch.matchesAll("He visitado la Ciudad de México", "ciudad de mexi")).isTrue();
    assertThat(TextMatch.matchesAll("I have visited Mexico City", "ciudad de mexico")).isFalse();
    assertThat(TextMatch.matchesAll("I have visited Mexico City", "  ")).isFalse();
  }

  @Test
  void aBlankOrSymbolOnlyQueryFindsNothing() {
    assertThat(TextMatch.find("Hola", "")).isEmpty();
    assertThat(TextMatch.find("Hola", "  \"*)( ")).isEmpty();
    assertThat(TextMatch.find(null, "hola")).isEmpty();
    assertThat(TextMatch.terms("Normalización, ¿forma?")).containsExactly("normalizacion", "forma");
  }
}
