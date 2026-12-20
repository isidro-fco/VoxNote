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
    assertThat(validate("llm/translate.schema.json", read("examples/llm/translate.json")))
        .isEmpty();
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

  @Test
  void bundledModelCatalogIsValidAndConsistent() throws IOException {
    JsonNode catalog;
    try (var in = ContractsTest.class.getResourceAsStream("/dev/voxnote/models/models.json")) {
      assertThat(in).as("models.json in the app resources").isNotNull();
      catalog = JSON.readTree(in);
    }
    assertThat(validate("models/catalog.schema.json", catalog)).isEmpty();

    Set<String> ids = new HashSet<>();
    Set<String> tiers = new HashSet<>();
    int defaultAsr = 0;
    for (JsonNode m : catalog.get("models")) {
      assertThat(ids.add(m.get("id").asText())).as("unique id %s", m.get("id")).isTrue();
      assertThat(m.get("url").asText()).endsWith("/" + m.get("file").asText());
      if ("asr".equals(m.get("kind").asText())) {
        tiers.add(m.get("tier").asText());
        defaultAsr += m.path("default").asBoolean() ? 1 : 0;
      }
    }
    assertThat(tiers).containsExactlyInAnyOrder("fast", "balanced", "max");
    assertThat(defaultAsr).as("exactly one recommended speech model").isEqualTo(1);
  }

  @Test
  void catalogRejectsUnknownLicensesAndPlainHttp() throws IOException {
    ObjectNode entry =
        (ObjectNode)
            JSON.readTree(
                """
                {"id":"x-model","kind":"vad","name":"X","file":"x.bin",
                 "url":"https://example.org/x.bin","sha256":"%s","size_bytes":1,
                 "license":"MIT","license_url":"https://example.org/l","devices":["CPU"]}
                """
                    .formatted("a".repeat(64)));
    ObjectNode catalog = JSON.createObjectNode().put("catalog_version", 1);
    catalog.putArray("models").add(entry);
    assertThat(validate("models/catalog.schema.json", catalog)).isEmpty();

    entry.put("license", "CC-BY-NC-4.0");
    assertThat(validate("models/catalog.schema.json", catalog)).isNotEmpty();
    entry.put("license", "MIT").put("url", "http://example.org/x.bin");
    assertThat(validate("models/catalog.schema.json", catalog)).isNotEmpty();
    entry.put("url", "https://example.org/x.bin").put("kind", "asr");
    assertThat(validate("models/catalog.schema.json", catalog)).as("asr needs a tier").isNotEmpty();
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
