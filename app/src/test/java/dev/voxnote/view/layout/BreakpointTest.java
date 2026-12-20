package dev.voxnote.view.layout;

import static org.assertj.core.api.Assertions.assertThat;

import javafx.scene.layout.Region;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BreakpointTest {

  @ParameterizedTest
  @CsvSource({
    "0, XS",
    "575, XS",
    "576, SM",
    "767, SM",
    "768, MD",
    "991, MD",
    "992, LG",
    "1199, LG",
    "1200, XL",
    "1399, XL",
    "1400, XXL",
    "2560, XXL",
    "-5, XS"
  })
  void mapsWidthsLikeBootstrap5(double width, Breakpoint expected) {
    assertThat(Breakpoint.forWidth(width)).isEqualTo(expected);
  }

  @Test
  void styleClassIsLowercase() {
    assertThat(Breakpoint.XXL.styleClass()).isEqualTo("bp-xxl");
  }

  @Test
  void parsesNamesIgnoringCase() {
    assertThat(Breakpoint.valueOfName(" md ")).isEqualTo(Breakpoint.MD);
  }

  @Test
  void visibilityRulesHideAndUnmanage() {
    Region below = new Region();
    BsVisibility.setHideBelow(below, Breakpoint.MD);
    Region above = new Region();
    BsVisibility.setHideAbove(above, Breakpoint.SM);

    BsVisibility.apply(below, Breakpoint.SM);
    BsVisibility.apply(above, Breakpoint.SM);
    assertThat(below.isVisible()).isFalse();
    assertThat(below.isManaged()).isFalse();
    assertThat(above.isVisible()).isTrue();

    BsVisibility.apply(below, Breakpoint.MD);
    BsVisibility.apply(above, Breakpoint.MD);
    assertThat(below.isVisible()).isTrue();
    assertThat(below.isManaged()).isTrue();
    assertThat(above.isVisible()).isFalse();
    assertThat(above.isManaged()).isFalse();
  }

  @Test
  void nodesWithoutRulesAreLeftAlone() {
    Region plain = new Region();
    plain.setVisible(false);

    assertThat(BsVisibility.apply(plain, Breakpoint.XL)).isFalse();
    assertThat(plain.isVisible()).isFalse();
  }
}
