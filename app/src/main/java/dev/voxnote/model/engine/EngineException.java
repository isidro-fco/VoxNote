package dev.voxnote.model.engine;

/** An engine answered with an error event, or could not be reached. */
public class EngineException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Error codes of contracts/ipc/common.schema.json, plus CRASHED and TIMEOUT for the client. */
  public enum Code {
    MODEL_NOT_FOUND,
    DEVICE_UNAVAILABLE,
    OUT_OF_MEMORY,
    BAD_AUDIO,
    CANCELED,
    PROTOCOL_VERSION,
    INTERNAL,
    CRASHED,
    TIMEOUT
  }

  private final Code code;
  private final boolean retryable;

  public EngineException(Code code, String message, boolean retryable) {
    super(message);
    this.code = code;
    this.retryable = retryable;
  }

  public EngineException(Code code, String message, boolean retryable, Throwable cause) {
    super(message, cause);
    this.code = code;
    this.retryable = retryable;
  }

  static EngineException fromEvent(EngineEvent e) {
    Code code;
    try {
      code = Code.valueOf(e.text("code"));
    } catch (IllegalArgumentException | NullPointerException ex) {
      code = Code.INTERNAL;
    }
    return new EngineException(code, e.text("message"), e.body().path("retryable").asBoolean());
  }

  public Code code() {
    return code;
  }

  public boolean retryable() {
    return retryable;
  }
}
