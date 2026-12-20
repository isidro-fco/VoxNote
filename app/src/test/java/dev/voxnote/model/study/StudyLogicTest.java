package dev.voxnote.model.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Summary;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Blocks, time snapping, output checks and prompts of the study AI (ROADMAP §9.3). */
class StudyLogicTest {

  private static final ObjectMapper JSON = new ObjectMapper();

  private static Segment seg(int idx, long start, long end, String text) {
    return new Segment(idx + 1, 7, idx, start, end, text, false);
  }

  private static final List<Segment> SEGMENTS =
      List.of(
          seg(0, 0, 9_000, "Hoy vemos la normalización."),
          seg(1, 9_000, 20_000, "La primera forma normal pide valores atómicos."),
          seg(2, 25_000, 31_000, "Para el lunes, ejercicios del capítulo tres."));

  @Test
  void snapsToTheSegmentThatContainsTheTimeOrTheNearestOne() {
    Timeline t = new Timeline(SEGMENTS);
    assertThat(t.snap(0)).isZero();
    assertThat(t.snap(12_345)).isEqualTo(9_000); // inside the second paragraph
    assertThat(t.snap(21_000)).isEqualTo(9_000); // gap, closer to the end of the second
    assertThat(t.snap(24_000)).isEqualTo(25_000); // gap, closer to the third
    assertThat(t.snap(999_999)).isEqualTo(25_000); // invented minute after the end
    assertThat(t.snap(-50)).isZero();
    assertThat(new Timeline(List.of()).snap(1234)).isEqualTo(1234);
  }

  @Test
  void splitsTheTranscriptInTimedBlocksOfAboutTenMinutes() {
    List<Segment> long_ = new ArrayList<>();
    for (int i = 0; i < 50; i++) {
      long start = i * 60_000L; // one paragraph a minute: 50 minutes
      long_.add(seg(i, start, start + 50_000, "Párrafo " + i));
    }
    long_.add(seg(50, 3_060_000, 3_061_000, "   ")); // blank lines are skipped
    List<String> blocks = TranscriptBlocks.split(long_);
    assertThat(blocks).hasSize(5);
    assertThat(blocks.getFirst()).startsWith("[t=0] Párrafo 0\n").contains("[t=540000] Párrafo 9");
    assertThat(blocks.get(1)).startsWith("[t=600000] Párrafo 10\n");
    assertThat(String.join("", blocks).lines()).hasSize(50);

    List<String> small = TranscriptBlocks.split(long_.subList(0, 10), 600_000, 40);
    assertThat(small).allSatisfy(b -> assertThat(b.length()).isLessThanOrEqualTo(40));
    assertThat(String.join("", small).lines()).hasSize(10);
  }

  @Test
  void summaryNeedsFourPointsDropsDuplicatesAndSnapsTimes() throws Exception {
    Timeline t = new Timeline(SEGMENTS);
    JsonNode ok =
        JSON.readTree(
            """
            {"points":[{"text":"Normalización","at_ms":100},{"text":"normalización ","at_ms":5},
              {"text":"1FN: valores atómicos","at_ms":12000},{"text":"Ejemplo","at_ms":15000},
              {"text":"Tarea","at_ms":90000},{"text":" ","at_ms":0}],
             "terms":[{"term":"1FN","definition":"Primera forma normal","at_ms":10000},
              {"term":"1fn","at_ms":10000}],
             "homework":[{"text":"Ejercicios del capítulo 3","at_ms":26000}]}
            """);
    Summary s = StudyParser.summary(ok, t);
    assertThat(s.points())
        .extracting(Summary.TimedText::atMs)
        .containsExactly(0L, 9_000L, 9_000L, 25_000L);
    assertThat(s.terms())
        .singleElement()
        .satisfies(term -> {
          assertThat(term.definition()).isEqualTo("Primera forma normal");
          assertThat(term.atMs()).isEqualTo(9_000);
        });
    assertThat(s.homework()).extracting(Summary.TimedText::atMs).containsExactly(25_000L);

    JsonNode few = JSON.readTree("{\"points\":[{\"text\":\"Uno\",\"at_ms\":0}],\"terms\":[]}");
    assertThatThrownBy(() -> StudyParser.summary(few, t))
        .isInstanceOf(StudyParser.InvalidOutputException.class);
  }

  @Test
  void quizKeepsThreeToTenDistinctCards() throws Exception {
    Timeline t = new Timeline(SEGMENTS);
    StringBuilder items = new StringBuilder();
    for (int i = 0; i < 14; i++) {
      items
          .append(i == 0 ? "" : ",")
          .append("{\"question\":\"¿Pregunta número ")
          .append(i % 12)
          .append("?\",\"answer\":\"Respuesta\",\"at_ms\":")
          .append(i * 3000)
          .append('}');
    }
    List<QuizItem> quiz = StudyParser.quiz(JSON.readTree("{\"items\":[" + items + "]}"), 7, t);
    assertThat(quiz).hasSize(10);
    assertThat(quiz).allSatisfy(q -> assertThat(q.lessonId()).isEqualTo(7));
    assertThat(quiz).extracting(QuizItem::atMs).containsOnly(0L, 9_000L, 25_000L);

    JsonNode two =
        JSON.readTree(
            "{\"items\":[{\"question\":\"¿Qué es 1FN?\",\"answer\":\"Una forma\",\"at_ms\":0},"
                + "{\"question\":\"¿Qué es 1FN?\",\"answer\":\"Otra\",\"at_ms\":0},"
                + "{\"question\":\"¿Y 2FN?\",\"answer\":\"\",\"at_ms\":0}]}");
    assertThatThrownBy(() -> StudyParser.quiz(two, 7, t))
        .isInstanceOf(StudyParser.InvalidOutputException.class)
        .hasMessageContaining("1 preguntas");
  }

  @Test
  void summaryJsonRoundTripsAndMatchesTheContractShape() {
    Summary s =
        new Summary(
            List.of(new Summary.TimedText("Punto", 1000)),
            List.of(new Summary.Term("1FN", "", 2000), new Summary.Term("2FN", "Segunda", 3000)),
            List.of());
    String json = SummaryJson.write(s);
    assertThat(json).doesNotContain("\"definition\":\"\"");
    assertThat(SummaryJson.read(json)).isEqualTo(s);
  }

  @Test
  void promptsFillEveryPlaceholder() {
    String p =
        Prompts.render(Prompts.EXTRACT, Map.of("title", "Clase 12", "transcript", "[t=0] Hola"));
    assertThat(p).contains("Clase 12").contains("[t=0] Hola").doesNotContain("{{");
    assertThat(Prompts.render(Prompts.QUIZ, Map.of("title", "T", "summary", "{}")))
        .contains("3 y 10");
    assertThatThrownBy(() -> Prompts.render(Prompts.SUMMARY, Map.of("title", "T")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(Prompts.VERSION).isEqualTo("extract.v1+summary.v1+quiz.v1");
  }

  @Test
  void schemasShipWithEveryReferenceInlined() {
    for (JsonNode schema : List.of(LlmSchemas.extract(), LlmSchemas.summary(), LlmSchemas.quiz())) {
      assertThat(schema.toString()).doesNotContain("$ref").doesNotContain("$defs");
      assertThat(schema.path("type").asText()).isEqualTo("object");
    }
    assertThat(LlmSchemas.summary().at("/properties/points/minItems").asInt()).isEqualTo(4);
    assertThat(LlmSchemas.quiz().at("/properties/items/maxItems").asInt()).isEqualTo(10);
  }
}
