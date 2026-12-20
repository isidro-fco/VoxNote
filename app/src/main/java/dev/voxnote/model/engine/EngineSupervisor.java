package dev.voxnote.model.engine;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Starts an engine on demand, checks it is alive and restarts it after a crash (ROADMAP §7.5).
 *
 * <ul>
 *   <li>Start: launch, send {@code hello}, wait for {@code ready} up to the hello timeout.
 *   <li>Liveness: while commands are in flight, a {@code ping} goes out every ping interval; an
 *       engine that does not answer within that interval is killed (a hung engine counts as a
 *       crash).
 *   <li>Crash: pending commands fail with {@link EngineException.Code#CRASHED}; the next request
 *       starts a fresh process.
 * </ul>
 */
public final class EngineSupervisor implements AutoCloseable {

  private static final Logger LOG = LoggerFactory.getLogger(EngineSupervisor.class);

  /** Engine state, for the UI. */
  public enum Status {
    STOPPED,
    STARTING,
    READY,
    CRASHED
  }

  private final String name;
  private final EngineProcess.Launcher launcher;
  private final Duration helloTimeout;
  private final Duration pingInterval;
  private final Consumer<Status> statusListener;

  private EngineClient client;
  private EngineEvent ready;
  private Thread pinger;
  private volatile Status status = Status.STOPPED;
  private int restarts;

  public EngineSupervisor(
      String name,
      EngineProcess.Launcher launcher,
      Duration helloTimeout,
      Duration pingInterval,
      Consumer<Status> statusListener) {
    this.name = name;
    this.launcher = launcher;
    this.helloTimeout = helloTimeout;
    this.pingInterval = pingInterval;
    this.statusListener = statusListener;
  }

  /** With the ROADMAP defaults: 10 s for hello, a ping every 15 s. */
  public static EngineSupervisor withDefaults(
      String name, EngineProcess.Launcher launcher, Consumer<Status> statusListener) {
    return new EngineSupervisor(
        name, launcher, Duration.ofSeconds(10), Duration.ofSeconds(15), statusListener);
  }

  /** The running client, starting the engine if needed. */
  public synchronized EngineClient client() {
    if (client != null && client.isAlive()) {
      return client;
    }
    if (client != null) {
      restarts++;
      LOG.warn("{} is not running; restarting (restart #{})", name, restarts);
    }
    setStatus(Status.STARTING);
    EngineProcess process;
    try {
      process = launcher.start();
    } catch (IOException e) {
      setStatus(Status.CRASHED);
      throw new EngineException(
          EngineException.Code.CRASHED,
          "No se pudo iniciar " + name + ": " + e.getMessage(),
          true,
          e);
    }
    EngineClient fresh = new EngineClient(process, name);
    try {
      ready =
          fresh
              .send(EngineClient.command("hello"))
              .get(helloTimeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      fresh.close();
      setStatus(Status.CRASHED);
      throw new EngineException(
          EngineException.Code.TIMEOUT, name + " no respondió al iniciar", true, e);
    } catch (ExecutionException e) {
      fresh.close();
      setStatus(Status.CRASHED);
      throw unwrap(e);
    } catch (InterruptedException e) {
      fresh.close();
      Thread.currentThread().interrupt();
      throw new EngineException(EngineException.Code.CANCELED, "Interrumpido", true, e);
    }
    client = fresh;
    fresh
        .exited()
        .thenRun(() -> {
          if (status != Status.STOPPED) {
            LOG.warn("{} exited unexpectedly", name);
            setStatus(Status.CRASHED);
          }
        });
    startPinger(fresh);
    setStatus(Status.READY);
    return fresh;
  }

  /** Sends a command, starting the engine if needed. */
  public CompletableFuture<EngineEvent> send(ObjectNode command, Consumer<EngineEvent> listener) {
    return client().send(command, listener);
  }

  /** The {@code ready} event of the running engine (version, backends, devices), or null. */
  public synchronized EngineEvent readyEvent() {
    return ready;
  }

  public Status status() {
    return status;
  }

  /** Times the engine was restarted after dying. */
  public synchronized int restarts() {
    return restarts;
  }

  /** Stops the engine; a later request starts it again. */
  public synchronized void stop() {
    if (client != null) {
      setStatus(Status.STOPPED);
      client.close();
      client = null;
    }
    if (pinger != null) {
      pinger.interrupt();
      pinger = null;
    }
  }

  @Override
  public void close() {
    stop();
  }

  private void startPinger(EngineClient watched) {
    if (pinger != null) {
      pinger.interrupt();
    }
    pinger =
        Thread.ofVirtual()
            .name(name + "-ping")
            .start(() -> {
              while (!Thread.currentThread().isInterrupted() && watched.isAlive()) {
                try {
                  Thread.sleep(pingInterval);
                  if (watched.inFlight() == 0) {
                    continue; // only while there is work
                  }
                  watched
                      .send(EngineClient.command("ping"))
                      .get(pingInterval.toMillis(), TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                  return;
                } catch (TimeoutException e) {
                  LOG.warn("{} did not answer ping; killing it", name);
                  watched.close();
                  return;
                } catch (ExecutionException e) {
                  return; // engine gone; exited() handles it
                }
              }
            });
  }

  private void setStatus(Status s) {
    status = s;
    try {
      statusListener.accept(s);
    } catch (RuntimeException e) {
      LOG.warn("status listener failed", e);
    }
  }

  static EngineException unwrap(ExecutionException e) {
    return e.getCause() instanceof EngineException ee
        ? ee
        : new EngineException(EngineException.Code.INTERNAL, String.valueOf(e.getCause()), true, e);
  }
}
