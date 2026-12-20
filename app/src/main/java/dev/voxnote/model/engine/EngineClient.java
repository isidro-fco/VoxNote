package dev.voxnote.model.engine;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Talks the JSON Lines protocol (contracts/ipc) with one running engine. Each command gets a future
 * completed by its terminal event; streaming events (progress, segment, token) go to the listener
 * given with the command.
 */
public final class EngineClient implements AutoCloseable {

  static final ObjectMapper JSON = new ObjectMapper();
  private static final Logger LOG = LoggerFactory.getLogger(EngineClient.class);

  private record Pending(CompletableFuture<EngineEvent> result, Consumer<EngineEvent> listener) {}

  private final EngineProcess process;
  private final String name;
  private final Map<String, Pending> pending = new ConcurrentHashMap<>();
  private final CompletableFuture<Void> exited = new CompletableFuture<>();
  private volatile boolean closing;

  public EngineClient(EngineProcess process, String name) {
    this.process = process;
    this.name = name;
    Thread.ofVirtual().name(name + "-stdout").start(this::readLoop);
  }

  /** A new command with {@code v}, a fresh {@code id} and {@code cmd}. */
  public static ObjectNode command(String cmd) {
    ObjectNode node = JSON.createObjectNode();
    node.put("v", 1);
    node.put("id", UUID.randomUUID().toString());
    node.put("cmd", cmd);
    return node;
  }

  /** Sends a command; the future completes with its terminal event or fails on error/crash. */
  public CompletableFuture<EngineEvent> send(ObjectNode command) {
    return send(command, e -> {});
  }

  /** Sends a command, passing its streaming events to {@code listener} (reader thread). */
  public CompletableFuture<EngineEvent> send(ObjectNode command, Consumer<EngineEvent> listener) {
    String id = command.path("id").asText();
    CompletableFuture<EngineEvent> result = new CompletableFuture<>();
    if (exited.isDone()) {
      result.completeExceptionally(crashed(null));
      return result;
    }
    pending.put(id, new Pending(result, listener));
    try {
      process.send(JSON.writeValueAsString(command));
    } catch (IOException e) {
      pending.remove(id);
      result.completeExceptionally(crashed(e));
    }
    return result;
  }

  /**
   * Sends a command that gets no reply of its own, such as {@code cancel} (its {@code canceled}
   * answer arrives under the id of the command it stops).
   */
  public void sendNoReply(ObjectNode command) {
    try {
      process.send(JSON.writeValueAsString(command));
    } catch (IOException e) {
      LOG.debug("{}: could not send {}", name, command.path("cmd").asText(), e);
    }
  }

  /** Commands waiting for their terminal event. */
  public int inFlight() {
    return pending.size();
  }

  /** Completes when the engine's output ends (it exited or crashed). */
  public CompletableFuture<Void> exited() {
    return exited;
  }

  public boolean isAlive() {
    return process.isAlive() && !exited.isDone();
  }

  public String name() {
    return name;
  }

  private void readLoop() {
    try {
      for (String line = process.readLine(); line != null; line = process.readLine()) {
        dispatch(line);
      }
    } catch (IOException e) {
      LOG.debug("{} output closed", name, e);
    } finally {
      EngineException crash = crashed(null);
      pending.values().forEach(p -> p.result.completeExceptionally(crash));
      pending.clear();
      exited.complete(null);
    }
  }

  private void dispatch(String line) {
    JsonNode node;
    try {
      node = JSON.readTree(line);
    } catch (JsonProcessingException e) {
      LOG.warn("{} sent a line that is not JSON: {}", name, line);
      return;
    }
    EngineEvent event =
        new EngineEvent(node.path("id").asText(), node.path("event").asText(), node);
    // A cancel is answered with "canceled" under the id of the command it stopped.
    Pending p = pending.get(event.id());
    if (p == null) {
      if (!"pong".equals(event.event())) {
        LOG.debug("{}: event for unknown id {}: {}", name, event.id(), line);
      }
      return;
    }
    if (!event.isTerminal()) {
      try {
        p.listener.accept(event);
      } catch (RuntimeException e) {
        LOG.warn("{}: listener failed for {}", name, event.event(), e);
      }
      return;
    }
    pending.remove(event.id());
    if (event.isError()) {
      p.result.completeExceptionally(EngineException.fromEvent(event));
    } else {
      p.result.complete(event);
    }
  }

  private EngineException crashed(Throwable cause) {
    return new EngineException(
        EngineException.Code.CRASHED,
        closing ? name + " se cerró" : name + " dejó de responder",
        !closing,
        cause);
  }

  /** Asks the engine to shut down, then kills it if needed. */
  @Override
  public void close() {
    closing = true;
    try {
      process.send(JSON.writeValueAsString(command("shutdown")));
    } catch (IOException ignored) {
      // already gone
    }
    process.close();
  }
}
