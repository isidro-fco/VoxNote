package dev.voxnote.model.repository;

import dev.voxnote.model.domain.Job;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.JobStatus;
import java.util.List;
import java.util.Optional;

/** Persistence of background jobs. */
public interface JobRepository {
  Job create(long lessonId, JobKind kind);

  Optional<Job> findById(long id);

  /** Jobs QUEUED or RUNNING, oldest first: the queue to resume after a restart. */
  List<Job> findUnfinished();

  List<Job> findByLesson(long lessonId);

  void updateStatus(long id, JobStatus status, String error);

  void updateProgress(long id, double progress);
}
