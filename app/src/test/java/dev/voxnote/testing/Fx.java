package dev.voxnote.testing;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javafx.application.Platform;

/** Starts the JavaFX toolkit once (headless in CI) and runs code on the FX thread. */
public final class Fx {

  private static boolean started;

  private Fx() {}

  public static synchronized void start() throws InterruptedException {
    if (started) {
      return;
    }
    CountDownLatch latch = new CountDownLatch(1);
    try {
      Platform.startup(latch::countDown);
    } catch (IllegalStateException e) {
      if (!String.valueOf(e.getMessage()).contains("already initialized")) {
        throw e;
      }
      latch.countDown();
    }
    if (!latch.await(10, TimeUnit.SECONDS)) {
      throw new IllegalStateException("JavaFX toolkit did not start");
    }
    Platform.setImplicitExit(false);
    started = true;
  }

  /** Runs {@code action} on the FX thread and returns its result, rethrowing failures. */
  public static <T> T call(Supplier<T> action) throws Exception {
    CompletableFuture<T> future = new CompletableFuture<>();
    Platform.runLater(() -> {
      try {
        future.complete(action.get());
      } catch (Throwable t) {
        future.completeExceptionally(t);
      }
    });
    try {
      return future.get(20, TimeUnit.SECONDS);
    } catch (java.util.concurrent.ExecutionException e) {
      if (e.getCause() instanceof Exception ex) {
        throw ex;
      }
      throw e;
    }
  }

  public static void run(Runnable action) throws Exception {
    call(() -> {
      action.run();
      return null;
    });
  }
}
