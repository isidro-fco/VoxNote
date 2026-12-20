package dev.voxnote.model.repository;

import dev.voxnote.model.domain.Translation;
import java.util.Map;
import java.util.Optional;

/** Translated transcripts: tables segment_translation and translation (ADR-020). */
public interface TranslationRepository {

  /** The translated text of each translated segment of a lesson, by segment id. */
  Map<Long, String> findTexts(long lessonId);

  /** Stores (or replaces) the translation of some segments in one transaction. */
  void saveTexts(long lessonId, Map<Long, String> textsBySegment);

  Optional<Translation> find(long lessonId);

  /** Records how the translation was made, once every segment is translated. */
  void saveInfo(Translation translation);

  /** Removes the lesson's translation, e.g. before translating it again. */
  void delete(long lessonId);
}
