package dev.voxnote.model.catalog;

import java.io.IOException;

/** A model could not be downloaded, verified or installed. The message is for the user. */
public final class ModelException extends IOException {
  private static final long serialVersionUID = 1L;

  public ModelException(String message) {
    super(message);
  }

  public ModelException(String message, Throwable cause) {
    super(message, cause);
  }
}
