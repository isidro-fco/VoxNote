package dev.voxnote.model.domain;

/** Kinds of background work (job.kind). */
public enum JobKind {
  DOWNLOAD,
  PREPARE_AUDIO,
  TRANSCRIBE,
  SUMMARIZE,
  QUIZ,
  TRANSLATE
}
