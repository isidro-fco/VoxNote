package dev.voxnote.model;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.ToLongFunction;

/** Checks free disk space before writing big files (ROADMAP §10.5: "sin espacio en disco"). */
public final class DiskSpace {

  /** Always left free for the system and the database. */
  public static final long MARGIN = 200_000_000L;

  private static volatile ToLongFunction<Path> usable = DiskSpace::usableOf;

  private DiskSpace() {}

  /**
   * Throws with a message for the user when {@code dir}'s disk cannot take {@code bytes} more and
   * keep the margin.
   */
  public static void require(Path dir, long bytes, String what) throws NotEnoughSpaceException {
    long free = usable.applyAsLong(dir);
    if (free >= 0 && free - bytes < MARGIN) {
      throw new NotEnoughSpaceException(
          "No hay espacio suficiente en el disco para "
              + what
              + ": hacen falta "
              + human(bytes + MARGIN - free)
              + " más. Libera espacio y vuelve a intentarlo.");
    }
  }

  /** "1.2 GB", "350 MB". */
  public static String human(long bytes) {
    if (bytes >= 1_000_000_000L) {
      return String.format(Locale.ROOT, "%.1f GB", bytes / 1e9);
    }
    return Math.max(1, Math.round(bytes / 1e6)) + " MB";
  }

  /** For tests: pretend the disk has this many free bytes (negative: unknown). */
  public static void simulate(ToLongFunction<Path> freeBytes) {
    usable = freeBytes == null ? DiskSpace::usableOf : freeBytes;
  }

  private static long usableOf(Path dir) {
    try {
      Path existing = dir.toAbsolutePath();
      while (existing != null && !Files.exists(existing)) {
        existing = existing.getParent();
      }
      return existing == null ? -1 : Files.getFileStore(existing).getUsableSpace();
    } catch (IOException e) {
      return -1; // unknown: let the write itself fail if it must
    }
  }

  /** Not enough free space; the message is for the user. */
  public static final class NotEnoughSpaceException extends IOException {
    private static final long serialVersionUID = 1L;

    public NotEnoughSpaceException(String message) {
      super(message);
    }
  }
}
