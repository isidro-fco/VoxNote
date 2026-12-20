package dev.voxnote.view.control;

import dev.voxnote.model.domain.Peaks;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.LongConsumer;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.css.CssMetaData;
import javafx.css.SimpleStyleableObjectProperty;
import javafx.css.Styleable;
import javafx.css.StyleableObjectProperty;
import javafx.css.StyleableProperty;
import javafx.css.converter.PaintConverter;
import javafx.scene.AccessibleRole;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;

/**
 * The lesson's waveform (ROADMAP §10.6): a {@code Canvas} that draws the precomputed peaks, the
 * played part in tabby and the rest in sand. Click or drag to jump; ←/→ move 10 s when focused.
 * Narrow widths draw fewer, wider bars.
 */
public final class WaveformView extends Region {

  private static final long KEY_STEP_MS = 10_000;

  private final Canvas canvas = new Canvas();
  private final ObjectProperty<Peaks> peaks =
      new SimpleObjectProperty<>(this, "peaks", Peaks.EMPTY);
  private final LongProperty durationMs = new SimpleLongProperty(this, "durationMs", 0);
  private final LongProperty positionMs = new SimpleLongProperty(this, "positionMs", 0);
  private LongConsumer onSeek = ms -> {};

  /** While dragging the position follows the mouse, not the player. */
  private long dragMs = -1;

  private final StyleableObjectProperty<Paint> playedFill =
      new SimpleStyleableObjectProperty<>(PLAYED, this, "playedFill", Color.web("#C9773F"));
  private final StyleableObjectProperty<Paint> pendingFill =
      new SimpleStyleableObjectProperty<>(PENDING, this, "pendingFill", Color.web("#E9D5C0"));

  public WaveformView() {
    getStyleClass().add("waveform");
    getChildren().add(canvas);
    setFocusTraversable(true);
    setAccessibleRole(AccessibleRole.SLIDER);
    setAccessibleText("Onda de la clase: haz clic para saltar");
    setMinHeight(48);
    setPrefHeight(56);
    peaks.addListener(o -> draw());
    durationMs.addListener(o -> draw());
    positionMs.addListener(o -> draw());
    playedFill.addListener(o -> draw());
    pendingFill.addListener(o -> draw());
    setOnMousePressed(this::onDrag);
    setOnMouseDragged(this::onDrag);
    setOnMouseReleased(e -> {
      if (dragMs >= 0) {
        long ms = dragMs;
        dragMs = -1;
        onSeek.accept(ms);
      }
    });
    setOnKeyPressed(e -> {
      if (durationMs.get() <= 0) {
        return;
      }
      if (e.getCode() == KeyCode.LEFT || e.getCode() == KeyCode.RIGHT) {
        long step = e.getCode() == KeyCode.LEFT ? -KEY_STEP_MS : KEY_STEP_MS;
        onSeek.accept(clamp(positionMs.get() + step));
        e.consume();
      }
    });
  }

  /** Called with the chosen time when the user clicks, drags or uses the arrows. */
  public void setOnSeek(LongConsumer handler) {
    onSeek = handler == null ? ms -> {} : handler;
  }

  public ObjectProperty<Peaks> peaksProperty() {
    return peaks;
  }

  public LongProperty durationMsProperty() {
    return durationMs;
  }

  public LongProperty positionMsProperty() {
    return positionMs;
  }

  /** Time under an x coordinate. */
  public long timeAt(double x) {
    double w = getWidth() - snappedLeftInset() - snappedRightInset();
    if (w <= 0) {
      return 0;
    }
    double ratio = Math.max(0, Math.min(1, (x - snappedLeftInset()) / w));
    return Math.round(ratio * durationMs.get());
  }

  /** Bar width plus gap: wider on narrow windows (fewer bars, ROADMAP §10.8). */
  static double barStep(double width) {
    return width < 480 ? 6 : 4;
  }

  @Override
  protected void layoutChildren() {
    double x = snappedLeftInset();
    double y = snappedTopInset();
    double w = Math.max(0, getWidth() - x - snappedRightInset());
    double h = Math.max(0, getHeight() - y - snappedBottomInset());
    canvas.relocate(x, y);
    if (canvas.getWidth() != w || canvas.getHeight() != h) {
      canvas.setWidth(w);
      canvas.setHeight(h);
      draw();
    }
  }

  private void onDrag(MouseEvent e) {
    if (durationMs.get() <= 0) {
      return;
    }
    requestFocus();
    dragMs = timeAt(e.getX());
    draw();
  }

  private long clamp(long ms) {
    return Math.max(0, Math.min(durationMs.get(), ms));
  }

  private void draw() {
    double w = canvas.getWidth();
    double h = canvas.getHeight();
    GraphicsContext g = canvas.getGraphicsContext2D();
    g.clearRect(0, 0, w, h);
    if (w <= 0 || h <= 0) {
      return;
    }
    double step = barStep(w);
    double barW = step / 2;
    int count = (int) Math.floor(w / step);
    double[] bars = peaks.get().bars(count);
    long pos = dragMs >= 0 ? dragMs : positionMs.get();
    double playedX = durationMs.get() > 0 ? w * Math.min(1, (double) pos / durationMs.get()) : 0;
    double mid = h / 2;
    for (int i = 0; i < count; i++) {
      double x = i * step;
      double amp = bars.length == 0 ? 0 : bars[i];
      double barH = Math.max(3, amp * (h - 4));
      g.setFill(x + barW <= playedX ? playedFill.get() : pendingFill.get());
      g.fillRoundRect(x, mid - barH / 2, barW, barH, barW, barW);
    }
  }

  // ---- CSS: -vx-played-fill, -vx-pending-fill ----

  private static final CssMetaData<WaveformView, Paint> PLAYED =
      new CssMetaData<>("-vx-played-fill", PaintConverter.getInstance(), Color.web("#C9773F")) {
        @Override
        public boolean isSettable(WaveformView v) {
          return !v.playedFill.isBound();
        }

        @Override
        public StyleableProperty<Paint> getStyleableProperty(WaveformView v) {
          return v.playedFill;
        }
      };

  private static final CssMetaData<WaveformView, Paint> PENDING =
      new CssMetaData<>("-vx-pending-fill", PaintConverter.getInstance(), Color.web("#E9D5C0")) {
        @Override
        public boolean isSettable(WaveformView v) {
          return !v.pendingFill.isBound();
        }

        @Override
        public StyleableProperty<Paint> getStyleableProperty(WaveformView v) {
          return v.pendingFill;
        }
      };

  private static final List<CssMetaData<? extends Styleable, ?>> CSS;

  static {
    List<CssMetaData<? extends Styleable, ?>> list = new ArrayList<>(Region.getClassCssMetaData());
    list.add(PLAYED);
    list.add(PENDING);
    CSS = Collections.unmodifiableList(list);
  }

  public static List<CssMetaData<? extends Styleable, ?>> getClassCssMetaData() {
    return CSS;
  }

  @Override
  public List<CssMetaData<? extends Styleable, ?>> getCssMetaData() {
    return CSS;
  }
}
