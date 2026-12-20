package dev.voxnote.model.service;

import dev.voxnote.model.domain.ModelInfo;
import dev.voxnote.model.domain.PrecisionTier;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.SettingRepository;
import java.util.ArrayList;
import java.util.List;

/** First launch (ROADMAP §9.1): whether to show it, the recommended models, and finishing it. */
public final class OnboardingService {

  static final String DONE = "onboarding.done";

  private final SettingRepository settings;
  private final LessonRepository lessons;
  private final ModelService models;

  public OnboardingService(
      SettingRepository settings, LessonRepository lessons, ModelService models) {
    this.settings = settings;
    this.lessons = lessons;
    this.models = models;
  }

  /** Only on a fresh install: never finished and no class yet. */
  public boolean needed() {
    return settings.get(DONE).isEmpty() && lessons.findRecent(1).isEmpty();
  }

  public void finish() {
    settings.put(DONE, "1");
  }

  /** Balanceada plus the study model (§9.1): what is still missing, with sizes and licenses. */
  public List<ModelInfo> recommended() {
    List<ModelInfo> plan = new ArrayList<>(models.downloadPlan(PrecisionTier.BALANCED));
    models.llmModel().filter(m -> !models.llmInstalled()).ifPresent(plan::add);
    return plan;
  }

  /** Downloads the recommended models (resumes them if they were started). */
  public void downloadRecommended() {
    models.selectTier(PrecisionTier.BALANCED);
    models.download(PrecisionTier.BALANCED);
    if (!models.llmInstalled() && models.llmModel().isPresent()) {
      models.downloadLlm();
    }
  }

  /** "1.2 GB". */
  public static String size(long bytes) {
    if (bytes >= 1_000_000_000L) {
      return String.format(java.util.Locale.ROOT, "%.1f GB", bytes / 1e9);
    }
    return Math.max(1, Math.round(bytes / 1e6)) + " MB";
  }
}
