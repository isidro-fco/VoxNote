-- VoxNote schema v2 (ADR-020): lessons imported from a link and translated transcripts.

-- The link a lesson was downloaded from; null for files and live recordings.
ALTER TABLE lesson ADD COLUMN source_url TEXT;
-- Language the transcript is translated to when the transcription ends (es), or null.
ALTER TABLE lesson ADD COLUMN translate_to TEXT;

-- New job kinds: DOWNLOAD (a link) and TRANSLATE (a transcript). SQLite cannot change a CHECK
-- constraint, so the job table is rebuilt; nothing references it.
CREATE TABLE job_v2 (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER REFERENCES lesson(id) ON DELETE CASCADE,
  kind TEXT NOT NULL CHECK (kind IN
    ('DOWNLOAD', 'PREPARE_AUDIO', 'TRANSCRIBE', 'SUMMARIZE', 'QUIZ', 'TRANSLATE')),
  status TEXT NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'FAILED', 'CANCELED')),
  progress REAL NOT NULL DEFAULT 0,
  error TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
INSERT INTO job_v2 (id, lesson_id, kind, status, progress, error, created_at, updated_at)
  SELECT id, lesson_id, kind, status, progress, error, created_at, updated_at FROM job;
DROP TABLE job;
ALTER TABLE job_v2 RENAME TO job;
CREATE INDEX job_status ON job(status);

-- One translated text per segment; valid output of contracts/llm/translate.schema.json.
CREATE TABLE segment_translation (
  segment_id INTEGER PRIMARY KEY REFERENCES segment(id) ON DELETE CASCADE,
  lesson_id INTEGER NOT NULL REFERENCES lesson(id) ON DELETE CASCADE,
  text TEXT NOT NULL
);
CREATE INDEX segment_translation_lesson ON segment_translation(lesson_id);

-- A corrected paragraph loses its old translation; "Traducir lo que falta" redoes only it.
CREATE TRIGGER segment_translation_stale AFTER UPDATE OF text ON segment BEGIN
  DELETE FROM segment_translation WHERE segment_id = new.id;
END;

-- How a lesson's translation was made, so it can be redone when the prompt improves.
CREATE TABLE translation (
  lesson_id INTEGER PRIMARY KEY REFERENCES lesson(id) ON DELETE CASCADE,
  language TEXT NOT NULL,              -- target language (es)
  source_language TEXT,                -- language of the transcript, when known
  model_id TEXT NOT NULL,
  prompt_version TEXT NOT NULL,
  created_at TEXT NOT NULL
);
