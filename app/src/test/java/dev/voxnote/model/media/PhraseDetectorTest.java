package dev.voxnote.model.media;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The Java VAD that cuts live audio into phrases of 2–15 s (ROADMAP §9.4). */
class PhraseDetectorTest {

  record Phrase(long startMs, long lengthMs, boolean complete) {}

  private static final int RATE = PcmSource.SAMPLE_RATE;

  /** Builds audio: alternating silence and "speech" (a tone well above the background noise). */
  private static final class Audio {
    private final List<Short> samples = new ArrayList<>();
    private final Random random = new Random(3);

    Audio silence(double seconds) {
      for (int i = 0; i < seconds * RATE; i++) {
        samples.add((short) (random.nextGaussian() * 20)); // about -64 dBFS
      }
      return this;
    }

    Audio speech(double seconds) {
      for (int i = 0; i < seconds * RATE; i++) {
        double syllables = 0.6 + 0.4 * Math.abs(Math.sin(2 * Math.PI * 3 * i / RATE));
        samples.add(
            (short)
                (Math.sin(2 * Math.PI * 220 * i / RATE) * 6000 * syllables
                    + random.nextGaussian() * 20));
      }
      return this;
    }

    List<Phrase> run(int partialEveryMs, boolean flush) {
      return run(partialEveryMs, flush, 0);
    }

    List<Phrase> run(int partialEveryMs, boolean flush, int maxPhraseMs) {
      List<Phrase> out = new ArrayList<>();
      PhraseDetector d =
          new PhraseDetector(
              (start, s, complete) -> out.add(new Phrase(start, s.length * 1000L / RATE, complete)),
              partialEveryMs);
      if (maxPhraseMs > 0) {
        d.setLimits(maxPhraseMs, partialEveryMs);
      }
      short[] chunk = new short[1600]; // fed in 100 ms pieces, like the capture loop
      int n = 0;
      for (short s : samples) {
        chunk[n++] = s;
        if (n == chunk.length) {
          d.feed(chunk, n);
          n = 0;
        }
      }
      d.feed(chunk, n);
      if (flush) {
        d.flush();
      }
      return out;
    }
  }

  @Test
  void aSentenceBetweenPausesIsOnePhraseWithItsStart() {
    List<Phrase> p = new Audio().silence(2).speech(4).silence(1.5).run(0, false);
    assertThat(p).hasSize(1);
    Phrase only = p.getFirst();
    assertThat(only.complete()).isTrue();
    assertThat(only.startMs()).isBetween(1650L, 2000L); // 300 ms of pre-roll before the voice
    assertThat(only.lengthMs()).isBetween(4000L, 4800L); // trailing silence trimmed
  }

  @Test
  void longSpeechIsCutAtFifteenSecondsAndContinues() {
    List<Phrase> p = new Audio().silence(1).speech(22).silence(1.5).run(0, false);
    assertThat(p).hasSize(2);
    assertThat(p.get(0).lengthMs()).isEqualTo(15_000);
    assertThat(p.get(1).startMs()).isBetween(15_500L, 16_100L);
    assertThat(p.get(1).lengthMs()).isBetween(6_000L, 7_500L);
  }

  @Test
  void aSlowerEngineGetsShorterPhrasesCutAtShortPauses() {
    // Limit 8 s: past 4.8 s a 300 ms pause is enough to close the phrase.
    List<Phrase> p =
        new Audio().silence(1).speech(5.5).silence(0.3).speech(4).silence(1.5).run(0, false, 8000);
    assertThat(p).hasSize(2);
    assertThat(p.get(0).lengthMs()).isBetween(5_500L, 6_300L);
    // Without pauses the limit cuts it; never under 6 s whatever is asked.
    List<Phrase> q = new Audio().silence(1).speech(14).silence(1.5).run(0, false, 3000);
    assertThat(q.get(0).lengthMs()).isEqualTo(6_000);
  }

  @Test
  void shortPhrasesJoinTheNextOneAndClicksAreIgnored() {
    List<Phrase> merged =
        new Audio().silence(1).speech(1).silence(0.7).speech(1.5).silence(1.5).run(0, false);
    assertThat(merged).singleElement().satisfies(x -> assertThat(x.lengthMs()).isGreaterThan(3000));

    assertThat(new Audio().silence(1).speech(0.15).silence(3).run(0, false)).isEmpty();
    assertThat(new Audio().silence(5).run(0, true)).isEmpty();
  }

  @Test
  void partialsArriveWhileALongPhraseIsSpoken() {
    List<Phrase> p = new Audio().silence(1).speech(10).silence(1.5).run(3000, false);
    assertThat(p.stream().filter(x -> !x.complete())).hasSize(3); // at about 3, 6 and 9 s
    assertThat(p.getLast().complete()).isTrue();
    assertThat(p.stream().filter(x -> !x.complete()).map(Phrase::lengthMs))
        .isSorted()
        .allSatisfy(len -> assertThat(len).isLessThan(p.getLast().lengthMs() + 1));
  }

  @Test
  void flushSendsThePhraseInProgressAndTheMeterFollowsTheLevel() {
    List<Phrase> p = new Audio().silence(1).speech(3).run(0, true);
    assertThat(p).singleElement().satisfies(x -> assertThat(x.complete()).isTrue());

    short[] loud = new short[480];
    java.util.Arrays.fill(loud, (short) 16000);
    assertThat(PhraseDetector.levelDb(loud))
        .isCloseTo(-6.23, org.assertj.core.data.Offset.offset(0.01));
    assertThat(PhraseDetector.levelDb(new short[480])).isEqualTo(-90);
  }
}
