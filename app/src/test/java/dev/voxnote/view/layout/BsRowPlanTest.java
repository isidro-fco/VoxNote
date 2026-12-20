package dev.voxnote.view.layout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.voxnote.view.layout.BsRow.Placement;
import java.util.List;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import org.junit.jupiter.api.Test;

/** Grid maths of {@link BsRow#plan}: spans, offsets, order, wrapping and auto columns. */
class BsRowPlanTest {

  private static final double W = 1176; // (W + 24) / 12 = 100 px per unit
  private static final double G = 24;

  @Test
  void twelveUnitsFillTheRowExactly() {
    List<Placement> plan = BsRow.plan(List.of(BsCol.of(8), BsCol.of(4)), Breakpoint.LG, W, G);

    assertThat(plan).extracting(Placement::line).containsExactly(0, 0);
    assertThat(plan.get(0).x()).isEqualTo(0);
    assertThat(plan.get(0).width()).isCloseTo(776, within(0.01));
    assertThat(plan.get(1).x()).isCloseTo(800, within(0.01));
    assertThat(plan.get(1).width()).isCloseTo(376, within(0.01));
    assertThat(plan.get(1).x() + plan.get(1).width()).isCloseTo(W, within(0.01));
  }

  @Test
  void wrapsWhenSpansExceedTwelve() {
    List<Node> cols = List.of(BsCol.of(6), BsCol.of(6), BsCol.of(6));
    List<Placement> plan = BsRow.plan(cols, Breakpoint.XS, W, G);

    assertThat(plan).extracting(Placement::line).containsExactly(0, 0, 1);
    assertThat(plan.get(2).x()).isZero();
  }

  @Test
  void spansInheritUpwardsLikeBootstrap() {
    BsCol col = BsCol.of(12).md(6).xl(3);

    assertThat(col.spanAt(Breakpoint.XS)).isEqualTo(12);
    assertThat(col.spanAt(Breakpoint.SM)).isEqualTo(12);
    assertThat(col.spanAt(Breakpoint.MD)).isEqualTo(6);
    assertThat(col.spanAt(Breakpoint.LG)).isEqualTo(6);
    assertThat(col.spanAt(Breakpoint.XL)).isEqualTo(3);
    assertThat(col.spanAt(Breakpoint.XXL)).isEqualTo(3);
  }

  @Test
  void resumeCardsGoOneTwoThreeFourPerRow() {
    List<Node> cards = List.of(card(), card(), card(), card());

    assertThat(lines(cards, Breakpoint.XS)).containsExactly(0, 1, 2, 3);
    assertThat(lines(cards, Breakpoint.MD)).containsExactly(0, 0, 1, 1);
    assertThat(lines(cards, Breakpoint.LG)).containsExactly(0, 0, 0, 1);
    assertThat(lines(cards, Breakpoint.XXL)).containsExactly(0, 0, 0, 0);
  }

  @Test
  void offsetShiftsTheColumn() {
    BsCol col = BsCol.of(4);
    col.setOffset(4);

    Placement p = BsRow.plan(List.of(col), Breakpoint.LG, W, G).getFirst();

    assertThat(p.x()).isCloseTo(400, within(0.01));
    assertThat(p.width()).isCloseTo(376, within(0.01));
  }

  @Test
  void offsetCountsTowardsWrapping() {
    BsCol first = BsCol.of(6);
    BsCol second = BsCol.of(4);
    second.setOffset(3);

    assertThat(lines(List.of(first, second), Breakpoint.LG)).containsExactly(0, 1);
  }

  @Test
  void orderChangesPlacementPerBreakpoint() {
    BsCol a = BsCol.of(6);
    BsCol b = BsCol.of(6);
    b.setOrderLg(-1);

    List<Placement> xs = BsRow.plan(List.of(a, b), Breakpoint.XS, W, G);
    List<Placement> lg = BsRow.plan(List.of(a, b), Breakpoint.LG, W, G);

    assertThat(xs.getFirst().node()).isSameAs(a);
    assertThat(lg.getFirst().node()).isSameAs(b);
  }

  @Test
  void autoColumnsShareTheFreeSpace() {
    BsCol fixed = BsCol.of(6);
    BsCol autoA = new BsCol();
    BsCol autoB = new BsCol();

    List<Placement> plan = BsRow.plan(List.of(fixed, autoA, autoB), Breakpoint.LG, W, G);

    assertThat(plan).extracting(Placement::line).containsExactly(0, 0, 0);
    assertThat(plan.get(1).width()).isCloseTo(276, within(0.01)); // 3 units
    assertThat(plan.get(2).x()).isCloseTo(900, within(0.01));
  }

  @Test
  void nonColumnChildrenTakeTheFullRow() {
    Region other = new Region();
    List<Placement> plan = BsRow.plan(List.of(BsCol.of(6), other), Breakpoint.LG, W, G);

    assertThat(plan.get(1).line()).isEqualTo(1);
    assertThat(plan.get(1).width()).isCloseTo(W, within(0.01));
  }

  @Test
  void rejectsSpansOutsideOneToTwelve() {
    BsCol col = new BsCol();
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> col.setLg(13))
        .isInstanceOf(IllegalArgumentException.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> col.setXs(0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static BsCol card() {
    return BsCol.of(12).md(6).lg(4).xxl(3);
  }

  private static List<Integer> lines(List<Node> cols, Breakpoint bp) {
    return BsRow.plan(cols, bp, W, G).stream().map(Placement::line).toList();
  }
}
