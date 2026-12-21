package dev.voxnote.model.link;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Which JavaScript runtime yt-dlp gets for YouTube (ADR-020). */
@DisabledOnOs(OS.WINDOWS) // executables made with POSIX permissions
class JsRuntimeTest {

  @TempDir Path dir;

  private Path exe(String relative) throws Exception {
    Path p = dir.resolve(relative);
    Files.createDirectories(p.getParent());
    Files.writeString(p, "#!/bin/sh\n");
    Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwxr-xr-x"));
    return p;
  }

  private static Function<Path, Optional<String>> versions(Map<Path, String> byPath) {
    return p -> Optional.ofNullable(byPath.get(p));
  }

  @Test
  void theShippedDenoComesFirst() throws Exception {
    Path shipped = exe("app/yt-dlp/deno");
    Path onPath = exe("bin/deno");
    Path node = exe("bin/node");
    var found =
        JsRuntime.find(
            dir.resolve("app"),
            dir.resolve("bin").toString(),
            dir.resolve("home"),
            versions(
                Map.of(
                    shipped, "deno 2.9.9 (stable, release, x86_64-unknown-linux-gnu)",
                    onPath, "deno 2.0.0",
                    node, "v24.1.0")));
    assertThat(found).contains(new JsRuntime("deno", shipped, "2.9.9"));
    assertThat(found.get().argument()).isEqualTo("deno:" + shipped);
    assertThat(found.get().label()).isEqualTo("Deno 2.9.9");
  }

  @Test
  void withoutDenoItUsesTheNewestNvmNodeThatIsRecentEnough() throws Exception {
    Path old = exe("home/.nvm/versions/node/v20.11.0/bin/node");
    Path v24 = exe("home/.nvm/versions/node/v24.22.0/bin/node");
    Path v9 = exe("home/.nvm/versions/node/v9.0.0/bin/node");
    var found =
        JsRuntime.find(
            null,
            "",
            dir.resolve("home"),
            versions(Map.of(old, "v20.11.0", v24, "v24.22.0\n", v9, "v9.0.0")));
    assertThat(found).contains(new JsRuntime("node", v24, "24.22.0"));
    assertThat(found.get().label()).isEqualTo("Node 24.22.0");
  }

  @Test
  void anOldNodeOrABrokenBinaryIsNotUsed() throws Exception {
    Path node = exe("bin/node");
    Path deno = exe("bin/deno");
    var found =
        JsRuntime.find(
            null,
            dir.resolve("bin").toString(),
            dir.resolve("home"),
            versions(Map.of(node, "v20.11.0"))); // deno does not answer --version
    assertThat(found.filter(r -> r.path().startsWith(dir))).isEmpty();
    assertThat(JsRuntime.major("22.0.0")).isEqualTo(22);
  }
}
