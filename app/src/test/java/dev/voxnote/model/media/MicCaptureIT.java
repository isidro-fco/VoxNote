package dev.voxnote.model.media;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Records 3 s from the real default microphone (ROADMAP Fase 8: "pruebas en el Ubuntu de Issi").
 * Run with {@code ./gradlew :app:test --tests '*MicCaptureIT' -Dvoxnote.it.mic=true}.
 */
@EnabledIfSystemProperty(named = "voxnote.it.mic", matches = "true")
class MicCaptureIT {

  @Test
  void theDefaultMicrophoneDeliversAudioInRealTime() throws Exception {
    short[] buffer = new short[1600]; // 100 ms
    long samples = 0;
    double sumSquares = 0;
    int peak = 0;
    long start = System.nanoTime();
    try (MicCapture mic = MicCapture.open()) {
      System.out.println("Micrófono: " + mic.name());
      while (samples < 16_000L * 3) {
        int n = mic.read(buffer);
        assertThat(n).isGreaterThanOrEqualTo(0);
        for (int i = 0; i < n; i++) {
          sumSquares += (double) buffer[i] * buffer[i];
          peak = Math.max(peak, Math.abs(buffer[i]));
        }
        samples += n;
      }
    }
    double seconds = (System.nanoTime() - start) / 1e9;
    double rmsDb = 20 * Math.log10(Math.sqrt(sumSquares / samples) / 32768.0 + 1e-9);
    System.out.printf(
        "Grabados %d muestras en %.2f s · nivel medio %.1f dBFS · pico %d%n",
        samples, seconds, rmsDb, peak);
    // 3 s of audio must take about 3 s: not instantly (no fake line) and not much longer.
    assertThat(seconds).isBetween(2.5, 4.5);
  }
}
