package dev.voxnote.model.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Function;

/**
 * An in-memory engine for tests. Each command is answered by a script: a function from the command
 * to the event lines to emit. Scripts can be read from a recorded {@code .jsonl} conversation
 * (contracts/examples/ipc) or written by hand.
 */
public final class FakeEngineProcess implements EngineProcess {

  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String EOF = "\u0000EOF";

  /** Answers to one command; return an empty list for "no answer" (a hung command). */
  public interface Script extends Function<ObjectNode, List<String>> {}

  private final Map<String, Script> scripts;
  private final BlockingQueue<String> out = new LinkedBlockingQueue<>();
  private final List<ObjectNode> received = new CopyOnWriteArrayList<>();
  private volatile boolean alive = true;

  public FakeEngineProcess(Map<String, Script> scripts) {
    this.scripts = new HashMap<>(scripts);
  }

  /** Replays a recorded conversation: each command gets the events of its first exchange. */
  public static FakeEngineProcess fromRecording(Path jsonl) throws IOException {
    Map<String, List<JsonNode>> answers = new HashMap<>();
    Map<String, String> cmdById = new HashMap<>();
    for (String line : Files.readAllLines(jsonl)) {
      if (line.isBlank()) {
        continue;
      }
      JsonNode node = JSON.readTree(line);
      String id = node.path("id").asText();
      if (node.has("cmd")) {
        String cmd = node.path("cmd").asText();
        if (!answers.containsKey(cmd)) { // the first exchange of each command is the script
          cmdById.put(id, cmd);
          answers.put(cmd, new ArrayList<>());
        }
      } else if (cmdById.containsKey(id)) {
        answers.get(cmdById.get(id)).add(node);
      }
    }
    Map<String, Script> scripts = new HashMap<>();
    answers.forEach((cmd, events) ->
        scripts.put(
            cmd,
            command -> {
              List<String> lines = new ArrayList<>();
              for (JsonNode e : events) {
                ObjectNode copy = (ObjectNode) e.deepCopy();
                copy.put("id", command.path("id").asText());
                if (copy.has("target_id")) {
                  copy.put("target_id", command.path("target_id").asText());
                }
                lines.add(copy.toString());
              }
              return lines;
            }));
    return new FakeEngineProcess(scripts);
  }

  /** Adds or replaces the script of a command. */
  public FakeEngineProcess on(String cmd, Script script) {
    scripts.put(cmd, script);
    return this;
  }

  /** Emits a line now, as if the engine wrote it on its own (e.g. from a worker thread). */
  public void emit(String line) {
    out.add(line);
  }

  /** Simulates a crash: output ends, the process is gone. */
  public void crash() {
    alive = false;
    out.add(EOF);
  }

  public List<ObjectNode> received() {
    return received;
  }

  @Override
  public void send(String line) throws IOException {
    if (!alive) {
      throw new IOException("engine is dead");
    }
    ObjectNode command = (ObjectNode) JSON.readTree(line);
    received.add(command);
    String cmd = command.path("cmd").asText();
    if ("shutdown".equals(cmd)) {
      crash();
      return;
    }
    Script script = scripts.get(cmd);
    if (script == null) {
      out.add(error(command, "INTERNAL", "unsupported " + cmd));
      return;
    }
    out.addAll(script.apply(command));
  }

  @Override
  public String readLine() {
    try {
      String line = out.take();
      return EOF.equals(line) ? null : line;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return null;
    }
  }

  @Override
  public boolean isAlive() {
    return alive;
  }

  @Override
  public void close() {
    if (alive) {
      crash();
    }
  }

  // ---- helpers for hand-written scripts ----

  public static String event(ObjectNode command, String event, String... fieldsJson) {
    ObjectNode e = JSON.createObjectNode();
    e.put("v", 1);
    e.put("id", command.path("id").asText());
    e.put("event", event);
    try {
      for (String f : fieldsJson) {
        ((ObjectNode) JSON.readTree(f)).properties().forEach(p -> e.set(p.getKey(), p.getValue()));
      }
    } catch (IOException ex) {
      throw new IllegalArgumentException(ex);
    }
    return e.toString();
  }

  public static String error(ObjectNode command, String code, String message) {
    return event(
        command,
        "error",
        "{\"code\":\"" + code + "\",\"message\":\"" + message + "\",\"retryable\":true}");
  }
}
