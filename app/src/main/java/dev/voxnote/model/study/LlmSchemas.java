package dev.voxnote.model.study;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The LLM output schemas of contracts/llm, shipped as resources, with every {@code $ref} inlined so
 * llama.cpp can turn them into a grammar without resolving other files.
 */
public final class LlmSchemas {

  private static final String DIR = "/dev/voxnote/contracts/llm/";
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Map<String, JsonNode> RAW = new HashMap<>();

  private LlmSchemas() {}

  public static JsonNode extract() {
    return inlined("extract.schema.json");
  }

  public static JsonNode summary() {
    return inlined("summary.schema.json");
  }

  public static JsonNode quiz() {
    return inlined("quiz.schema.json");
  }

  public static JsonNode translate() {
    return inlined("translate.schema.json");
  }

  static synchronized JsonNode raw(String file) {
    return RAW.computeIfAbsent(
        file,
        f -> {
          try (InputStream in = LlmSchemas.class.getResourceAsStream(DIR + f)) {
            if (in == null) {
              throw new IllegalStateException("Missing schema " + f);
            }
            return JSON.readTree(in);
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
  }

  /** A copy of the schema with references replaced by their definitions. */
  static JsonNode inlined(String file) {
    JsonNode copy = raw(file).deepCopy();
    JsonNode result = resolve(copy, file, 0);
    if (result instanceof ObjectNode o) {
      o.remove("$defs");
      o.remove("$id");
      o.remove("$schema");
    }
    return result;
  }

  private static JsonNode resolve(JsonNode node, String file, int depth) {
    if (depth > 16) {
      throw new IllegalStateException("Schema references nest too deep in " + file);
    }
    if (node instanceof ObjectNode o) {
      JsonNode ref = o.get("$ref");
      if (ref != null && ref.isTextual()) {
        String target = ref.asText();
        int hash = target.indexOf('#');
        String targetFile = hash <= 0 ? file : target.substring(0, hash);
        String pointer = hash < 0 ? "" : target.substring(hash + 1);
        JsonNode def = raw(targetFile).at(pointer);
        if (def.isMissingNode()) {
          throw new IllegalStateException("Unresolved $ref " + target + " in " + file);
        }
        return resolve(def.deepCopy(), targetFile, depth + 1);
      }
      Iterator<Map.Entry<String, JsonNode>> fields = o.fields();
      Map<String, JsonNode> replaced = new HashMap<>();
      while (fields.hasNext()) {
        Map.Entry<String, JsonNode> f = fields.next();
        if (!f.getKey().equals("$defs")) {
          replaced.put(f.getKey(), resolve(f.getValue(), file, depth));
        }
      }
      replaced.forEach(o::set);
      return o;
    }
    if (node instanceof ArrayNode a) {
      for (int i = 0; i < a.size(); i++) {
        a.set(i, resolve(a.get(i), file, depth));
      }
    }
    return node;
  }
}
