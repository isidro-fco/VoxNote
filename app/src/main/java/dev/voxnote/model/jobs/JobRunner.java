package dev.voxnote.model.jobs;

import dev.voxnote.model.domain.Job;

/** Does the work of one kind of job. */
@FunctionalInterface
public interface JobRunner {

  /**
   * Runs {@code job} on the queue's worker thread. Return normally when done; throw {@link
   * java.util.concurrent.CancellationException} when stopped by a cancel; any other exception fails
   * the job with its message.
   */
  void run(Job job, JobContext context) throws Exception;
}
