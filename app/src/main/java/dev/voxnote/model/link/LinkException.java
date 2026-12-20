package dev.voxnote.model.link;

/** A link could not be downloaded; the message is for the user, in Spanish. */
public final class LinkException extends Exception {

  private static final long serialVersionUID = 1L;

  public LinkException(String message) {
    super(message);
  }

  public LinkException(String message, Throwable cause) {
    super(message, cause);
  }
}
