package dev.voxnote.model.jobs;

/** What a running job can see and report. */
public interface JobContext {

  /** True once the job was asked to stop. */
  boolean isCancelled();

  /** Reports progress in [0, 1]; stored and passed to listeners. */
  void progress(double ratio);

  /**
   * Runs {@code action} when the job is cancelled (right away if it already is), so a runner can
   * stop an engine or a process it is waiting on.
   */
  void onCancel(Runnable action);
}
