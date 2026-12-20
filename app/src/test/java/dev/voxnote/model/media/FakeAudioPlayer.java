package dev.voxnote.model.media;

import java.nio.file.Path;

/** An {@link AudioPlayer} whose clock moves only when the test says so. */
public final class FakeAudioPlayer implements AudioPlayer {

  public Path opened;
  public Listener listener;
  public boolean playing;
  public double rate = 1;
  public long position;
  public int closes;

  @Override
  public void open(Path file, Listener l) {
    opened = file;
    listener = l;
    position = 0;
  }

  @Override
  public void play() {
    playing = true;
  }

  @Override
  public void pause() {
    playing = false;
  }

  @Override
  public void seek(long ms) {
    position = ms;
  }

  @Override
  public void setRate(double r) {
    rate = r;
  }

  @Override
  public long positionMs() {
    return position;
  }

  @Override
  public void close() {
    closes++;
    opened = null;
  }

  /** Moves the clock as if it had played for {@code ms} at the current speed. */
  public void advance(long ms) {
    if (playing) {
      position += Math.round(ms * rate);
    }
  }
}
