package dev.voxnote.model.engine;

import com.fasterxml.jackson.databind.JsonNode;

/** One event line from an engine (contracts/ipc/events). */
public record EngineEvent(String id, String event, JsonNode body) {

  /** Events that end the command they answer; the rest (progress, segment, token) stream. */
  public boolean isTerminal() {
    return switch (event) {
      case "progress", "segment", "token" -> false;
      default -> true;
    };
  }

  public boolean isError() {
    return "error".equals(event);
  }

  public String text(String field) {
    JsonNode n = body.get(field);
    return n == null || n.isNull() ? null : n.asText();
  }

  public long longValue(String field) {
    return body.path(field).asLong();
  }

  public double doubleValue(String field) {
    return body.path(field).asDouble();
  }
}
