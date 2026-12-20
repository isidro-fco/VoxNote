-- VoxNote schema v1 (ROADMAP §6.2). Applied once, in order, by the migration runner.
-- Times are milliseconds; dates are ISO-8601 text in UTC.

CREATE TABLE subject (
  id INTEGER PRIMARY KEY,
  name TEXT NOT NULL UNIQUE,
  color TEXT NOT NULL,                 -- hex, from the subject palette
  created_at TEXT NOT NULL
);

CREATE TABLE lesson (
  id INTEGER PRIMARY KEY,
  subject_id INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE,
  title TEXT NOT NULL,                 -- "Clase 12 · Normalización"
  source_path TEXT,                    -- original file (may no longer exist)
  audio_path TEXT NOT NULL,            -- playback copy .m4a (AAC 64 kbps mono)
  peaks_path TEXT,                     -- precomputed waveform peaks (.bin)
  duration_ms INTEGER NOT NULL,
  language TEXT,                       -- es, en… or null when detected
  detected_language TEXT,
  model_id TEXT,                       -- model used for the transcription
  device TEXT CHECK (device IN ('VULKAN', 'NPU', 'CPU')),
  status TEXT NOT NULL CHECK (status IN
    ('QUEUED', 'PREPARING', 'TRANSCRIBING', 'SUMMARIZING', 'READY', 'FAILED', 'CANCELED')),
  last_position_ms INTEGER DEFAULT 0,  -- "Ibas en 12:30"
  recorded_at TEXT,
  created_at TEXT NOT NULL
);
CREATE INDEX lesson_subject ON lesson(subject_id);

CREATE TABLE segment (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER NOT NULL REFERENCES lesson(id) ON DELETE CASCADE,
  idx INTEGER NOT NULL,
  start_ms INTEGER NOT NULL,
  end_ms INTEGER NOT NULL,
  text TEXT NOT NULL,
  edited INTEGER NOT NULL DEFAULT 0,   -- 1 when the user corrected the text
  UNIQUE (lesson_id, idx)
);

CREATE TABLE bookmark (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER NOT NULL REFERENCES lesson(id) ON DELETE CASCADE,
  segment_id INTEGER REFERENCES segment(id) ON DELETE SET NULL,
  at_ms INTEGER NOT NULL,
  tag TEXT NOT NULL DEFAULT 'MARK' CHECK (tag IN ('MARK', 'EXAM')),
  created_at TEXT NOT NULL
);
CREATE INDEX bookmark_lesson ON bookmark(lesson_id);

CREATE TABLE note (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER NOT NULL REFERENCES lesson(id) ON DELETE CASCADE,
  at_ms INTEGER NOT NULL,
  text TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
CREATE INDEX note_lesson ON note(lesson_id);

CREATE TABLE summary (
  lesson_id INTEGER PRIMARY KEY REFERENCES lesson(id) ON DELETE CASCADE,
  json TEXT NOT NULL,                  -- valid against contracts/llm/summary.schema.json
  model_id TEXT NOT NULL,
  prompt_version TEXT NOT NULL,
  created_at TEXT NOT NULL
);

CREATE TABLE quiz_item (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER NOT NULL REFERENCES lesson(id) ON DELETE CASCADE,
  question TEXT NOT NULL,
  answer TEXT NOT NULL,
  at_ms INTEGER NOT NULL,
  times_known INTEGER NOT NULL DEFAULT 0,
  times_again INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX quiz_item_lesson ON quiz_item(lesson_id);

CREATE TABLE job (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER REFERENCES lesson(id) ON DELETE CASCADE,
  kind TEXT NOT NULL CHECK (kind IN ('PREPARE_AUDIO', 'TRANSCRIBE', 'SUMMARIZE', 'QUIZ')),
  status TEXT NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'FAILED', 'CANCELED')),
  progress REAL NOT NULL DEFAULT 0,
  error TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
CREATE INDEX job_status ON job(status);

CREATE TABLE setting (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE schema_version (version INTEGER NOT NULL);

-- Full-text search, accent-insensitive ("normalizacion" finds "normalización").
CREATE VIRTUAL TABLE segment_fts USING fts5(
  text, content='segment', content_rowid='id', tokenize='unicode61 remove_diacritics 2'
);
CREATE VIRTUAL TABLE note_fts USING fts5(
  text, content='note', content_rowid='id', tokenize='unicode61 remove_diacritics 2'
);

-- Keep the external-content FTS tables in sync.
CREATE TRIGGER segment_ai AFTER INSERT ON segment BEGIN
  INSERT INTO segment_fts(rowid, text) VALUES (new.id, new.text);
END;
CREATE TRIGGER segment_ad AFTER DELETE ON segment BEGIN
  INSERT INTO segment_fts(segment_fts, rowid, text) VALUES ('delete', old.id, old.text);
END;
CREATE TRIGGER segment_au AFTER UPDATE OF text ON segment BEGIN
  INSERT INTO segment_fts(segment_fts, rowid, text) VALUES ('delete', old.id, old.text);
  INSERT INTO segment_fts(rowid, text) VALUES (new.id, new.text);
END;

CREATE TRIGGER note_ai AFTER INSERT ON note BEGIN
  INSERT INTO note_fts(rowid, text) VALUES (new.id, new.text);
END;
CREATE TRIGGER note_ad AFTER DELETE ON note BEGIN
  INSERT INTO note_fts(note_fts, rowid, text) VALUES ('delete', old.id, old.text);
END;
CREATE TRIGGER note_au AFTER UPDATE OF text ON note BEGIN
  INSERT INTO note_fts(note_fts, rowid, text) VALUES ('delete', old.id, old.text);
  INSERT INTO note_fts(rowid, text) VALUES (new.id, new.text);
END;

INSERT INTO schema_version (version) VALUES (1);
