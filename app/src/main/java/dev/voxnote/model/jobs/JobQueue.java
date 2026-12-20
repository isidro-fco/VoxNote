package dev.voxnote.model.jobs;

import dev.voxnote.model.domain.Job;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.JobStatus;
import dev.voxnote.model.repository.JobRepository;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs background jobs one at a time, in order (ROADMAP §9.2, §11.2): one heavy job at a time keeps
 * Whisper and the LLM from ever sharing the GPU. The job table is the source of truth, so work
 * survives a restart: {@link #start()} puts every unfinished job back in the queue.
 */
public final class JobQueue implements AutoCloseable {

  private static final Logger LOG = LoggerFactory.getLogger(JobQueue.class);
  private static final long STOP = -1;

  /** Notified on the worker thread when a job changes. */
  @FunctionalInterface
  public interface Listener {
    void onJobChanged(Job job);
  }

  private final JobRepository jobs;
  private final Map<JobKind, JobRunner> runners = new EnumMap<>(JobKind.class);
  private final List<Listener> listeners = new CopyOnWriteArrayList<>();
  private final LinkedBlockingDeque<Long> queue = new LinkedBlockingDeque<>();
  private final Object lock = new Object();

  private volatile boolean shuttingDown;
  private Thread worker;
  private long runningId = 0;
  private Context runningContext;

  private final Object holdLock = new Object();
  private boolean held;

  public JobQueue(JobRepository jobs) {
    this.jobs = jobs;
  }

  /** Registers the runner for a kind of job. Call before {@link #start()}. */
  public JobQueue register(JobKind kind, JobRunner runner) {
    runners.put(kind, Objects.requireNonNull(runner));
    return this;
  }

  public void addListener(Listener listener) {
    listeners.add(listener);
  }

  /**
   * Starts the worker. Jobs left QUEUED or RUNNING by a previous run go back to the queue and start
   * from the beginning; runners must clear any partial output (ROADMAP §9.2).
   *
   * @return the jobs recovered
   */
  public List<Job> start() {
    List<Job> recovered = new ArrayList<>();
    for (Job job : jobs.findUnfinished()) {
      if (job.status() == JobStatus.RUNNING) {
        jobs.updateStatus(job.id(), JobStatus.QUEUED, null);
      }
      jobs.updateProgress(job.id(), 0);
      queue.add(job.id());
      recovered.add(job);
    }
    if (!recovered.isEmpty()) {
      LOG.info("Recovered {} unfinished job(s)", recovered.size());
    }
    worker = Thread.ofPlatform().name("voxnote-jobs").daemon().start(this::workLoop);
    return recovered;
  }

  /** Creates a job for {@code lessonId} and queues it. */
  public Job submit(long lessonId, JobKind kind) {
    if (!runners.containsKey(kind)) {
      throw new IllegalArgumentException("No runner for " + kind);
    }
    Job job = jobs.create(lessonId, kind);
    queue.add(job.id());
    notifyChanged(job);
    return job;
  }

  /**
   * Cancels a job: a queued one is marked CANCELED and skipped; a running one is asked to stop.
   *
   * @return false if the job was already finished
   */
  public boolean cancel(long jobId) {
    synchronized (lock) {
      if (jobId == runningId && runningContext != null) {
        runningContext.cancel();
        return true;
      }
    }
    Job job = jobs.findById(jobId).orElse(null);
    if (job == null || job.status().isFinished()) {
      return false;
    }
    queue.remove(jobId);
    jobs.updateStatus(jobId, JobStatus.CANCELED, null);
    jobs.findById(jobId).ifPresent(this::notifyChanged);
    return true;
  }

  /**
   * Cancels every unfinished job of a lesson.
   *
   * @return true if one was cancelled
   */
  public boolean cancelLesson(long lessonId) {
    boolean any = false;
    for (Job job : jobs.findByLesson(lessonId)) {
      if (!job.status().isFinished()) {
        any |= cancel(job.id());
      }
    }
    return any;
  }

  /** The job running now, if any. */
  public long runningJobId() {
    synchronized (lock) {
      return runningId;
    }
  }

  /** Jobs waiting, in order. */
  public List<Long> pending() {
    return List.copyOf(queue);
  }

  /**
   * Holds the queue: the running job finishes, but no other starts until {@link #release}. Live
   * recording has priority over the queue (ROADMAP §11.2).
   */
  public void hold() {
    synchronized (holdLock) {
      held = true;
    }
  }

  public void release() {
    synchronized (holdLock) {
      held = false;
      holdLock.notifyAll();
    }
  }

  public boolean isHeld() {
    synchronized (holdLock) {
      return held;
    }
  }

  private boolean waitWhileHeld() {
    synchronized (holdLock) {
      while (held && !shuttingDown) {
        try {
          holdLock.wait(500);
        } catch (InterruptedException e) {
          return false;
        }
      }
      return true;
    }
  }

  private void workLoop() {
    while (true) {
      long id;
      try {
        id = queue.take();
      } catch (InterruptedException e) {
        return;
      }
      if (id == STOP) {
        return;
      }
      if (!waitWhileHeld()) {
        return;
      }
      Job job = jobs.findById(id).orElse(null);
      if (job == null || job.status().isFinished()) {
        continue;
      }
      runOne(job);
    }
  }

  private void runOne(Job job) {
    Context context = new Context(job.id());
    synchronized (lock) {
      runningId = job.id();
      runningContext = context;
    }
    jobs.updateStatus(job.id(), JobStatus.RUNNING, null);
    Job running = jobs.findById(job.id()).orElseThrow();
    notifyChanged(running);
    JobStatus outcome;
    String error = null;
    try {
      runners.get(job.kind()).run(running, context);
      outcome = context.isCancelled() ? JobStatus.CANCELED : JobStatus.DONE;
    } catch (CancellationException e) {
      outcome = JobStatus.CANCELED;
    } catch (Exception | Error e) {
      if (context.isCancelled()) {
        outcome = JobStatus.CANCELED;
      } else {
        LOG.warn("Job {} ({}) failed", job.id(), job.kind(), e);
        outcome = JobStatus.FAILED;
        error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
      }
    } finally {
      synchronized (lock) {
        runningId = 0;
        runningContext = null;
      }
    }
    if (outcome == JobStatus.CANCELED && shuttingDown) {
      outcome = JobStatus.QUEUED; // resumes on the next start
    }
    if (outcome == JobStatus.DONE) {
      jobs.updateProgress(job.id(), 1.0);
    }
    jobs.updateStatus(job.id(), outcome, error);
    jobs.findById(job.id()).ifPresent(this::notifyChanged);
  }

  private void notifyChanged(Job job) {
    for (Listener l : listeners) {
      try {
        l.onJobChanged(job);
      } catch (RuntimeException e) {
        LOG.warn("Job listener failed", e);
      }
    }
  }

  /**
   * Stops the worker. The running job is stopped and, like the queued ones, stays QUEUED for the
   * next start.
   */
  @Override
  public void close() {
    shuttingDown = true;
    synchronized (lock) {
      if (runningContext != null) {
        runningContext.cancel();
      }
    }
    queue.addFirst(STOP);
    if (worker != null) {
      try {
        worker.join(TimeUnit.SECONDS.toMillis(10));
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
  }

  private final class Context implements JobContext {
    private final long jobId;
    private final List<Runnable> cancelActions = new ArrayList<>();
    private volatile boolean cancelled;
    private double lastReported = -1;

    Context(long jobId) {
      this.jobId = jobId;
    }

    @Override
    public boolean isCancelled() {
      return cancelled;
    }

    @Override
    public boolean isShuttingDown() {
      return shuttingDown;
    }

    @Override
    public void progress(double ratio) {
      double r = Math.max(0, Math.min(1, ratio));
      // Store at most every 1% to keep the database quiet.
      if (r - lastReported < 0.01 && r < 1) {
        return;
      }
      lastReported = r;
      jobs.updateProgress(jobId, r);
      jobs.findById(jobId).ifPresent(JobQueue.this::notifyChanged);
    }

    @Override
    public void onCancel(Runnable action) {
      boolean now;
      synchronized (this) {
        now = cancelled;
        if (!now) {
          cancelActions.add(action);
        }
      }
      if (now) {
        action.run();
      }
    }

    void cancel() {
      List<Runnable> actions;
      synchronized (this) {
        if (cancelled) {
          return;
        }
        cancelled = true;
        actions = List.copyOf(cancelActions);
      }
      actions.forEach(Runnable::run);
    }
  }
}
