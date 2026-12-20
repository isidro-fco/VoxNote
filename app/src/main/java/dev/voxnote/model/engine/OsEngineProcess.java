package dev.voxnote.model.engine;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** An engine running as an operating-system process (ADR-002). */
public final class OsEngineProcess implements EngineProcess {

  private static final Logger LOG = LoggerFactory.getLogger(OsEngineProcess.class);

  private final Process process;
  private final BufferedWriter stdin;
  private final BufferedReader stdout;

  private OsEngineProcess(Process process, String name) {
    this.process = process;
    this.stdin =
        new BufferedWriter(
            new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
    this.stdout =
        new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
    // stderr is only for logs.
    Thread.ofVirtual()
        .name(name + "-stderr")
        .start(() -> {
          try (BufferedReader err =
              new BufferedReader(
                  new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
            for (String line = err.readLine(); line != null; line = err.readLine()) {
              LOG.debug("[{}] {}", name, line);
            }
          } catch (IOException ignored) {
            // process ended
          }
        });
  }

  /** A launcher for the executable at {@code binary}. */
  public static Launcher launcher(Path binary) {
    return () -> {
      ProcessBuilder pb = new ProcessBuilder(List.of(binary.toString()));
      pb.directory(binary.getParent().toFile());
      Process p = pb.start();
      // Engines run below normal priority so the UI always responds (ROADMAP §11.2).
      lowerPriority(p);
      return new OsEngineProcess(p, binary.getFileName().toString());
    };
  }

  @Override
  public void send(String line) throws IOException {
    synchronized (stdin) {
      stdin.write(line);
      stdin.write('\n');
      stdin.flush();
    }
  }

  @Override
  public String readLine() throws IOException {
    return stdout.readLine();
  }

  @Override
  public boolean isAlive() {
    return process.isAlive();
  }

  @Override
  public void close() {
    try {
      stdin.close();
    } catch (IOException ignored) {
      // already closed
    }
    try {
      if (!process.waitFor(2, TimeUnit.SECONDS)) {
        process.destroyForcibly();
      }
    } catch (InterruptedException e) {
      process.destroyForcibly();
      Thread.currentThread().interrupt();
    }
  }

  private static void lowerPriority(Process p) {
    String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
    try {
      if (os.contains("win")) {
        // wmic is gone from recent Windows 11 builds.
        new ProcessBuilder(
                "powershell",
                "-NoProfile",
                "-Command",
                "(Get-Process -Id " + p.pid() + ").PriorityClass = 'BelowNormal'")
            .redirectErrorStream(true)
            .start();
      } else {
        new ProcessBuilder("renice", "-n", "10", "-p", Long.toString(p.pid()))
            .redirectErrorStream(true)
            .start();
      }
    } catch (IOException e) {
      LOG.debug("Could not lower engine priority", e);
    }
  }
}
