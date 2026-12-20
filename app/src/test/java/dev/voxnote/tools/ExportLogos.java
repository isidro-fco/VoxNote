package dev.voxnote.tools;

import dev.voxnote.view.control.CatLogo;
import dev.voxnote.view.control.CatLogo.Variant;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes the logo SVGs (ROADMAP §10.1). Run with {@code ./gradlew :app:exportLogos}. */
public final class ExportLogos {

  private ExportLogos() {}

  public static void main(String[] args) throws IOException {
    Path dir = Path.of(args.length > 0 ? args[0] : "docs/design/logo");
    Files.createDirectories(dir);
    write(dir.resolve("voxnote-logo.svg"), CatLogo.toSvg(Variant.ON_CHOCOLATE, true));
    write(dir.resolve("voxnote-logo-ivory.svg"), CatLogo.toSvg(Variant.ON_IVORY, true));
    write(dir.resolve("voxnote-logo-mono.svg"), CatLogo.toSvg(Variant.MONO, true));
    write(dir.resolve("voxnote-mark.svg"), CatLogo.toSvg(Variant.ON_IVORY, false));
  }

  private static void write(Path file, String svg) throws IOException {
    Files.writeString(file, svg);
    System.out.println("Wrote " + file);
  }
}
