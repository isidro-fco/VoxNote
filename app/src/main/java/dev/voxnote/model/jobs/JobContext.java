package dev.voxnote.model.jobs;

/** What a running job can see and report. */
public interface JobContext {

  /** True once the job was asked to stop. */
  boolean isCancelled();

  /**
   * True when the stop comes from the app closing, not from the user: the job goes back to the
   * queue and runs again from the start on the next launch.
   */
  boolean isShuttingDown();

  /** Reports progress in [0, 1]; stored and passed to listeners. */
  void progress(double ratio);

  /**
   * Runs {@code action} when the job is cancelled (right away if it already is), so a runner can
   * stop an engine or a process it is waiting on.
   */
  void onCancel(Runnable action);
}
