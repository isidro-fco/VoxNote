package dev.voxnote.model.catalog;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;

/** Opens a download, optionally from a byte offset (HTTP Range). */
public interface Downloader {

  /**
   * @param status HTTP status: 200 = whole file, 206 = from the requested offset
   * @param length bytes in {@code body}, or -1 when unknown
   */
  record Response(int status, long length, InputStream body) {}

  Response open(URI url, long fromByte) throws IOException;
}
