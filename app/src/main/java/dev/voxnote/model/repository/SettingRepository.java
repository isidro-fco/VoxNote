package dev.voxnote.model.repository;

import java.util.Optional;

/** Key/value preferences (table {@code setting}). */
public interface SettingRepository {

  Optional<String> get(String key);

  void put(String key, String value);

  void remove(String key);
}
