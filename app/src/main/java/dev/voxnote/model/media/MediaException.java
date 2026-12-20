package dev.voxnote.model.media;

/** A file could not be read or converted. The message is ready to show to the user. */
public class MediaException extends Exception {
  private static final long serialVersionUID = 1L;

  public MediaException(String message) {
    super(message);
  }

  public MediaException(String message, Throwable cause) {
    super(message, cause);
  }
}
