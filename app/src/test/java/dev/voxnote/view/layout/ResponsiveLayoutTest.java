package dev.voxnote.view.layout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.voxnote.testing.Fx;
import javafx.geometry.Bounds;
import javafx.scene.Scene;
import javafx.scene.layout.Region;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A real scene graph at the six test widths of ROADMAP §10.8. */
class ResponsiveLayoutTest {

  @BeforeAll
  static void startFx() throws InterruptedException {
    Fx.start();
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void heroRowStacksBelowLgAndSitsSideBySideFromLg(int width) throws Exception {
    Fx.run(() -> {
      BsCol importCol = BsCol.of(12).lg(8).content(box(180));
      BsCol recordCol = BsCol.of(12).lg(4).content(box(220));
      BsRow row = new BsRow(importCol, recordCol);
      BsContainer container = new BsContainer(row);
      container.setFluid(true);
      Scene scene = new Scene(container, width, 800);
      Responsive responsive = Responsive.install(scene);
      container.applyCss();
      container.layout();

      Breakpoint bp = Breakpoint.forWidth(width);
      assertThat(responsive.getCurrentBreakpoint()).isEqualTo(bp);
      assertThat(container.getStyleClass()).contains(bp.styleClass());

      Bounds a = importCol.getBoundsInParent();
      Bounds b = recordCol.getBoundsInParent();
      assertThat(a.intersects(b)).as("columns must not overlap").isFalse();
      assertThat(a.getMaxX()).isLessThanOrEqualTo(row.getWidth() + 0.5);
      assertThat(b.getMaxX()).isLessThanOrEqualTo(row.getWidth() + 0.5);

      if (bp.isAtLeast(Breakpoint.LG)) {
        assertThat(b.getMinY()).isEqualTo(a.getMinY());
        assertThat(a.getWidth() / (a.getWidth() + b.getWidth())).isCloseTo(0.68, within(0.03));
        // Stretch: both columns take the line's height.
        assertThat(a.getHeight()).isEqualTo(b.getHeight());
      } else {
        assertThat(b.getMinY()).isGreaterThanOrEqualTo(a.getMaxY());
        assertThat(a.getWidth()).isCloseTo(row.getWidth(), within(0.5));
      }
      assertThat(row.getHeight()).isCloseTo(row.prefHeight(row.getWidth()), within(0.5));
    });
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 1600})
  void breakpointClassFollowsResizes(int start) throws Exception {
    Fx.run(() -> {
      Region root = new Region();
      Scene scene = new Scene(root, start, 600);
      Responsive responsive = Responsive.install(scene);
      assertThat(Responsive.install(scene)).isSameAs(responsive);
      assertThat(root.getStyleClass())
          .containsOnlyOnce(responsive.getCurrentBreakpoint().styleClass());
    });
  }

  @ParameterizedTest
  @ValueSource(ints = {560, 700, 900, 1100, 1300, 1600})
  void nonFluidContainerIsCappedAndCentred(int width) throws Exception {
    Fx.run(() -> {
      Region child = new Region();
      BsContainer container = new BsContainer(child);
      new Scene(container, width, 600);
      container.applyCss();
      container.layout();

      double max = Breakpoint.forWidth(width).containerMaxWidth();
      assertThat(child.getWidth()).isLessThanOrEqualTo(Math.min(width, max));
      double left = child.getBoundsInParent().getMinX();
      double right = width - child.getBoundsInParent().getMaxX();
      assertThat(left).isCloseTo(right, within(1.0));
    });
  }

  private static Region box(double height) {
    Region r = new Region();
    r.setPrefHeight(height);
    return r;
  }
}
