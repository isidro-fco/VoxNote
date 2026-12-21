-- VoxNote schema v3: search also finds translated paragraphs (v1.2).
-- Same accent-insensitive tokenizer as segment_fts; rowid is the segment id.
CREATE VIRTUAL TABLE segment_translation_fts USING fts5(
  text, content='segment_translation', content_rowid='segment_id',
  tokenize='unicode61 remove_diacritics 2'
);

-- Keep it in sync. The upsert's DO UPDATE fires the update trigger, and the deletes made by
-- ON DELETE CASCADE and by segment_translation_stale fire the delete trigger.
CREATE TRIGGER segment_translation_ai AFTER INSERT ON segment_translation BEGIN
  INSERT INTO segment_translation_fts(rowid, text) VALUES (new.segment_id, new.text);
END;
CREATE TRIGGER segment_translation_ad AFTER DELETE ON segment_translation BEGIN
  INSERT INTO segment_translation_fts(segment_translation_fts, rowid, text)
    VALUES ('delete', old.segment_id, old.text);
END;
CREATE TRIGGER segment_translation_au AFTER UPDATE OF text ON segment_translation BEGIN
  INSERT INTO segment_translation_fts(segment_translation_fts, rowid, text)
    VALUES ('delete', old.segment_id, old.text);
  INSERT INTO segment_translation_fts(rowid, text) VALUES (new.segment_id, new.text);
END;

-- Index the translations saved with schema v2.
INSERT INTO segment_translation_fts(segment_translation_fts) VALUES ('rebuild');
