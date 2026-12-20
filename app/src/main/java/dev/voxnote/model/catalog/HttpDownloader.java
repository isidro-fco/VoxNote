package dev.voxnote.model.catalog;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Downloads over HTTPS with the JDK client. The only network access of the app (CLAUDE.md: no
 * network at runtime except in the model manager); ArchUnit enforces it.
 */
public final class HttpDownloader implements Downloader {

  private final HttpClient client;
  private final String userAgent;

  public HttpDownloader(String userAgent) {
    this.userAgent = userAgent;
    this.client =
        HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL) // never from https to http
            .connectTimeout(Duration.ofSeconds(20))
            .build();
  }

  @Override
  public Response open(URI url, long fromByte) throws IOException {
    if (!"https".equalsIgnoreCase(url.getScheme())) {
      throw new ModelException("Solo se descargan modelos por HTTPS: " + url);
    }
    HttpRequest.Builder request = HttpRequest.newBuilder(url).header("User-Agent", userAgent).GET();
    if (fromByte > 0) {
      request.header("Range", "bytes=" + fromByte + "-");
    }
    try {
      HttpResponse<InputStream> r =
          client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
      long length = r.headers().firstValueAsLong("Content-Length").orElse(-1);
      return new Response(r.statusCode(), length, r.body());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("Descarga interrumpida", e);
    }
  }
}
