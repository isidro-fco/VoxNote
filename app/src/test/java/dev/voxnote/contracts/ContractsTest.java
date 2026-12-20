package dev.voxnote.contracts;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SpecVersion.VersionFlag;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The examples in contracts/examples must be valid, and every message must have an example. */
class ContractsTest {

  private static final String BASE = "https://voxnote.dev/contracts/";
  private static final Path CONTRACTS =
      Path.of(System.getProperty("voxnote.contracts", "../contracts"));
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final JsonSchemaFactory FACTORY =
      JsonSchemaFactory.getInstance(
          VersionFlag.V202012,
          builder ->
              builder.schemaMappers(
                  mappers -> mappers.mapPrefix(BASE, CONTRACTS.toUri().toString())));

  @Test
  void everyIpcExampleIsValidAndEveryMessageIsCovered() throws IOException {
    Set<String> covered = new HashSet<>();
    for (Path file : list(CONTRACTS.resolve("examples/ipc"), ".jsonl")) {
      List<String> lines = Files.readAllLines(file);
      for (int i = 0; i < lines.size(); i++) {
        if (lines.get(i).isBlank()) {
          continue;
        }
        JsonNode message = JSON.readTree(lines.get(i));
        String schema = schemaFor(message);
        covered.add(schema);
        assertThat(validate(schema, message)).as("%s line %d", file.getFileName(), i + 1).isEmpty();
      }
    }
    Set<String> all = new HashSet<>();
    for (String kind : List.of("commands", "events")) {
      for (Path schema : list(CONTRACTS.resolve("ipc/" + kind), ".schema.json")) {
        all.add("ipc/" + kind + "/" + schema.getFileName());
      }
    }
    assertThat(all).hasSize(21);
    assertThat(covered).containsExactlyInAnyOrderElementsOf(all);
  }

  @Test
  void llmExamplesAreValid() throws IOException {
    assertThat(validate("llm/summary.schema.json", read("examples/llm/summary.json"))).isEmpty();
    assertThat(validate("llm/quiz.schema.json", read("examples/llm/quiz.json"))).isEmpty();
  }

  @Test
  void rejectsMessagesOutsideTheContract() throws IOException {
    ObjectNode noVersion = (ObjectNode) JSON.readTree("{\"id\":\"x\",\"cmd\":\"hello\"}");
    assertThat(validate("ipc/commands/hello.schema.json", noVersion)).isNotEmpty();

    JsonNode badDevice =
        JSON.readTree(
            "{\"v\":1,\"id\":\"a\",\"cmd\":\"load_model\",\"model_path\":\"m\",\"device\":\"TPU\"}");
    assertThat(validate("ipc/commands/load_model.schema.json", badDevice)).isNotEmpty();

    JsonNode extra = JSON.readTree("{\"v\":1,\"id\":\"p\",\"event\":\"pong\",\"extra\":true}");
    assertThat(validate("ipc/events/pong.schema.json", extra)).isNotEmpty();

    JsonNode futureVersion = JSON.readTree("{\"v\":2,\"id\":\"h\",\"cmd\":\"hello\"}");
    assertThat(validate("ipc/commands/hello.schema.json", futureVersion)).isNotEmpty();
  }

  @Test
  void summaryNeedsFourToEightPoints() throws IOException {
    ObjectNode summary = (ObjectNode) read("examples/llm/summary.json");
    summary.withArray("points").remove(0);
    assertThat(validate("llm/summary.schema.json", summary)).isNotEmpty();
  }

  private static String schemaFor(JsonNode message) {
    if (message.has("cmd")) {
      return "ipc/commands/" + message.get("cmd").asText() + ".schema.json";
    }
    return "ipc/events/" + message.get("event").asText() + ".schema.json";
  }

  private static Set<ValidationMessage> validate(String schemaPath, JsonNode node) {
    JsonSchema schema = FACTORY.getSchema(SchemaLocation.of(BASE + schemaPath));
    return schema.validate(node);
  }

  private static JsonNode read(String path) throws IOException {
    return JSON.readTree(CONTRACTS.resolve(path).toFile());
  }

  private static List<Path> list(Path dir, String suffix) throws IOException {
    try (Stream<Path> files = Files.list(dir)) {
      return files.filter(p -> p.getFileName().toString().endsWith(suffix)).sorted().toList();
    }
  }
}
