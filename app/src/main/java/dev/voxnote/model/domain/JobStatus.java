package dev.voxnote.model.domain;

/** State of a background job (job.status). */
public enum JobStatus {
  QUEUED,
  RUNNING,
  DONE,
  FAILED,
  CANCELED;

  public boolean isFinished() {
    return this == DONE || this == FAILED || this == CANCELED;
  }
}
