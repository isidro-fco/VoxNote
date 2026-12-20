package dev.voxnote.model.link;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;

/** Checks what the user pasted before anything is downloaded. */
public final class Links {

  private Links() {}

  /**
   * The link as an http(s) URL, or empty when it is not one. Text around it is trimmed and a
   * missing scheme ("youtu.be/abc") gets https.
   */
  public static Optional<String> normalize(String text) {
    if (text == null) {
      return Optional.empty();
    }
    String t = text.strip();
    if (t.isEmpty() || t.contains(" ") || t.startsWith("-")) {
      return Optional.empty();
    }
    if (!t.contains("://")) {
      t = "https://" + t;
    }
    try {
      URI uri = new URI(t);
      String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
      String host = uri.getHost();
      if (!(scheme.equals("http") || scheme.equals("https"))
          || host == null
          || !host.contains(".")) {
        return Optional.empty();
      }
      return Optional.of(uri.toString());
    } catch (URISyntaxException e) {
      return Optional.empty();
    }
  }

  /** A short name for the site, shown while downloading: "youtube.com". */
  public static String site(String url) {
    try {
      String host = new URI(url).getHost();
      if (host == null) {
        return url;
      }
      host = host.toLowerCase(Locale.ROOT);
      for (String prefix : new String[] {"www.", "m.", "music."}) {
        if (host.startsWith(prefix)) {
          host = host.substring(prefix.length());
        }
      }
      return host.equals("youtu.be") ? "youtube.com" : host;
    } catch (URISyntaxException e) {
      return url;
    }
  }
}
