package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Peaks;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.media.FakeAudioPlayer;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.state.FxDispatcher;
import dev.voxnote.model.state.LessonDetails;
import dev.voxnote.model.state.LessonState;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Playback, the active paragraph and "Ibas en…" (ROADMAP §9.5). */
class PlaybackServiceTest {

  private Database db;
  private LessonRepository lessons;
  private FakeAudioPlayer player;
  private LessonState state;
  private PlaybackService playback;
  private long lesson;

  @BeforeEach
  void open() {
    db = Database.inMemory(Clock.systemUTC());
    long subject = new SqliteSubjectRepository(db).create("Física", "#F59E0B").id();
    lessons = new SqliteLessonRepository(db);
    lesson = lessons.create(new NewLesson(subject, "Tiro", "/a.mp3", "es")).id();
    player = new FakeAudioPlayer();
    state = new LessonState(FxDispatcher.direct());
    state.open(
        new LessonDetails(
            lesson,
            "Tiro",
            subject,
            "Física",
            "#F59E0B",
            "",
            LessonStatus.READY,
            60_000,
            0,
            Peaks.EMPTY,
            List.of(
                new Segment(11, lesson, 0, 0, 9_000, "Uno.", false),
                new Segment(12, lesson, 1, 9_000, 20_000, "Dos.", false),
                new Segment(13, lesson, 2, 20_000, 60_000, "Tres.", false)),
            List.of(),
            List.of()));
    playback = new PlaybackService(player, lessons, state, null);
    playback.load(lesson, Path.of("/a.m4a"), 60_000, 12_000);
  }

  @AfterEach
  void close() {
    playback.close();
    db.close();
  }

  @Test
  void loadingStartsPausedAtTheLastPosition() {
    assertThat(player.opened).isEqualTo(Path.of("/a.m4a"));
    assertThat(player.position).isEqualTo(12_000);
    assertThat(state.activeSegmentIdProperty().get()).isEqualTo(12);
    assertThat(state.playingProperty().get()).isFalse();
  }

  @Test
  void theActiveParagraphFollowsPlayback() {
    playback.play();
    player.advance(8_000);
    playback.tick();
    assertThat(state.getPositionMs()).isEqualTo(20_000);
    assertThat(state.activeSegmentIdProperty().get()).isEqualTo(13);
  }

  @Test
  void jumpsAreClampedToTheAudio() {
    playback.back10();
    assertThat(player.position).isEqualTo(2_000);
    playback.back10();
    assertThat(player.position).isZero();
    assertThat(state.activeSegmentIdProperty().get()).isEqualTo(11);
    playback.seek(90_000);
    assertThat(player.position).isEqualTo(60_000);
    playback.forward10();
    assertThat(player.position).isEqualTo(60_000);
  }

  @Test
  void speedStepsThroughTheOfferedRates() {
    playback.faster();
    playback.faster();
    assertThat(player.rate).isEqualTo(1.5);
    for (int i = 0; i < 10; i++) {
      playback.faster();
    }
    assertThat(state.rateProperty().get()).isEqualTo(2.0);
    for (int i = 0; i < 10; i++) {
      playback.slower();
    }
    assertThat(player.rate).isEqualTo(0.75);
  }

  @Test
  void thePositionIsSavedEveryFiveSecondsOnPauseAndOnLeave() {
    playback.play();
    for (int i = 0; i < 24; i++) { // 4.8 s
      player.advance(200);
      playback.tick();
    }
    assertThat(lastPosition()).isZero();
    player.advance(200);
    playback.tick();
    assertThat(lastPosition()).isEqualTo(17_000);

    player.advance(1_000);
    playback.pause();
    assertThat(lastPosition()).isEqualTo(18_000);

    playback.play();
    player.advance(2_000);
    playback.unload();
    assertThat(lastPosition()).isEqualTo(20_000);
    assertThat(player.closes).isEqualTo(1);
    assertThat(playback.isLoaded()).isFalse();
  }

  @Test
  void anErrorStopsPlaybackAndIsShown() {
    playback.play();
    player.listener.onError("No se pudo reproducir el audio de la clase.");
    assertThat(playback.isPlaying()).isFalse();
    assertThat(state.playerErrorProperty().get()).contains("No se pudo");
  }

  private long lastPosition() {
    return lessons.findById(lesson).orElseThrow().lastPositionMs();
  }
}
