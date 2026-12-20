package dev.voxnote.model.study;

import java.util.Locale;
import java.util.Map;

/** Names of the languages a class can be in, for prompts and messages (ADR-020). */
public final class Languages {

  /** The only translation target for now. */
  public static final String SPANISH = "es";

  private static final Map<String, String> NAMES =
      Map.ofEntries(
          Map.entry("es", "español"),
          Map.entry("en", "inglés"),
          Map.entry("fr", "francés"),
          Map.entry("pt", "portugués"),
          Map.entry("de", "alemán"),
          Map.entry("it", "italiano"),
          Map.entry("ja", "japonés"),
          Map.entry("zh", "chino"),
          Map.entry("ko", "coreano"),
          Map.entry("ru", "ruso"),
          Map.entry("ar", "árabe"),
          Map.entry("hi", "hindi"),
          Map.entry("nl", "neerlandés"),
          Map.entry("pl", "polaco"),
          Map.entry("tr", "turco"),
          Map.entry("uk", "ucraniano"),
          Map.entry("ca", "catalán"));

  private Languages() {}

  /** "inglés" for en; an unknown code gives "otro idioma". */
  public static String name(String code) {
    if (code == null || code.isBlank()) {
      return "otro idioma";
    }
    return NAMES.getOrDefault(code.toLowerCase(Locale.ROOT), "otro idioma");
  }

  public static boolean isSpanish(String code) {
    return code != null && code.toLowerCase(Locale.ROOT).startsWith(SPANISH);
  }
}
